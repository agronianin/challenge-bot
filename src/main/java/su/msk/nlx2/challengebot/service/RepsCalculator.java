package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.TgUser;

@Service
public class RepsCalculator {
    public int calculateProgramReps(Exercise exercise) {
        return Boolean.TRUE.equals(exercise.getStaticReps())
                ? exercise.getStaticRepsValue()
                : (int) Math.min(Integer.MAX_VALUE, (long) exercise.getBaseReps() + exercise.getStaticRepsValue());
    }

    public int calculatePersonalReps(Exercise exercise, TgUser user, BigDecimal multiplier) {
        Integer maximum = anchorMaximum(exercise, user);
        int standard = maximum != null && maximum > 0 ? Math.max(1, maximum / 2) : calculateProgramReps(exercise);
        if (standard == 0) {
            return 0;
        }
        return BigDecimal.valueOf(standard).multiply(multiplier).setScale(0, RoundingMode.HALF_UP)
                .max(BigDecimal.ONE).min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValueExact();
    }

    Integer anchorMaximum(Exercise exercise, TgUser user) {
        String group = exercise.normalizedSelectionGroup();
        if (Exercise.PULL_UPS_GROUP.equals(group)) {
            return user.getMaxPullUps();
        }
        if (Exercise.PUSH_UPS_GROUP.equals(group)) {
            return user.getMaxPushUps();
        }
        return null;
    }
}
