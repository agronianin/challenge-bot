package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
import su.msk.nlx2.challengebot.repository.PersonalDayCardRepository;

@Service
@RequiredArgsConstructor
public class ExerciseFeedbackService {
    private final ExercisePreferenceRepository preferences;
    private final ExerciseRepository exercises;
    private final DayExerciseRepository assignments;
    private final ExerciseAlternativeService alternatives;
    private final RepsCalculator repsCalculator;
    private final PersonalDayCardRepository cards;

    @Transactional
    public PersonalExercise issue(DayExercise assignment, TgUser user) {
        Exercise original = assignment.getExercise();
        Exercise exercise = resolveAssignment(assignment, user);
        boolean substituted = exercise == null || !exercise.getId().equals(original.getId());
        if (substituted) {
            preferences.retirePreviousAssignment(user.getId(), original.getId(), assignment.getId());
        }
        return exercise == null ? null : issue(assignment, exercise, user, substituted);
    }

    @Transactional(readOnly = true)
    public Map<Integer, PersonalExercise> preview(List<DayExercise> dayExercises, TgUser user) {
        Set<Integer> scheduled = new HashSet<>();
        dayExercises.forEach(assignment -> scheduled.add(assignment.getExercise().getId()));
        Set<Integer> shown = new HashSet<>();
        Map<Integer, PersonalExercise> previews = new HashMap<>();
        for (DayExercise assignment : dayExercises) {
            Exercise exercise = resolveAssignment(assignment, user);
            if (exercise == null) {
                continue;
            }
            boolean replacement = !exercise.getId().equals(assignment.getExercise().getId());
            if ((!replacement || !scheduled.contains(exercise.getId())) && shown.add(exercise.getId())) {
                previews.put(assignment.getId(), describe(assignment, exercise, user, replacement));
            }
        }
        return previews;
    }

    private Exercise resolveAssignment(DayExercise assignment, TgUser user) {
        return resolve(assignment.getExercise(), assignment.getId(), user, new HashSet<>()).orElse(null);
    }

    public boolean isPending(int assignmentId, int exerciseId, TgUser user) {
        return preferences.find(user.getId(), exerciseId)
                .filter(preference -> Objects.equals(preference.assignmentId(), assignmentId) && !preference.rated())
                .isPresent();
    }

    public boolean canChooseAlternative(int assignmentId, int exerciseId, TgUser user) {
        return preferences.find(user.getId(), exerciseId)
                .filter(preference -> Objects.equals(preference.assignmentId(), assignmentId) && preference.alternativeOpen())
                .isPresent();
    }

    public Optional<Integer> activeDay(int assignmentId, TgUser user) {
        return preferences.activeDay(user.getId(), assignmentId);
    }

    @Transactional
    public boolean rate(int assignmentId, int exerciseId, TgUser user, String choice, BigDecimal factor) {
        if (activeDay(assignmentId, user).isEmpty() || preferences.rate(user.getId(), exerciseId, assignmentId, factor) == 0) {
            return false;
        }
        cards.recordRating(assignmentId, exerciseId, user.getId(), choice);
        return true;
    }

    @Transactional
    public boolean markUnavailable(int assignmentId, int exerciseId, TgUser user) {
        if (activeDay(assignmentId, user).isEmpty() || preferences.markUnavailable(user.getId(), exerciseId, assignmentId) == 0) {
            return false;
        }
        cards.recordRating(assignmentId, exerciseId, user.getId(), "no");
        return true;
    }

    @Transactional
    public boolean skipAlternative(int assignmentId, int exerciseId, TgUser user) {
        if (activeDay(assignmentId, user).isEmpty() || preferences.chooseReplacement(user.getId(), exerciseId, assignmentId, null) == 0) {
            return false;
        }
        cards.recordRating(assignmentId, exerciseId, user.getId(), "skip");
        return true;
    }

    public Optional<Exercise> alternative(int assignmentId, int exerciseId, TgUser user) {
        return exercises.findById(exerciseId).flatMap(alternatives::findAlternative)
                .flatMap(exercise -> resolve(exercise, assignmentId, user, new HashSet<>(Set.of(exerciseId))))
                .filter(exercise -> preferences.canIssue(user.getId(), exercise.getId(), assignmentId));
    }

    @Transactional
    public PersonalExercise acceptAlternative(int assignmentId, int exerciseId, int alternativeId, TgUser user) {
        if (!canChooseAlternative(assignmentId, exerciseId, user) || activeDay(assignmentId, user).isEmpty()) {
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
            cards.recordRating(assignmentId, exerciseId, user.getId(), "choose");
        }
        return issued;
    }

    private PersonalExercise issue(DayExercise assignment, Exercise exercise, TgUser user, boolean replacement) {
        if (preferences.issue(user.getId(), exercise.getId(), assignment.getId()) == 0) {
            return null;
        }
        return describe(assignment, exercise, user, replacement);
    }

    private PersonalExercise describe(DayExercise assignment, Exercise exercise, TgUser user, boolean replacement) {
        BigDecimal multiplier = preference(exercise, user).multiplier();
        int reps = repsCalculator.calculatePersonalReps(exercise, assignment.getProgramDay(), user, multiplier, assignment.isFirstOfDay());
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
