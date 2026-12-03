package su.msk.nlx2.challengebot.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.model.PastExercise;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.ProgramDay;

// Проверяет чередование базы и подбор остальных упражнений.
class ExerciseSelectorTest {
    private final ExerciseSelector selector = new ExerciseSelector();

    // Выходной не меняет очередь, а история старой программы задаёт первый слот.
    @Test
    void alternatesAfterTheLastSavedFirstSlotAcrossRestDays() {
        Program program = new Program();
        program.setDaysTotal(5);
        program.setRestDayFrequency(2);
        List<Exercise> catalog = List.of(exercise(1, "1", 1), exercise(2, "2", 1), exercise(3, null, 2), exercise(4, null, 2));

        assertThat(select(catalog, program, 1, List.of())).containsExactly(1, 3, 4);
        assertThat(select(catalog, program, 2, List.of())).containsExactly(2, 3, 4);
        assertThat(select(catalog, program, 3, List.of())).isEmpty();
        assertThat(select(catalog, program, 4, List.of())).containsExactly(1, 3, 4);
        assertThat(select(catalog, program, 4, List.of(new PastExercise(2, 1), new PastExercise(2, 3), new PastExercise(2, 4))))
                .containsExactly(2, 3, 4);
        assertThat(select(catalog, program, 5, List.of(new PastExercise(2, 1)))).containsExactly(1, 3, 4);
    }

    // Для нескольких тренировок нужны обе включённые группы, для одной — группа 1.
    @Test
    void requiresEnabledExercisesFromTheExpectedGroupAndOrdinaryPool() {
        Program program = new Program();
        program.setDaysTotal(2);
        Exercise disabled = exercise(2, "2", 1);
        disabled.setEnabled(false);
        Exercise disabledOrdinary = exercise(5, null, 2);
        disabledOrdinary.setEnabled(false);
        List<Exercise> catalog = List.of(exercise(1, "1", 1), disabled, exercise(3, null, 2), exercise(4, "", 2), disabledOrdinary);

        assertThat(selector.canSelectDailyExercises(catalog, 1)).isTrue();
        assertThat(selector.canSelectDailyExercises(catalog, 2)).isFalse();
        assertThat(select(catalog, program, 2, List.of())).isEmpty();
        assertThat(select(catalog, program, 1, List.of())).containsExactly(1, 3, 4);
        assertThat(select(List.of(catalog.getFirst(), catalog.get(2), disabledOrdinary), program, 1, List.of())).isEmpty();
    }

    // Остаток свежего пула дополняется наименее частыми и самыми давними повторами.
    @Test
    void exhaustsThePoolBeforeRepeatingAndBalancesUsesAndAge() {
        Program program = new Program();
        program.setDaysTotal(4);
        program.setDifficulty(1);
        List<Exercise> catalog = List.of(
                exercise(1, "1", 1),
                exercise(2, "2", 1),
                exercise(3, null, 1),
                exercise(4, null, 1),
                exercise(5, null, 5),
                exercise(6, "3", 1),
                exercise(7, null, 1),
                exercise(8, null, 1)
        );
        List<PastExercise> history = new ArrayList<>();
        List<List<Integer>> selected = new ArrayList<>();
        for (int day = 1; day <= 4; day++) {
            List<Integer> ids = select(catalog, program, day, history);
            selected.add(ids);
            for (int id : ids) {
                history.add(new PastExercise(day, id));
            }
        }
        assertThat(selected).containsExactly(List.of(1, 3, 4), List.of(2, 7, 8), List.of(1, 5, 3), List.of(2, 4, 7));
    }

    // Для свежих упражнений диапазон зависит от сложности и этапа.
    @Test
    void targetsTheDifficultyRangeOfTheCurrentTrainingStage() {
        Program program = new Program();
        program.setDaysTotal(8);
        program.setRestDayFrequency(2);
        List<Exercise> catalog = new ArrayList<>(List.of(exercise(1, "1", 1), exercise(2, "2", 1)));
        for (int level = 1; level <= 5; level++) {
            catalog.add(exercise(level * 10, null, level));
            catalog.add(exercise(level * 10 + 1, null, level));
        }
        program.setDifficulty(1);
        assertThat(select(catalog, program, 1, List.of())).containsExactly(1, 10, 11);
        assertThat(select(catalog, program, 5, List.of())).containsExactly(2, 10, 11);
        assertThat(select(catalog, program, 8, List.of())).containsExactly(2, 20, 21);
        program.setDifficulty(5);
        assertThat(select(catalog, program, 1, List.of())).containsExactly(1, 30, 31);
        assertThat(select(catalog, program, 8, List.of())).containsExactly(2, 40, 41);
    }

    // При одинаковой сложности учитываются лимит типов и последняя тренировка.
    @Test
    void prefersRemainingTypesWithinTheDailyLimit() {
        Program program = new Program();
        program.setDaysTotal(3);
        List<Exercise> catalog = List.of(
                exercise(1, "1", 1, "base"),
                exercise(2, "2", 1, "base"),
                exercise(3, null, 3, "old"),
                exercise(4, null, 3, "new"),
                exercise(5, null, 3, "other"),
                exercise(6, null, 3, "new"),
                exercise(7, null, 3, "old")
        );

        assertThat(select(catalog, program, 2, List.of(new PastExercise(1, 1), new PastExercise(1, 7)))).containsExactly(2, 4, 6);
    }

    private List<Integer> select(List<Exercise> catalog, Program program, int dayIndex, List<PastExercise> history) {
        ProgramDay day = new ProgramDay();
        day.setDayIndex(dayIndex);
        day.setProgram(program);
        return selector.selectDailyExercises(catalog, day, history).stream().map(Exercise::getId).toList();
    }

    private Exercise exercise(int id, String group, int difficulty, String... types) {
        Exercise exercise = new Exercise();
        exercise.setId(id);
        exercise.setSelectionGroup(group);
        exercise.setDifficulty(difficulty);
        for (String name : types) {
            ExerciseType type = new ExerciseType();
            type.setName(name);
            exercise.getTypes().add(type);
        }
        return exercise;
    }
}
