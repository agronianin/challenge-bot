package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.TgUser;

import static org.assertj.core.api.Assertions.assertThat;

// Проверяет стартовую нагрузку и влияние личного коэффициента на итоговое количество.
class RepsCalculatorTest {
    private final RepsCalculator calculator = new RepsCalculator();

    // Максимумы подтягиваний и отжиманий независимы, у остальных упражнений старт задан в каталоге.
    @Test
    void startsWithHalfOfTheMatchingMaximumOrCatalogLoad() {
        TgUser user = new TgUser();
        user.setMaxPullUps(0);
        user.setMaxPushUps(13);
        assertThat(reps(exercise(null, 50, 0), user, "1")).isEqualTo(50);
        assertThat(reps(exercise(" 2 ", 40, 0), user, "1")).isEqualTo(6);
        assertThat(reps(exercise("1", 20, 2), user, "1")).isEqualTo(22);
        user.setMaxPullUps(5);
        assertThat(reps(exercise("1", 20, 0), user, "1")).isEqualTo(2);
    }

    // После снижения меняется доля от стандарта, а правка стандарта корректирует итог на ту же долю.
    @Test
    void scalesTheCatalogStandardFractionally() {
        Exercise exercise = exercise(null, 48, 2);
        TgUser user = new TgUser();
        assertThat(reps(exercise, user, "0.8")).isEqualTo(40);
        assertThat(reps(exercise, user, "0.64")).isEqualTo(32);
        assertThat(reps(exercise, user, "0.512")).isEqualTo(26);
        exercise.setBaseReps(58);
        assertThat(reps(exercise, user, "0.8")).isEqualTo(48);
    }

    // Фиксированный стандарт масштабируется, положительная нагрузка остаётся ненулевой, переполнение ограничено.
    @Test
    void keepsPositiveLoadsAndScalesFixedDefaults() {
        Exercise exercise = exercise(null, Integer.MAX_VALUE, 20);
        TgUser user = new TgUser();
        assertThat(reps(exercise, user, "1.25")).isEqualTo(Integer.MAX_VALUE);
        exercise.setStaticReps(true);
        assertThat(reps(exercise, user, "0.6")).isEqualTo(12);
        assertThat(reps(exercise, user, "0.000001")).isOne();
        exercise.setStaticRepsValue(0);
        assertThat(reps(exercise, user, "1")).isZero();
    }

    private int reps(Exercise exercise, TgUser user, String multiplier) {
        return calculator.calculatePersonalReps(exercise, user, new BigDecimal(multiplier));
    }

    private Exercise exercise(String group, int base, int staticReps) {
        Exercise exercise = new Exercise();
        exercise.setBaseReps(base);
        exercise.setStaticRepsValue(staticReps);
        exercise.setSelectionGroup(group);
        return exercise;
    }
}
