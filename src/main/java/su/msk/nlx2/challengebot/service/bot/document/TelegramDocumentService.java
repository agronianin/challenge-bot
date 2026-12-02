package su.msk.nlx2.challengebot.service.bot.document;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.Document;
import com.pengrad.telegrambot.request.GetFile;
import com.pengrad.telegrambot.response.GetFileResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TelegramDocumentService {
    private final TelegramBot bot;

    public Path downloadToTempFile(Document document, String tempFilePrefix) {
        if (document == null || document.fileId() == null || document.fileId().isBlank()) {
            throw new IllegalArgumentException("Document fileId is missing.");
        }
        GetFileResponse response = bot.execute(new GetFile(document.fileId()));
        if (!response.isOk() || response.file() == null) {
            throw new IllegalStateException("Не удалось получить файл из Telegram.");
        }
        try {
            Path tempFile = Files.createTempFile(tempFilePrefix, resolveFileSuffix(document.fileName()));
            try (InputStream input = URI.create(bot.getFullFilePath(response.file())).toURL().openStream()) {
                Files.copy(input, tempFile, StandardCopyOption.REPLACE_EXISTING);
                return tempFile;
            } catch (IOException | RuntimeException e) {
                Files.deleteIfExists(tempFile);
                throw e;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось скачать файл из Telegram.", e);
        }
    }

    private String resolveFileSuffix(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return ".tmp";
        }
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == fileName.length() - 1) {
            return ".tmp";
        }
        return fileName.substring(dotIndex).toLowerCase(Locale.ROOT);
    }
}
