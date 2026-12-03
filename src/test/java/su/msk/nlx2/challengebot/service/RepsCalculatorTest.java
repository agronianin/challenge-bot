package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;

import static org.assertj.core.api.Assertions.assertThat;

// Проверяет стартовую нагрузку и применение сохранённого коэффициента дня и личной оценки.
class RepsCalculatorTest {
    private final RepsCalculator calculator = new RepsCalculator();

    // В первый день стандарт совпадает с базой из каталога или половиной соответствующего личного максимума.
    @Test
    void startsWithHalfOfTheMatchingMaximumOrCatalogLoad() {
        TgUser user = new TgUser();
        user.setMaxPullUps(0);
        user.setMaxPushUps(41);
        ProgramDay firstDay = new ProgramDay();
        assertThat(reps(exercise(null, 50, 0), firstDay, user, "1")).isEqualTo(50);
        assertThat(reps(exercise(" 2 ", 40, 0), firstDay, user, "1")).isEqualTo(20);
        assertThat(reps(exercise("1", 20, 2), firstDay, user, "1")).isEqualTo(22);
        user.setMaxPullUps(21);
        assertThat(reps(exercise("1", 20, 0), firstDay, user, "1")).isEqualTo(10);
    }

    // Нагрузка с коэффициентом дня и личной оценкой округляется один раз после умножения.
    @Test
    void multipliesTheStoredDayCoefficientAndPersonalMultiplier() {
        ProgramDay day = new ProgramDay();
        day.setLoadCoefficient(new BigDecimal("1.157625"));
        TgUser user = new TgUser();
        assertThat(reps(exercise(null, 98, 2), day, user, "0.8")).isEqualTo(93);
        day.setLoadCoefficient(new BigDecimal("1.05"));
        assertThat(reps(exercise(null, 10, 0), day, user, "1.25")).isEqualTo(13);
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
        return calculator.calculatePersonalReps(exercise, day, user, new BigDecimal(multiplier));
    }

    private Exercise exercise(String group, int base, int staticReps) {
        Exercise exercise = new Exercise();
        exercise.setBaseReps(base);
        exercise.setStaticRepsValue(staticReps);
        exercise.setSelectionGroup(group);
        return exercise;
    }
}
