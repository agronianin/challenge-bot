package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExercisePreference;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;
import su.msk.nlx2.challengebot.repository.ExercisePreferenceRepository;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;

@Service
@RequiredArgsConstructor
public class ExerciseFeedbackService {
    private final ExercisePreferenceRepository preferences;
    private final ExerciseRepository exercises;
    private final ExerciseAlternativeService alternatives;
    private final RepsCalculator repsCalculator;

    @Transactional
    public PersonalExercise issue(DayExercise assignment, TgUser user) {
        Exercise original = assignment.getExercise();
        Exercise exercise = resolve(original, user, new HashSet<>()).orElse(null);
        boolean substituted = exercise == null || !exercise.getId().equals(original.getId());
        if (substituted) {
            preferences.retirePreviousAssignment(user.getId(), original.getId(), assignment.getId());
        }
        return exercise == null ? null : issue(assignment.getId(), exercise, user, substituted);
    }

    public boolean isPending(int assignmentId, int exerciseId, TgUser user) {
        return preferences.find(user.getId(), exerciseId)
                .filter(preference -> Objects.equals(preference.assignmentId(), assignmentId) && !preference.rated())
                .isPresent();
    }

    public boolean rate(int assignmentId, int exerciseId, TgUser user, BigDecimal factor) {
        return preferences.rate(user.getId(), exerciseId, assignmentId, factor) > 0;
    }

    public boolean markUnavailable(int assignmentId, int exerciseId, TgUser user) {
        return preferences.markUnavailable(user.getId(), exerciseId, assignmentId) > 0;
    }

    public boolean skipAlternative(int assignmentId, int exerciseId, TgUser user) {
        return preferences.chooseReplacement(user.getId(), exerciseId, assignmentId, null) > 0;
    }

    public Optional<Exercise> alternative(int exerciseId, TgUser user) {
        return exercises.findById(exerciseId).flatMap(exercise -> resolveAlternative(
                exercise, preference(exercise, user), user, new HashSet<>(Set.of(exerciseId))));
    }

    @Transactional
    public PersonalExercise acceptAlternative(int assignmentId, int exerciseId, int alternativeId, TgUser user) {
        ExercisePreference current = preferences.find(user.getId(), exerciseId).orElse(null);
        if (current == null || !Objects.equals(current.assignmentId(), assignmentId) || !current.alternativeOpen()) {
            return null;
        }
        Exercise replacement = alternative(exerciseId, user).filter(exercise -> exercise.getId().equals(alternativeId)).orElse(null);
        if (replacement == null) {
            return null;
        }
        PersonalExercise issued = issue(assignmentId, replacement, user, true);
        if (issued != null) {
            preferences.chooseReplacement(user.getId(), exerciseId, assignmentId, alternativeId);
        }
        return issued;
    }

    private PersonalExercise issue(int assignmentId, Exercise exercise, TgUser user, boolean replacement) {
        if (preferences.issue(user.getId(), exercise.getId(), assignmentId) == 0) {
            return null;
        }
        BigDecimal multiplier = preference(exercise, user).multiplier();
        return new PersonalExercise(exercise, repsCalculator.calculatePersonalReps(exercise, user, multiplier), replacement);
    }

    private Optional<Exercise> resolve(Exercise exercise, TgUser user, Set<Integer> seen) {
        if (!seen.add(exercise.getId())) {
            return Optional.empty();
        }
        ExercisePreference personal = preference(exercise, user);
        if (personal.needsAlternative() || Integer.valueOf(0).equals(repsCalculator.anchorMaximum(exercise, user))) {
            return resolveAlternative(exercise, personal, user, seen);
        }
        return Optional.of(exercise);
    }

    private Optional<Exercise> resolveAlternative(Exercise source, ExercisePreference personal, TgUser user, Set<Integer> seen) {
        // Повторно проверяем выбор после правок каталога, иначе ищем действующий вариант.
        Optional<Exercise> saved = Optional.ofNullable(personal.replacementId()).flatMap(exercises::findById)
                .filter(exercise -> alternatives.isValidAlternative(source, exercise));
        return saved.flatMap(exercise -> resolve(exercise, user, seen))
                .or(() -> alternatives.findAlternative(source).flatMap(exercise -> resolve(exercise, user, seen)));
    }

    private ExercisePreference preference(Exercise exercise, TgUser user) {
        return preferences.find(user.getId(), exercise.getId()).orElseGet(
                () -> new ExercisePreference(BigDecimal.ONE, null, false, null, false, false));
    }
}
