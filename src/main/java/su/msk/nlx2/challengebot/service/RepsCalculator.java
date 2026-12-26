package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.RepsUnit;

@Service
public class RepsCalculator {
    private static final BigDecimal STARTING_MAXIMUM_FACTOR = new BigDecimal("1.5");

    public int calculatePersonalReps(Exercise exercise, ProgramDay day, TgUser user, BigDecimal multiplier, boolean firstOfDay) {
        Integer maximum = anchorMaximum(exercise, user);
        boolean hasMeasuredMaximum = maximum != null && maximum > 0;
        BigDecimal standard = hasMeasuredMaximum
                ? BigDecimal.valueOf(maximum).multiply(STARTING_MAXIMUM_FACTOR)
                : BigDecimal.valueOf(catalogStandard(exercise));
        if (standard.signum() == 0) {
            return 0;
        }
        boolean firstDynamicMain = firstOfDay && exercise.isMainExercise() && !Boolean.TRUE.equals(exercise.getStaticReps());
        if (hasMeasuredMaximum && firstDynamicMain && exercise.getRepsUnit() == RepsUnit.REPS) {
            standard = standard.multiply(BigDecimal.valueOf(exercise.getVariantRepsPercent(), 2));
        }
        BigDecimal dayCoefficient = firstDynamicMain ? day.getLoadCoefficient() : BigDecimal.ONE;
        boolean useStartingLoad = hasMeasuredMaximum && Integer.valueOf(1).equals(day.getDayIndex());
        BigDecimal load = useStartingLoad ? standard : standard.multiply(dayCoefficient).multiply(multiplier);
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
