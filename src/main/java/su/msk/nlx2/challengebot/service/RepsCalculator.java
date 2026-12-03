package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.TgUser;

@Service
public class RepsCalculator {
    private static final BigDecimal BASELINE_PULL_UPS = BigDecimal.TEN;
    private static final BigDecimal BASELINE_PUSH_UPS = BigDecimal.valueOf(20);
    private static final BigDecimal MIN_USER_MULTIPLIER = new BigDecimal("0.2");

    public int calculate(int baseReps, int dayIndex, double growthPercent, String roundMode) {
        BigDecimal growth = BigDecimal.valueOf(growthPercent).multiply(BigDecimal.valueOf(dayIndex - 1L));
        BigDecimal value = BigDecimal.valueOf(baseReps).multiply(BigDecimal.ONE.add(growth));
        RoundingMode mode = switch (roundMode) {
            case "ceil" -> RoundingMode.CEILING;
            case "floor" -> RoundingMode.FLOOR;
            case "round" -> RoundingMode.HALF_UP;
            default -> throw new IllegalArgumentException("Unsupported roundMode: " + roundMode);
        };
        return boundedCount(value.setScale(0, mode));
    }

    public int calculateProgramReps(Exercise exercise, int dayIndex, double growthPercent, String roundMode) {
        return calculatePersonalReps(exercise, dayIndex, growthPercent, roundMode, BigDecimal.ONE);
    }

    public int calculatePersonalReps(DayExercise dayExercise, TgUser user, double growthPercent, String roundMode) {
        Exercise exercise = dayExercise.getExercise();
        return calculatePersonalReps(
                exercise,
                dayExercise.getProgramDay().getDayIndex(),
                growthPercent,
                roundMode,
                userMultiplier(exercise.normalizedSelectionGroup(), user.getMaxPullUps(), user.getMaxPushUps())
        );
    }

    private int calculatePersonalReps(Exercise exercise, int dayIndex, double growthPercent, String roundMode, BigDecimal multiplier) {
        if (Boolean.TRUE.equals(exercise.getStaticReps())) {
            return exercise.getStaticRepsValue();
        }
        int calculatedBase = calculate(exercise.getBaseReps(), dayIndex, growthPercent, roundMode);
        BigDecimal personal = BigDecimal.valueOf(calculatedBase).multiply(multiplier).setScale(0, RoundingMode.CEILING);
        return boundedCount(personal.add(BigDecimal.valueOf(exercise.getStaticRepsValue())));
    }

    private int boundedCount(BigDecimal count) {
        return count.max(BigDecimal.valueOf(Integer.MIN_VALUE)).min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValueExact();
    }

    private BigDecimal userMultiplier(String selectionGroup, Integer maxPullUps, Integer maxPushUps) {
        if (maxPullUps == null && maxPushUps == null) {
            return BigDecimal.ONE;
        }
        BigDecimal pull = maxPullUps == null ? BigDecimal.ZERO : BigDecimal.valueOf(maxPullUps).divide(BASELINE_PULL_UPS);
        BigDecimal push = maxPushUps == null ? BigDecimal.ZERO : BigDecimal.valueOf(maxPushUps).divide(BASELINE_PUSH_UPS);
        if (maxPushUps == null || (Exercise.PULL_UPS_GROUP.equals(selectionGroup) && maxPullUps != null)) {
            return pull.max(MIN_USER_MULTIPLIER);
        }
        if (maxPullUps == null || Exercise.PUSH_UPS_GROUP.equals(selectionGroup)) {
            return push.max(MIN_USER_MULTIPLIER);
        }
        return pull.add(push).divide(BigDecimal.TWO).max(MIN_USER_MULTIPLIER);
    }
}
