package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.Keyboard;
import com.pengrad.telegrambot.model.request.ParseMode;
import com.pengrad.telegrambot.request.DeleteMessage;
import com.pengrad.telegrambot.request.SendMessage;
import com.pengrad.telegrambot.request.SendVideo;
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
        if (exercise.getFileId() != null && !exercise.getFileId().isBlank()) {
            SendResponse response = bot.execute(new SendVideo(chatId, exercise.getFileId()).caption(caption).parseMode(ParseMode.HTML));
            if (response.isOk()) {
                return toSentMessageInfo(response, exercise.getFileId());
            }
        }

        Optional<Path> videoFile = existingVideo(exercise.getVideoPath());
        if (videoFile.isEmpty()) {
            return sendTextWithResult(chatId, fallback);
        }

        SendResponse response = bot.execute(new SendVideo(chatId, videoFile.get().toFile()).caption(caption).parseMode(ParseMode.HTML));
        if (response.isOk() && response.message() != null && response.message().video() != null) {
            return toSentMessageInfo(response, response.message().video().fileId());
        }
        return sendTextWithResult(chatId, fallback);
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

    private SentMessageInfo toSentMessageInfo(SendResponse response, String fileId) {
        if (!response.isOk() || response.message() == null) {
            return new SentMessageInfo(null, fileId);
        }
        return new SentMessageInfo(response.message().messageId(), fileId);
    }
}
