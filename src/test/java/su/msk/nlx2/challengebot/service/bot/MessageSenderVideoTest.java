package su.msk.nlx2.challengebot.service.bot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

// Проверяет доступ к файлу видео, указанному в карточке упражнения.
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
}
