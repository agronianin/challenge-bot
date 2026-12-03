package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;

@Service
public class RepsCalculator {
    public int calculateProgramReps(Exercise exercise, ProgramDay day) {
        return calculateReps(exercise, day, catalogStandard(exercise), BigDecimal.ONE);
    }

    public int calculatePersonalReps(Exercise exercise, ProgramDay day, TgUser user, BigDecimal multiplier) {
        Integer maximum = anchorMaximum(exercise, user);
        int standard = maximum != null && maximum > 0 ? Math.max(1, maximum / 2) : catalogStandard(exercise);
        return calculateReps(exercise, day, standard, multiplier);
    }

    private int catalogStandard(Exercise exercise) {
        return Boolean.TRUE.equals(exercise.getStaticReps()) ? exercise.getStaticRepsValue() : exercise.getDynamicBaseReps();
    }

    private int calculateReps(Exercise exercise, ProgramDay day, int standard, BigDecimal multiplier) {
        if (standard == 0) {
            return 0;
        }
        BigDecimal weightedStandard = BigDecimal.valueOf(standard).multiply(multiplier);
        BigDecimal load = Boolean.TRUE.equals(exercise.getStaticReps()) ? weightedStandard : withScheduleGrowth(weightedStandard, day);
        return load.setScale(0, RoundingMode.HALF_UP)
                .max(BigDecimal.ONE).min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValueExact();
    }

    private BigDecimal withScheduleGrowth(BigDecimal standard, ProgramDay day) {
        BigDecimal step = standard.multiply(BigDecimal.valueOf(5, 2));
        int dayIndex = day.getDayIndex();
        int trainingDays = day.getProgram().trainingDayIndex(dayIndex);
        int rests = dayIndex - trainingDays;
        if (rests == 0) {
            return standard.add(step.multiply(BigDecimal.valueOf(trainingDays)));
        }
        int frequency = day.getProgram().getRestDayFrequency();
        int trainingDaysAfterRest = trainingDays - rests * frequency;
        long stepsAtLimit = frequency - 1L + Math.max(0, trainingDaysAfterRest - 1);
        // После первого отдыха остаётся frequency / 2 шагов, после каждого следующего отклонение от frequency - 1 делится пополам.
        BigDecimal difference = step.multiply(BigDecimal.valueOf(2L - frequency));
        // Хвост меньше десятичного шага не пересекает границу округления, но сохраняет её сторону при точном попадании.
        int exponent = Math.min(rests, difference.setScale(Math.max(1, difference.scale())).unscaledValue().abs().bitLength());
        BigDecimal residual = difference.divide(new BigDecimal(BigInteger.ONE.shiftLeft(exponent)));
        return standard.add(step.multiply(BigDecimal.valueOf(stepsAtLimit))).add(residual);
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
