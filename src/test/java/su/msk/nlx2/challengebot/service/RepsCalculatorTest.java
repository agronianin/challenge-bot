package su.msk.nlx2.challengebot.service;

import org.junit.jupiter.api.Test;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;

import static org.assertj.core.api.Assertions.assertThat;

// Проверяет персональный расчёт по двум замерам и границы количества повторений.
class RepsCalculatorTest {
    private final RepsCalculator calculator = new RepsCalculator();

    // Подтягивания и отжимания масштабируются отдельно, остальные упражнения используют среднее.
    @Test
    void usesGroupSpecificOrAverageMultiplier() {
        assertThat(personalReps("1", 5, 30)).isEqualTo(12);
        assertThat(personalReps("2", 5, 30)).isEqualTo(32);
        assertThat(personalReps(null, 5, 30)).isEqualTo(22);
        assertThat(personalReps("7", 0, 20)).isEqualTo(12);
    }

    // Точная десятичная граница после роста или усреднения не добавляет лишний повтор.
    @Test
    void roundsDecimalLoadsWithoutAnExtraRepetition() {
        assertThat(calculator.calculate(100, 3, 0.05, "ceil")).isEqualTo(110);
        assertThat(personalReps(null, 1, 4)).isEqualTo(6);
        assertThat(personalReps(" 2 ", 2, 22)).isEqualTo(24);
        assertThat(personalReps(null, 2, 8)).isEqualTo(8);
    }

    // Один доступный замер работает для всех групп, нули ограничиваются минимумом, а отсутствие обоих даёт базовую нагрузку.
    @Test
    void fallsBackToAvailableMeasurementAndEnforcesMinimum() {
        assertThat(personalReps("2", 6, null)).isEqualTo(14);
        assertThat(personalReps("1", null, 10)).isEqualTo(12);
        assertThat(personalReps(null, 0, 0)).isEqualTo(6);
        assertThat(personalReps("2", null, null)).isEqualTo(22);
    }

    // При максимальном замере результат ограничивается верхней границей int, а фиксированная нагрузка сохраняется.
    @Test
    void saturatesLargeRepetitionCountsAndKeepsFixedReps() {
        assertThat(personalReps("1", Integer.MAX_VALUE, 0)).isEqualTo(Integer.MAX_VALUE);
        assertThat(calculator.calculate(Integer.MAX_VALUE, 2, 1, "round")).isEqualTo(Integer.MAX_VALUE);

        DayExercise dayExercise = dayExercise("2");
        dayExercise.getExercise().setStaticReps(true);
        assertThat(calculator.calculatePersonalReps(dayExercise, new TgUser(), 0, "ceil")).isEqualTo(2);
    }

    private int personalReps(String group, Integer pullUps, Integer pushUps) {
        TgUser user = new TgUser();
        user.setMaxPullUps(pullUps);
        user.setMaxPushUps(pushUps);
        return calculator.calculatePersonalReps(dayExercise(group), user, 0, "ceil");
    }

    private DayExercise dayExercise(String group) {
        Exercise exercise = new Exercise();
        exercise.setBaseReps(20);
        exercise.setStaticRepsValue(2);
        exercise.setSelectionGroup(group);
        ProgramDay day = new ProgramDay();
        day.setDayIndex(1);
        DayExercise dayExercise = new DayExercise();
        dayExercise.setProgramDay(day);
        dayExercise.setExercise(exercise);
        return dayExercise;
    }
}
