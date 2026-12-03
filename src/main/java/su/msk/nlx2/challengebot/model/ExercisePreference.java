package su.msk.nlx2.challengebot.model;

import java.math.BigDecimal;

public record ExercisePreference(
        BigDecimal multiplier,
        Integer replacementId,
        boolean needsAlternative,
        Integer assignmentId,
        boolean rated,
        boolean alternativeOpen
) {
}
