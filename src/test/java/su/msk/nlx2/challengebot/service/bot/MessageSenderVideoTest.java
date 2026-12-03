package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.request.SendMessage;
import com.pengrad.telegrambot.request.SendVideo;
import com.pengrad.telegrambot.response.SendResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import su.msk.nlx2.challengebot.model.Exercise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Проверяет доступ к видео упражнения и сохранение кнопок при переходе к тексту.
class MessageSenderVideoTest {
    // Видео внутри каталога доступно, внешний файл и ссылка на него исключены из отправки.
    @Test
    void servesOnlyReadableFilesInsideVideoDirectory(@TempDir Path temp) throws IOException {
        Path videos = Files.createDirectory(temp.resolve("videos"));
        Path clip = Files.createFile(videos.resolve("клип.mp4"));
        Path external = Files.createFile(temp.resolve("private"));
        Path link = Files.createSymbolicLink(videos.resolve("external.mp4"), external);
        assertThat(MessageSender.existingVideo(videos, clip.toString())).contains(clip.toRealPath());
        assertThat(MessageSender.existingVideo(videos, link.toString())).isEmpty();
        assertThat(MessageSender.existingVideo(videos, external.toString())).isEmpty();
        assertThat(MessageSender.existingVideo(videos, videos.toString())).isEmpty();
        assertThat(MessageSender.existingVideo(videos, videos.resolve("missing.mp4").toString())).isEmpty();
    }

    // Telegram отклоняет сохранённый file_id. У текстовой замены остаются кнопки оценки упражнения.
    @Test
    void keepsFeedbackKeyboardWhenTelegramRejectsTheVideo() {
        TelegramBot bot = mock(TelegramBot.class);
        SendResponse rejected = mock(SendResponse.class);
        when(bot.execute(any(SendVideo.class))).thenReturn(rejected);
        when(bot.execute(any(SendMessage.class))).thenReturn(mock(SendResponse.class));
        Exercise exercise = new Exercise();
        exercise.setFileId("expired-fixture");
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup(new InlineKeyboardButton("Легко").callbackData("ef:1:2:easy"));

        new MessageSender(bot).sendVideo(10L, exercise, "Задание", "Текст задания", keyboard);

        ArgumentCaptor<SendVideo> video = ArgumentCaptor.forClass(SendVideo.class);
        ArgumentCaptor<SendMessage> text = ArgumentCaptor.forClass(SendMessage.class);
        verify(bot).execute(video.capture());
        verify(bot).execute(text.capture());
        assertThat(video.getValue().getParameters()).containsEntry("reply_markup", keyboard);
        assertThat(text.getValue().getParameters()).containsEntry("text", "Текст задания").containsEntry("reply_markup", keyboard);
    }
}
