package su.msk.nlx2.challengebot.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.model.PastExercise;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.ProgramDay;

@Service
public class ExerciseSelector {
    private static final DifficultyRange[][] DIFFICULTY_RANGES = {
            {new DifficultyRange(1, 1), new DifficultyRange(1, 2), new DifficultyRange(2, 3)},
            {new DifficultyRange(1, 2), new DifficultyRange(2, 3), new DifficultyRange(2, 3)},
            {new DifficultyRange(2, 2), new DifficultyRange(2, 3), new DifficultyRange(3, 4)},
            {new DifficultyRange(2, 3), new DifficultyRange(3, 4), new DifficultyRange(3, 5)},
            {new DifficultyRange(3, 4), new DifficultyRange(3, 5), new DifficultyRange(4, 5)}
    };

    public boolean canSelectDailyExercises(List<Exercise> allExercises, int trainingDays) {
        List<Exercise> enabled = allExercises.stream().filter(exercise -> Boolean.TRUE.equals(exercise.getEnabled())).toList();
        return enabled.stream().anyMatch(exercise -> Exercise.PULL_UPS_GROUP.equals(exercise.normalizedSelectionGroup()))
                && (trainingDays == 1 || enabled.stream().anyMatch(exercise -> Exercise.PUSH_UPS_GROUP.equals(exercise.normalizedSelectionGroup())))
                && enabled.stream().filter(exercise -> exercise.normalizedSelectionGroup() == null).limit(2).count() == 2;
    }

    public List<Exercise> selectDailyExercises(List<Exercise> allExercises, ProgramDay day, List<PastExercise> history) {
        Program program = day.getProgram();
        if (day.isRestDay()) {
            return List.of();
        }
        int trainingDay = program.trainingDayIndex(day.getDayIndex());
        int trainingDays = program.trainingDayIndex(program.getDaysTotal());
        Map<Integer, Exercise> byId = new HashMap<>();
        allExercises.forEach(exercise -> byId.put(exercise.getId(), exercise));

        Map<Integer, Integer> uses = new HashMap<>();
        Map<Integer, Integer> lastUsed = new HashMap<>();
        Set<String> previousTypes = new HashSet<>();
        String expectedGroup = trainingDay % 2 == 1 ? Exercise.PULL_UPS_GROUP : Exercise.PUSH_UPS_GROUP;
        int previousDay = 0;
        // Первая запись каждого дня соответствует первому слоту.
        for (PastExercise entry : history) {
            Exercise exercise = byId.get(entry.exerciseId());
            if (entry.dayIndex() != previousDay) {
                previousDay = entry.dayIndex();
                previousTypes.clear();
                String group = exercise == null ? null : exercise.normalizedSelectionGroup();
                if (Exercise.PULL_UPS_GROUP.equals(group) || Exercise.PUSH_UPS_GROUP.equals(group)) {
                    int elapsed = trainingDay - program.trainingDayIndex(previousDay);
                    expectedGroup = elapsed % 2 == 0 ? group : oppositeGroup(group);
                }
            }
            uses.merge(entry.exerciseId(), 1, Integer::sum);
            lastUsed.put(entry.exerciseId(), entry.dayIndex());
            if (exercise != null) {
                addTypes(previousTypes, exercise);
            }
        }

        Exercise first = firstExercise(allExercises, expectedGroup);
        if (first == null || program.getExercisesPerDay() < 1) {
            return List.of();
        }
        List<Exercise> regular = new ArrayList<>(allExercises.stream()
                .filter(exercise -> Boolean.TRUE.equals(exercise.getEnabled()) && exercise.normalizedSelectionGroup() == null)
                .toList());
        if (regular.size() < program.getExercisesPerDay() - 1) {
            return List.of();
        }

        DifficultyRange range = difficultyRange(program.getDifficulty(), trainingDay, trainingDays);
        List<Exercise> selected = new ArrayList<>();
        selected.add(first);
        Set<String> selectedTypes = new HashSet<>();
        addTypes(selectedTypes, first);
        Comparator<Exercise> order = Comparator.comparingInt((Exercise exercise) -> uses.getOrDefault(exercise.getId(), 0))
                .thenComparingInt(exercise -> lastUsed.getOrDefault(exercise.getId(), 0))
                .thenComparingInt(exercise -> range.distance(exercise.getDifficulty()))
                .thenComparingInt(exercise -> excessTypes(exercise, selectedTypes, program.getTypesPerDay()))
                .thenComparingLong(exercise -> sharedTypes(exercise, previousTypes))
                .thenComparingLong(exercise -> sharedTypes(exercise, selectedTypes))
                .thenComparing(Exercise::getId);
        while (selected.size() < program.getExercisesPerDay()) {
            Exercise next = regular.stream().min(order).orElseThrow();
            regular.remove(next);
            selected.add(next);
            addTypes(selectedTypes, next);
        }
        return selected;
    }

    private Exercise firstExercise(List<Exercise> allExercises, String expectedGroup) {
        return allExercises.stream()
                .filter(exercise -> Boolean.TRUE.equals(exercise.getEnabled()) && expectedGroup.equals(exercise.normalizedSelectionGroup()))
                .min(Comparator.comparing(Exercise::getId))
                .orElse(null);
    }

    private String oppositeGroup(String group) {
        return Exercise.PULL_UPS_GROUP.equals(group) ? Exercise.PUSH_UPS_GROUP : Exercise.PULL_UPS_GROUP;
    }

    private int excessTypes(Exercise exercise, Set<String> selectedTypes, int typesPerDay) {
        Set<String> combined = new HashSet<>(selectedTypes);
        addTypes(combined, exercise);
        return Math.max(0, combined.size() - typesPerDay);
    }

    private void addTypes(Set<String> types, Exercise exercise) {
        exercise.getTypes().stream().map(ExerciseType::getName).forEach(types::add);
    }

    private long sharedTypes(Exercise exercise, Set<String> types) {
        return exercise.getTypes().stream().map(ExerciseType::getName).filter(types::contains).count();
    }

    private DifficultyRange difficultyRange(int difficulty, int trainingDay, int trainingDays) {
        int phase = trainingDay == 1 ? 0 : (int) Math.min(2, 3L * (trainingDay - 1) / (trainingDays - 1));
        return DIFFICULTY_RANGES[difficulty - 1][phase];
    }

    private record DifficultyRange(int min, int max) {
        int distance(int difficulty) {
            return Math.max(0, Math.max(min - difficulty, difficulty - max));
        }
    }
}
