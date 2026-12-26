package su.msk.nlx2.challengebot.model.message;

import java.util.Locale;

public record ReviewEdit(int assignmentId, int revision, int administratorId, int messageId, Locale locale) {
}
