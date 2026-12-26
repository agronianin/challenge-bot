package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.Message;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.model.request.InputMediaVideo;
import com.pengrad.telegrambot.model.request.Keyboard;
import com.pengrad.telegrambot.model.request.ParseMode;
import com.pengrad.telegrambot.request.DeleteMessage;
import com.pengrad.telegrambot.request.EditMessageCaption;
import com.pengrad.telegrambot.request.EditMessageReplyMarkup;
import com.pengrad.telegrambot.request.EditMessageText;
import com.pengrad.telegrambot.request.GetFile;
import com.pengrad.telegrambot.request.SendMediaGroup;
import com.pengrad.telegrambot.request.SendMessage;
import com.pengrad.telegrambot.request.SendVideo;
import com.pengrad.telegrambot.response.BaseResponse;
import com.pengrad.telegrambot.response.MessagesResponse;
import com.pengrad.telegrambot.response.SendResponse;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.bot.AlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentAlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;

@Service
@RequiredArgsConstructor
public class MessageSender {
    private final TelegramBot bot;

    public void sendText(long chatId, String text) {
        bot.execute(new SendMessage(chatId, text).parseMode(ParseMode.HTML));
    }

    public void sendText(long chatId, String text, Keyboard keyboard) {
        bot.execute(new SendMessage(chatId, text).parseMode(ParseMode.HTML).replyMarkup(keyboard));
    }

    public SentMessageInfo sendTextWithResult(long chatId, String text) {
        SendResponse response = bot.execute(new SendMessage(chatId, text).parseMode(ParseMode.HTML));
        return toSentMessageInfo(response, null);
    }

    public SentMessageInfo sendTextWithResult(long chatId, String text, Keyboard keyboard) {
        SendResponse response = bot.execute(new SendMessage(chatId, text).parseMode(ParseMode.HTML).replyMarkup(keyboard));
        return toSentMessageInfo(response, null);
    }

    public List<SentAlbumVideo> sendAlbum(long chatId, List<AlbumVideo> videos) {
        return sendAlbum(chatId, videos, Path.of("videos"));
    }

    List<SentAlbumVideo> sendAlbum(long chatId, List<AlbumVideo> videos, Path videoDirectory) {
        if (videos.size() > 10) {
            throw new IllegalArgumentException("An album may contain at most 10 videos");
        }
        List<AlbumSource> sources = new ArrayList<>();
        for (AlbumVideo video : videos) {
            String fileId = video.exercise().getFileId();
            if (fileId != null && !fileId.isBlank()) {
                sources.add(new AlbumSource(video, null));
            } else {
                existingVideo(videoDirectory, video.exercise().getVideoPath()).ifPresent(file -> sources.add(new AlbumSource(video, file.toFile())));
            }
        }
        if (sources.isEmpty()) {
            return List.of();
        }
        List<SentAlbumVideo> sent = sendAlbumSources(chatId, sources);
        if (!sent.isEmpty()) {
            return sent;
        }

        // Telegram отклонил альбом целиком. Заменяем кешированные ссылки файлами там, где есть локальная копия.
        List<AlbumSource> fallback = sources.stream().map(source -> source.withLocalCopy(videoDirectory)).toList();
        if (!fallback.equals(sources)) {
            sent = sendAlbumSources(chatId, fallback);
            if (!sent.isEmpty()) {
                return sent;
            }
        }
        // Если локальных копий нет, убираем только те ссылки, которые Telegram больше не распознаёт.
        if (fallback.size() == 1) {
            return List.of();
        }
        List<AlbumSource> available = fallback.stream().filter(this::canResend).toList();
        return available.isEmpty() || available.size() == fallback.size() ? List.of() : sendAlbumSources(chatId, available);
    }

    private boolean canResend(AlbumSource source) {
        if (source.file() != null) {
            return true;
        }
        BaseResponse result = bot.execute(new GetFile(source.video().exercise().getFileId()));
        // getFile ограничивает размер скачивания. Большое видео всё равно можно переслать по file_id.
        if (result.description() != null && result.description().toLowerCase(Locale.ROOT).contains("file is too big")) {
            return true;
        }
        return !mediaRejected(result);
    }

    private List<SentAlbumVideo> sendAlbumSources(long chatId, List<AlbumSource> sources) {
        Message[] messages;
        if (sources.size() == 1) {
            AlbumSource source = sources.getFirst();
            SendVideo request = source.file() == null
                    ? new SendVideo(chatId, source.video().exercise().getFileId())
                    : new SendVideo(chatId, source.file());
            SendResponse response = sendVideo(request, source.video().caption(), null);
            if (mediaRejected(response)) {
                return List.of();
            }
            messages = new Message[] {response.message()};
        } else {
            InputMediaVideo[] media = sources.stream().map(AlbumSource::media).toArray(InputMediaVideo[]::new);
            MessagesResponse response = bot.execute(new SendMediaGroup(chatId, media));
            if (mediaRejected(response)) {
                return List.of();
            }
            messages = response.messages();
        }
        if (messages == null || messages.length != sources.size()) {
            throw new IllegalStateException("Telegram did not confirm the entire album");
        }
        List<SentAlbumVideo> sent = new ArrayList<>();
        for (int index = 0; index < messages.length; index++) {
            Message message = messages[index];
            if (message == null || message.messageId() == null) {
                throw new IllegalStateException("Telegram did not return a message ID for an album item");
            }
            Exercise exercise = sources.get(index).video().exercise();
            String fileId = message.video() == null ? null : message.video().fileId();
            sent.add(new SentAlbumVideo(exercise, new SentMessageInfo(message.messageId(), fileId)));
        }
        return sent;
    }

