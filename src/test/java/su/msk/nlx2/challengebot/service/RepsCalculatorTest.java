package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.RepsUnit;

import static org.assertj.core.api.Assertions.assertThat;

// Проверяет стартовую нагрузку и применение сохранённого коэффициента дня и личной оценки.
class RepsCalculatorTest {
    private final RepsCalculator calculator = new RepsCalculator();

    // В первый день основные движения используют 150% своего максимума с округлением, даже если личный коэффициент меньше 1.
    @Test
    void startsWithOneAndAHalfTimesTheMatchingMaximumOrCatalogLoad() {
        TgUser user = new TgUser();
        user.setMaxPullUps(0);
        user.setMaxPushUps(41);
        ProgramDay firstDay = new ProgramDay();
        firstDay.setDayIndex(1);
        assertThat(reps(exercise(null, 50, 0), firstDay, user, "1")).isEqualTo(50);
        assertThat(reps(exercise(" 2 ", 40, 0), firstDay, user, "0.6")).isEqualTo(62);
        assertThat(reps(exercise("1", 20, 2), firstDay, user, "1")).isEqualTo(22);
        user.setMaxPullUps(25);
        assertThat(reps(exercise("1", 20, 0), firstDay, user, "0.6")).isEqualTo(38);
    }

    // Вариант первого упражнения получает поправку уже в день 1. Без замера применяется база карточки.
    @Test
    void adjustsTheStartingLoadBeforeRoundingForEachMovement() {
        TgUser user = new TgUser();
        user.setMaxPullUps(25);
        user.setMaxPushUps(41);
        ProgramDay firstDay = new ProgramDay();
        firstDay.setDayIndex(1);
        Exercise pullUps = exercise("1", 10, 0);
        pullUps.setVariantRepsPercent(75);
        Exercise pushUps = exercise("2", 16, 0);
        pushUps.setVariantRepsPercent(60);

        // Если округлить базу 37,5 до умножения на 75%, получилось бы 29 вместо 28.
        assertThat(reps(pullUps, firstDay, user, "0.6")).isEqualTo(28);
        assertThat(reps(pushUps, firstDay, user, "0.6")).isEqualTo(37);
        user.setMaxPushUps(null);
        assertThat(reps(pushUps, firstDay, user, "1")).isEqualTo(16);
    }

    // Поправка варианта сочетается с календарной прибавкой и личной оценкой только для динамических повторений на первом месте.
    @Test
    void growsOnlyFirstDynamicPullUpsOrPushUps() {
        ProgramDay day = new ProgramDay();
        day.setDayIndex(2);
        day.setLoadCoefficient(new BigDecimal("1.05"));
        TgUser user = new TgUser();
        user.setMaxPullUps(25);
        user.setMaxPushUps(40);
        // Модератор может перенести основное движение с первого места на другое.
        Exercise pullUps = exercise("1", 15, 0);
        pullUps.setVariantRepsPercent(75);
        assertThat(reps(pullUps, day, user, "0.8")).isEqualTo(24);
        assertThat(calculator.calculatePersonalReps(pullUps, day, user, new BigDecimal("0.8"), false)).isEqualTo(30);
        assertThat(reps(exercise("2", 10, 0), day, user, "1")).isEqualTo(63);
        assertThat(reps(exercise(null, 98, 2), day, user, "0.8")).isEqualTo(80);
        assertThat(reps(exercise(null, 10, 0), day, user, "1.25")).isEqualTo(13);
        // Секунды и фиксированная нагрузка могут встречаться в старых карточках основных групп.
        pullUps.setRepsUnit(RepsUnit.SEC);
        assertThat(reps(pullUps, day, user, "0.8")).isEqualTo(32);
        pullUps.setRepsUnit(RepsUnit.REPS);
        pullUps.setStaticReps(true);
        assertThat(reps(pullUps, day, user, "0.8")).isEqualTo(30);
    }

    // Фиксированный стандарт использует личный коэффициент, а итоговая нагрузка соблюдает нижнюю и верхнюю границы.
    @Test
    void appliesPersonalMultiplierToFixedLoadAndKeepsBounds() {
        Exercise exercise = exercise(null, Integer.MAX_VALUE, 20);
        TgUser user = new TgUser();
        ProgramDay day = new ProgramDay();
        day.setLoadCoefficient(new BigDecimal("1.5"));
        assertThat(reps(exercise, day, user, "1.25")).isEqualTo(Integer.MAX_VALUE);
        exercise.setStaticReps(true);
        assertThat(reps(exercise, day, user, "0.6")).isEqualTo(12);
        assertThat(reps(exercise, day, user, "0.000001")).isOne();
        exercise.setStaticRepsValue(0);
        assertThat(reps(exercise, day, user, "1")).isZero();
    }

    private int reps(Exercise exercise, ProgramDay day, TgUser user, String multiplier) {
        return calculator.calculatePersonalReps(exercise, day, user, new BigDecimal(multiplier), true);
    }

    private Exercise exercise(String group, int base, int staticReps) {
        Exercise exercise = new Exercise();
        exercise.setBaseReps(base);
        exercise.setStaticRepsValue(staticReps);
        exercise.setSelectionGroup(group);
        return exercise;
    }
}
