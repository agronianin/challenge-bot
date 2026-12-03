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
import su.msk.nlx2.challengebot.repository.DayExerciseRepository;
import su.msk.nlx2.challengebot.repository.ExercisePreferenceRepository;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;

@Service
@RequiredArgsConstructor
public class ExerciseFeedbackService {
    private final ExercisePreferenceRepository preferences;
    private final ExerciseRepository exercises;
    private final DayExerciseRepository assignments;
    private final ExerciseAlternativeService alternatives;
    private final RepsCalculator repsCalculator;

    @Transactional
    public PersonalExercise issue(DayExercise assignment, TgUser user) {
        Exercise original = assignment.getExercise();
        Exercise exercise = resolve(original, assignment.getId(), user, new HashSet<>()).orElse(null);
        boolean substituted = exercise == null || !exercise.getId().equals(original.getId());
        if (substituted) {
            preferences.retirePreviousAssignment(user.getId(), original.getId(), assignment.getId());
        }
        return exercise == null ? null : issue(assignment, exercise, user, substituted);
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

    public Optional<Exercise> alternative(int assignmentId, int exerciseId, TgUser user) {
        return exercises.findById(exerciseId).flatMap(alternatives::findAlternative)
                .flatMap(exercise -> resolve(exercise, assignmentId, user, new HashSet<>(Set.of(exerciseId))));
    }

    @Transactional
    public PersonalExercise acceptAlternative(int assignmentId, int exerciseId, int alternativeId, TgUser user) {
        ExercisePreference current = preferences.find(user.getId(), exerciseId).orElse(null);
        if (current == null || !Objects.equals(current.assignmentId(), assignmentId) || !current.alternativeOpen()) {
            return null;
        }
        Exercise replacement = alternative(assignmentId, exerciseId, user).filter(exercise -> exercise.getId().equals(alternativeId)).orElse(null);
        if (replacement == null) {
            return null;
        }
        DayExercise assignment = assignments.findById(assignmentId).orElse(null);
        if (assignment == null) {
            return null;
        }
        PersonalExercise issued = issue(assignment, replacement, user, true);
        if (issued != null) {
            preferences.chooseReplacement(user.getId(), exerciseId, assignmentId, alternativeId);
        }
        return issued;
    }

    private PersonalExercise issue(DayExercise assignment, Exercise exercise, TgUser user, boolean replacement) {
        if (preferences.issue(user.getId(), exercise.getId(), assignment.getId()) == 0) {
            return null;
        }
        BigDecimal multiplier = preference(exercise, user).multiplier();
        int reps = repsCalculator.calculatePersonalReps(exercise, assignment.getProgramDay(), user, multiplier);
        return new PersonalExercise(exercise, reps, replacement);
    }

    private Optional<Exercise> resolve(Exercise exercise, int assignmentId, TgUser user, Set<Integer> seen) {
        if (!seen.add(exercise.getId())) {
            return Optional.empty();
        }
        ExercisePreference personal = preference(exercise, user);
        if (Objects.equals(personal.assignmentId(), assignmentId) && personal.needsAlternative()) {
            return Optional.ofNullable(personal.replacementId()).flatMap(exercises::findById)
                    .filter(replacement -> alternatives.isValidAlternative(exercise, replacement))
                    .flatMap(replacement -> resolve(replacement, assignmentId, user, seen));
        }
        if (Integer.valueOf(0).equals(repsCalculator.anchorMaximum(exercise, user))) {
            return alternatives.findAlternative(exercise).flatMap(replacement -> resolve(replacement, assignmentId, user, seen));
        }
        return Optional.of(exercise);
    }

    private ExercisePreference preference(Exercise exercise, TgUser user) {
        return preferences.find(user.getId(), exercise.getId()).orElseGet(
                () -> new ExercisePreference(BigDecimal.ONE, null, false, null, false, false));
    }
}
