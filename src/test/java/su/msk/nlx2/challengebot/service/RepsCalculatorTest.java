package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;

import static org.assertj.core.api.Assertions.assertThat;

// Проверяет стартовую нагрузку, рост по расписанию и влияние личного коэффициента на итоговое количество.
class RepsCalculatorTest {
    private final RepsCalculator calculator = new RepsCalculator();

    // В первый день рост применяется к половине подходящего максимума или к нагрузке из каталога.
    @Test
    void startsWithHalfOfTheMatchingMaximumOrCatalogLoad() {
        TgUser user = new TgUser();
        user.setMaxPullUps(0);
        user.setMaxPushUps(41);
        ProgramDay firstDay = day(4, 1);
        assertThat(reps(exercise(null, 50, 0), firstDay, user, "1")).isEqualTo(53);
        assertThat(reps(exercise(" 2 ", 40, 0), firstDay, user, "1")).isEqualTo(21);
        assertThat(reps(exercise("1", 20, 2), firstDay, user, "1")).isEqualTo(23);
        user.setMaxPullUps(21);
        assertThat(reps(exercise("1", 20, 0), firstDay, user, "1")).isEqualTo(11);
    }

    // Личный коэффициент применяется к растущему стандарту без промежуточного округления, включая правку базы.
    @Test
    void scalesTheCatalogStandardFractionally() {
        Exercise exercise = exercise(null, 48, 2);
        TgUser user = new TgUser();
        ProgramDay firstDay = day(0, 1);
        assertThat(reps(exercise, firstDay, user, "0.8")).isEqualTo(42);
        assertThat(reps(exercise, firstDay, user, "0.64")).isEqualTo(34);
        assertThat(reps(exercise, firstDay, user, "0.512")).isEqualTo(27);
        exercise.setBaseReps(58);
        assertThat(reps(exercise, firstDay, user, "0.8")).isEqualTo(50);
        // Если округлить стандарт 10,5 до умножения на коэффициент, получится 14 вместо 13.
        assertThat(reps(exercise(null, 10, 0), firstDay, user, "1.25")).isEqualTo(13);
    }

    // Фиксированный стандарт масштабируется, положительная нагрузка остаётся ненулевой, переполнение ограничено.
    @Test
    void keepsPositiveLoadsAndScalesFixedDefaults() {
        Exercise exercise = exercise(null, Integer.MAX_VALUE, 20);
        TgUser user = new TgUser();
        ProgramDay laterDay = day(4, 7);
        assertThat(reps(exercise, laterDay, user, "1.25")).isEqualTo(Integer.MAX_VALUE);
        exercise.setStaticReps(true);
        assertThat(calculator.calculateProgramReps(exercise, laterDay)).isEqualTo(20);
        assertThat(reps(exercise, laterDay, user, "0.6")).isEqualTo(12);
        assertThat(reps(exercise, laterDay, user, "0.000001")).isOne();
        exercise.setStaticRepsValue(0);
        assertThat(reps(exercise, laterDay, user, "1")).isZero();
        exercise.setSelectionGroup(Exercise.PUSH_UPS_GROUP);
        user.setMaxPushUps(41);
        assertThat(reps(exercise, laterDay, user, "0.6")).isEqualTo(12);
    }

    // Четыре тренировки добавляют по пять процентных пунктов, после каждого отдыха остаётся половина прироста.
    @Test
    void growsByFivePointsAndResumesFromHalfAfterEachRest() {
        Exercise exercise = exercise(null, 98, 2);
        assertThat(calculator.calculateProgramReps(exercise, day(4, 1))).isEqualTo(105);
        assertThat(calculator.calculateProgramReps(exercise, day(4, 2))).isEqualTo(110);
        assertThat(calculator.calculateProgramReps(exercise, day(4, 3))).isEqualTo(115);
        assertThat(calculator.calculateProgramReps(exercise, day(4, 4))).isEqualTo(120);
        assertThat(calculator.calculateProgramReps(exercise, day(4, 6))).isEqualTo(110);
        assertThat(calculator.calculateProgramReps(exercise, day(4, 7))).isEqualTo(115);
        assertThat(calculator.calculateProgramReps(exercise, day(4, 9))).isEqualTo(125);
        assertThat(calculator.calculateProgramReps(exercise, day(4, 11))).isEqualTo(113);
        assertThat(calculator.calculateProgramReps(exercise, day(0, 11))).isEqualTo(155);
    }

    // После многих циклов 11,5 остаётся верхней границей, поэтому первый день после отдыха округляется до 11.
    @Test
    void preservesRoundingBoundaryAfterManyRests() {
        assertThat(calculator.calculateProgramReps(exercise(null, 10, 0), day(4, 2_000_000_001))).isEqualTo(11);
    }

    private int reps(Exercise exercise, ProgramDay day, TgUser user, String multiplier) {
        return calculator.calculatePersonalReps(exercise, day, user, new BigDecimal(multiplier));
    }

    private ProgramDay day(int restFrequency, int dayIndex) {
        Program program = new Program();
        program.setRestDayFrequency(restFrequency);
        ProgramDay day = new ProgramDay();
        day.setProgram(program);
        day.setDayIndex(dayIndex);
        return day;
    }

    private Exercise exercise(String group, int base, int staticReps) {
        Exercise exercise = new Exercise();
        exercise.setBaseReps(base);
        exercise.setStaticRepsValue(staticReps);
        exercise.setSelectionGroup(group);
        return exercise;
    }
}
