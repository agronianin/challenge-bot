package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;

@Service
public class RepsCalculator {
    public int calculatePersonalReps(Exercise exercise, ProgramDay day, TgUser user, BigDecimal multiplier) {
        Integer maximum = anchorMaximum(exercise, user);
        int standard = maximum != null && maximum > 0 ? Math.max(1, maximum / 2) : catalogStandard(exercise);
        if (standard == 0) {
            return 0;
        }
        BigDecimal dayCoefficient = Boolean.TRUE.equals(exercise.getStaticReps()) ? BigDecimal.ONE : day.getLoadCoefficient();
        BigDecimal load = BigDecimal.valueOf(standard).multiply(dayCoefficient).multiply(multiplier);
        return load.setScale(0, RoundingMode.HALF_UP)
                .max(BigDecimal.ONE).min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValueExact();
    }

    private int catalogStandard(Exercise exercise) {
        return Boolean.TRUE.equals(exercise.getStaticReps()) ? exercise.getStaticRepsValue() : exercise.getDynamicBaseReps();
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
