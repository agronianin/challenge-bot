package su.msk.nlx2.challengebot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;

// Проверяем пригодность заданных и встроенных облегчённых замен.
class ExerciseAlternativeServiceTest {
    private final ExerciseRepository exercises = mock(ExerciseRepository.class);
    private final ExerciseAlternativeService alternatives = new ExerciseAlternativeService(exercises);

    // У обычного упражнения бот предлагает только явно заданную подходящую замену и проверяет её актуальность.
    @Test
    void requiresAnExplicitEnabledEasierRelatedExercise() {
        Exercise source = exercise(10, null, 4, "Balance");
        Exercise candidate = exercise(20, null, 2, "Balance");
        when(exercises.findById(20)).thenReturn(Optional.of(candidate));
        assertThat(alternatives.findAlternative(source)).isEmpty();
        source.setAlternativeExerciseId(20);
        assertThat(alternatives.findAlternative(source)).contains(candidate);

        candidate.setEnabled(false);
        assertThat(alternatives.findAlternative(source)).isEmpty();
        candidate.setEnabled(true);
        candidate.setDifficulty(4);
        assertThat(alternatives.findAlternative(source)).isEmpty();
        candidate.setDifficulty(2);
        candidate.getTypes().clear();
        assertThat(alternatives.findAlternative(source)).isEmpty();
        assertThat(alternatives.isValidAlternative(source, source)).isFalse();
    }

    // Даже для базы уровня 1 доступна профильная стартовая замена, если она включена.
    @Test
    void usesOnlyTheMatchingStarterAlternativeForAnAnchor() {
        Exercise pullUps = exercise(10, Exercise.PULL_UPS_GROUP, 1, "Back");
        Exercise pushUps = exercise(20, Exercise.PUSH_UPS_GROUP, 1, "Arms");
        Exercise assisted = exercise(30, Exercise.PULL_UPS_ALTERNATIVE_GROUP, 1, "Back");
        Exercise wall = exercise(40, Exercise.PUSH_UPS_ALTERNATIVE_GROUP, 1, "Arms");
        when(exercises.findBySelectionGroup(Exercise.PULL_UPS_ALTERNATIVE_GROUP)).thenReturn(Optional.of(assisted));
        when(exercises.findBySelectionGroup(Exercise.PUSH_UPS_ALTERNATIVE_GROUP)).thenReturn(Optional.of(wall));
        assertThat(alternatives.findAlternative(pullUps)).contains(assisted);
        assertThat(alternatives.findAlternative(pushUps)).contains(wall);
        assertThat(alternatives.isValidAlternative(pullUps, wall)).isFalse();
        assisted.setEnabled(false);
        assertThat(alternatives.findAlternative(pullUps)).isEmpty();
    }

    private Exercise exercise(int id, String group, int difficulty, String typeName) {
        Exercise exercise = new Exercise();
        exercise.setId(id);
        exercise.setSelectionGroup(group);
        exercise.setDifficulty(difficulty);
        ExerciseType type = new ExerciseType();
        type.setName(typeName);
        exercise.getTypes().add(type);
        return exercise;
    }
}
