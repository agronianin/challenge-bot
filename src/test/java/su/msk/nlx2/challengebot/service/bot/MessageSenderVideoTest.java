package su.msk.nlx2.challengebot.service.bot;

import com.google.gson.JsonArray;
import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.request.GetFile;
import com.pengrad.telegrambot.request.SendMediaGroup;
import com.pengrad.telegrambot.request.SendMessage;
import com.pengrad.telegrambot.request.SendVideo;
import com.pengrad.telegrambot.response.GetFileResponse;
import com.pengrad.telegrambot.response.MessagesResponse;
import com.pengrad.telegrambot.response.SendResponse;
import com.pengrad.telegrambot.utility.BotUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.bot.AlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentAlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// Проверяет выбор источников видео, отправку альбомов и сохранение кнопок при переходе к тексту.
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

    // В одном альбоме могут соседствовать видео по file_id и файлы с диска. Отсутствующий ролик не сдвигает подписи и идентификаторы.
    @Test
    void retriesAnExpiredFileIdWithTheLocalCopyWhilePreservingAlbumOrder(@TempDir Path temp) throws IOException {
        TelegramBot bot = mock(TelegramBot.class);
        Exercise cached = new Exercise();
        cached.setFileId("cached");
        Exercise expired = new Exercise();
        expired.setFileId("expired");
        expired.setVideoPath(Files.createFile(temp.resolve("first.mp4")).toString());
        Exercise local = new Exercise();
        local.setVideoPath(Files.createFile(temp.resolve("second.mp4")).toString());
        MessagesResponse rejected = BotUtils.GSON.fromJson("""
                {"ok":false,"error_code":400,"description":"Bad Request: wrong file identifier/HTTP URL specified"}
                """, MessagesResponse.class);
        MessagesResponse accepted = BotUtils.GSON.fromJson("""
                {"ok":true,"result":[
                    {"message_id":51,"video":{"file_id":"cached"}},
                    {"message_id":52,"video":{"file_id":"fresh"}},
                    {"message_id":53,"video":{"file_id":"uploaded"}}
                ]}
                """, MessagesResponse.class);
        when(bot.execute(any(SendMediaGroup.class))).thenReturn(rejected, accepted);
        List<AlbumVideo> videos = List.of(
                new AlbumVideo(cached, "<b>Разминка</b>"),
                new AlbumVideo(new Exercise(), "Без видео"),
                new AlbumVideo(expired, "Планка &amp; пресс"),
                new AlbumVideo(local, "Прыжки")
        );

        List<SentAlbumVideo> sent = new MessageSender(bot).sendAlbum(10L, videos, temp);

        ArgumentCaptor<SendMediaGroup> requests = ArgumentCaptor.forClass(SendMediaGroup.class);
        verify(bot, times(2)).execute(requests.capture());
        verifyNoMoreInteractions(bot);
        // Сначала бот использует оба сохранённых file_id. После отказа у второго ролика появляется вложение.
        JsonArray initial = media(requests.getAllValues().getFirst());
        JsonArray retry = media(requests.getAllValues().getLast());
        assertThat(initial).hasSize(3);
        assertThat(initial.get(1).getAsJsonObject().get("media").getAsString()).isEqualTo("expired");
        assertThat(initial.get(2).getAsJsonObject().get("media").getAsString()).startsWith("attach://");
        assertThat(retry.get(0).getAsJsonObject().get("media").getAsString()).isEqualTo("cached");
        assertThat(retry.get(1).getAsJsonObject().get("media").getAsString()).startsWith("attach://");
        assertThat(retry.get(1).getAsJsonObject().get("caption").getAsString()).isEqualTo("Планка &amp; пресс");
        assertThat(retry.get(1).getAsJsonObject().get("parse_mode").getAsString()).isEqualTo("HTML");
        assertThat(sent).containsExactly(
                new SentAlbumVideo(cached, new SentMessageInfo(51, "cached")),
                new SentAlbumVideo(expired, new SentMessageInfo(52, "fresh")),
                new SentAlbumVideo(local, new SentMessageInfo(53, "uploaded"))
        );
    }

    // Для единственного доступного видео Telegram принимает sendVideo, а при отсутствии всех видео бот оставляет текст общей сводке.
    @Test
    void sendsOneVideoWhenOnlyOneSourceExistsAndNothingWhenAllAreMissing() {
        TelegramBot bot = mock(TelegramBot.class);
        MessageSender sender = new MessageSender(bot);
        Exercise available = new Exercise();
        available.setFileId("single");
        AlbumVideo missing = new AlbumVideo(new Exercise(), "Без видео");
        SendResponse response = BotUtils.GSON.fromJson("""
                {"ok":true,"result":{"message_id":61,"video":{"file_id":"single"}}}
                """, SendResponse.class);
        when(bot.execute(any(SendVideo.class))).thenReturn(response);
        assertThat(sender.sendAlbum(10L, List.of(missing))).isEmpty();
        assertThat(sender.sendAlbum(10L, List.of(missing, new AlbumVideo(available, "Прыжки"))))
                .containsExactly(new SentAlbumVideo(available, new SentMessageInfo(61, "single")));
        verify(bot).execute(any(SendVideo.class));
        verifyNoMoreInteractions(bot);
    }

    // Устаревший file_id без копии на диске не должен лишить участника остальных доступных видео.
    @Test
    void keepsValidTelegramVideosInOneAlbumWhenOneFileIsGone() {
        TelegramBot bot = mock(TelegramBot.class);
        Exercise first = new Exercise();
        first.setFileId("first");
        Exercise expired = new Exercise();
        expired.setFileId("expired");
        Exercise last = new Exercise();
        last.setFileId("last");
        List<AlbumVideo> videos = List.of(new AlbumVideo(first, "Раз"), new AlbumVideo(expired, "Два"), new AlbumVideo(last, "Три"));
        String expiredFile = """
                {"ok":false,"error_code":400,"description":"Bad Request: wrong file identifier"}
                """;
        MessagesResponse accepted = BotUtils.GSON.fromJson("""
                {"ok":true,"result":[{"message_id":51,"video":{"file_id":"first"}},{"message_id":52,"video":{"file_id":"last"}}]}
                """, MessagesResponse.class);
        when(bot.execute(any(SendMediaGroup.class))).thenReturn(BotUtils.GSON.fromJson(expiredFile, MessagesResponse.class), accepted);
        GetFileResponse valid = BotUtils.GSON.fromJson("{\"ok\":true}", GetFileResponse.class);
        when(bot.execute(any(GetFile.class))).thenReturn(valid, BotUtils.GSON.fromJson(expiredFile, GetFileResponse.class), valid);

        List<SentAlbumVideo> sent = new MessageSender(bot).sendAlbum(10L, videos);
        assertThat(sent).extracting(SentAlbumVideo::exercise).containsExactly(first, last);
        verify(bot, times(2)).execute(any(SendMediaGroup.class));
        verify(bot, times(3)).execute(any(GetFile.class));
        verifyNoMoreInteractions(bot);
    }

    // Превышение лимита Telegram должно прервать публикацию дня, чтобы планировщик мог её повторить.
    @Test
    void failsOnRateLimitInsteadOfTreatingTheAlbumAsMissing() {
        TelegramBot bot = mock(TelegramBot.class);
        Exercise exercise = new Exercise();
        exercise.setFileId("cached");
        MessagesResponse response = BotUtils.GSON.fromJson("""
                {"ok":false,"error_code":429,"description":"Too Many Requests"}
                """, MessagesResponse.class);
        when(bot.execute(any(SendMediaGroup.class))).thenReturn(response);
        List<AlbumVideo> videos = List.of(new AlbumVideo(exercise, "Первое"), new AlbumVideo(exercise, "Второе"));
        assertThatThrownBy(() -> new MessageSender(bot).sendAlbum(10L, videos)).isInstanceOf(IllegalStateException.class).hasMessageContaining("429");
    }

    private JsonArray media(SendMediaGroup request) {
        return BotUtils.GSON.toJsonTree(request.getParameters().get("media")).getAsJsonArray();
    }
}