    private static boolean mediaRejected(BaseResponse response) {
        if (response.isOk()) {
            return false;
        }
        if (response.errorCode() == 400 && response.description() != null) {
            String error = response.description().toLowerCase(Locale.ROOT);
            if (error.contains("file") || error.contains("invalid media") || error.contains("invalid video") || error.contains("media not found")
                    || error.contains("content type") || error.contains("failed to get http url content")) {
                return true;
            }
        }
        throw new IllegalStateException("Telegram rejected the video delivery with code " + response.errorCode());
    }

    private record AlbumSource(AlbumVideo video, File file) {
        private AlbumSource withLocalCopy(Path directory) {
            if (file != null) {
                return this;
            }
            return existingVideo(directory, video.exercise().getVideoPath()).map(path -> new AlbumSource(video, path.toFile())).orElse(this);
        }

        private InputMediaVideo media() {
            InputMediaVideo item = file == null ? new InputMediaVideo(video.exercise().getFileId()) : new InputMediaVideo(file);
            return item.caption(video.caption()).parseMode(ParseMode.HTML);
        }
    }

    public SentMessageInfo sendVideo(long chatId, Exercise exercise, String caption) {
        return sendVideo(chatId, exercise, caption, caption);
    }

    public SentMessageInfo sendVideo(long chatId, Exercise exercise, String caption, String fallback) {
        return sendVideo(chatId, exercise, caption, fallback, null);
    }

    public SentMessageInfo sendVideo(long chatId, Exercise exercise, String caption, String fallback, InlineKeyboardMarkup keyboard) {
        if (exercise.getFileId() != null && !exercise.getFileId().isBlank()) {
            SendResponse response = sendVideo(new SendVideo(chatId, exercise.getFileId()), caption, keyboard);
            if (response.isOk()) {
                return toSentMessageInfo(response, exercise.getFileId());
            }
        }

        Optional<Path> videoFile = existingVideo(exercise.getVideoPath());
        if (videoFile.isPresent()) {
            SendResponse response = sendVideo(new SendVideo(chatId, videoFile.get().toFile()), caption, keyboard);
            if (response.isOk() && response.message() != null && response.message().video() != null) {
                return toSentMessageInfo(response, response.message().video().fileId());
            }
        }
        return keyboard == null ? sendTextWithResult(chatId, fallback) : sendTextWithResult(chatId, fallback, keyboard);
    }

    private SendResponse sendVideo(SendVideo request, String caption, InlineKeyboardMarkup keyboard) {
        request.caption(caption).parseMode(ParseMode.HTML);
        if (keyboard != null) {
            request.replyMarkup(keyboard);
        }
        return bot.execute(request);
    }

    public static Optional<Path> existingVideo(String value) {
        return existingVideo(Path.of("videos"), value);
    }

    static Optional<Path> existingVideo(Path videoDirectory, String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            Path root = videoDirectory.toRealPath();
            Path file = Path.of(value).toRealPath();
            return file.startsWith(root) && Files.isRegularFile(file) && Files.isReadable(file) ? Optional.of(file) : Optional.empty();
        } catch (IOException | InvalidPathException e) {
            return Optional.empty();
        }
    }

    public boolean deleteMessage(long chatId, int messageId) {
        BaseResponse response = bot.execute(new DeleteMessage(chatId, messageId));
        return response.isOk() || (response.errorCode() == 400 && response.description() != null
                && response.description().contains("message to delete not found"));
    }

    public boolean editText(long chatId, int messageId, String html, InlineKeyboardMarkup keyboard) {
        EditMessageText request = new EditMessageText(chatId, messageId, html).parseMode(ParseMode.HTML);
        if (keyboard != null) {
            request.replyMarkup(keyboard);
        }
        return isEditApplied(bot.execute(request));
    }

    public boolean clearInlineKeyboard(long chatId, int messageId) {
        return editKeyboard(chatId, messageId, new InlineKeyboardMarkup());
    }

    public boolean editKeyboard(long chatId, int messageId, InlineKeyboardMarkup keyboard) {
        EditMessageReplyMarkup request = new EditMessageReplyMarkup(chatId, messageId).replyMarkup(keyboard);
        return isEditApplied(bot.execute(request));
    }

    public boolean editCaption(long chatId, int messageId, String html, InlineKeyboardMarkup keyboard) {
        EditMessageCaption request = new EditMessageCaption(chatId, messageId).caption(html).parseMode(ParseMode.HTML);
        if (keyboard != null) {
            request.replyMarkup(keyboard);
        }
        return isEditApplied(bot.execute(request));
    }

    private static boolean isEditApplied(BaseResponse response) {
        return response.isOk() || (response.errorCode() == 400 && response.description() != null
                && response.description().contains("message is not modified"));
    }

    private SentMessageInfo toSentMessageInfo(SendResponse response, String fileId) {
        if (!response.isOk() || response.message() == null) {
            return new SentMessageInfo(null, fileId);
        }
        return new SentMessageInfo(response.message().messageId(), fileId);
    }
}
