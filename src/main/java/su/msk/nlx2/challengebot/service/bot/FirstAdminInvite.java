package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.model.Chat;
import com.pengrad.telegrambot.model.Message;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.UserRole;
import su.msk.nlx2.challengebot.repository.UserRepository;

@Slf4j
@Service
public class FirstAdminInvite {
    private static final String COMMAND_PREFIX = "/start setup_";
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");
    private static final int MAX_FILE_BYTES = 100;
    private static final HexFormat HEX = HexFormat.of();
    private final String inviteFile;
    private final UserRepository users;

    public FirstAdminInvite(@Value("${FIRST_ADMIN_INVITE_FILE:}") String inviteFile, UserRepository users) {
        this.inviteFile = inviteFile;
        this.users = users;
    }

    public static boolean isCommand(String text) {
        return text != null && text.startsWith(COMMAND_PREFIX);
    }

    public boolean claim(Message message, TgUser user) {
        if (inviteFile.isBlank() || !isCommand(message.text()) || !isOwnPrivateChat(message, user)) {
            return false;
        }
        String token = message.text().substring(COMMAND_PREFIX.length());
        if (!TOKEN.matcher(token).matches()) {
            return false;
        }
        Path file;
        try {
            file = Path.of(inviteFile);
            if (!matches(file, token)) {
                return false;
            }
        } catch (IOException | InvalidPathException | NumberFormatException e) {
            return false;
        }
        if (users.promoteFirstAdmin(user.getTgId()) != 1) {
            return false;
        }
        user.setRole(UserRole.ADMIN);
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("First administrator appointed, but the invite file could not be removed");
        }
        return true;
    }

    private boolean isOwnPrivateChat(Message message, TgUser user) {
        return message.chat() != null && message.chat().type() == Chat.Type.Private
                && message.from() != null && Objects.equals(message.from().id(), user.getTgId())
                && Objects.equals(message.chat().id(), user.getTgId());
    }

    private boolean matches(Path file, String token) throws IOException {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        try (InputStream input = Files.newInputStream(file)) {
            byte[] content = input.readNBytes(MAX_FILE_BYTES + 1);
            if (content.length > MAX_FILE_BYTES) {
                return false;
            }
            String[] lines = new String(content, StandardCharsets.US_ASCII).lines().toArray(String[]::new);
            return lines.length == 2 && DIGEST.matcher(lines[1]).matches()
                    && Instant.now().getEpochSecond() < Long.parseLong(lines[0])
                    && MessageDigest.isEqual(HEX.parseHex(lines[1]), sha256(token));
        }
    }

    private byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required", e);
        }
    }
}
