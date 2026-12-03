package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.model.request.Keyboard;
import com.pengrad.telegrambot.model.request.ParseMode;
import com.pengrad.telegrambot.request.DeleteMessage;
import com.pengrad.telegrambot.request.EditMessageReplyMarkup;
import com.pengrad.telegrambot.request.EditMessageText;
import com.pengrad.telegrambot.request.SendMessage;
import com.pengrad.telegrambot.request.SendVideo;
import com.pengrad.telegrambot.response.BaseResponse;
import com.pengrad.telegrambot.response.SendResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import org.springframework.stereotype.Service;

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
        return bot.execute(new DeleteMessage(chatId, messageId)).isOk();
    }

    public boolean editText(long chatId, int messageId, String html, InlineKeyboardMarkup keyboard) {
        EditMessageText request = new EditMessageText(chatId, messageId, html).parseMode(ParseMode.HTML);
        if (keyboard != null) {
            request.replyMarkup(keyboard);
        }
        return isEditApplied(bot.execute(request));
    }

    public boolean clearInlineKeyboard(long chatId, int messageId) {
        EditMessageReplyMarkup request = new EditMessageReplyMarkup(chatId, messageId).replyMarkup(new InlineKeyboardMarkup());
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
