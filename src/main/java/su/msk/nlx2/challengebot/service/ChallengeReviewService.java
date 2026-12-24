package su.msk.nlx2.challengebot.service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.repository.DayExerciseRepository;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ProgramAdminRepository;

@Service
@RequiredArgsConstructor
public class ChallengeReviewService {
    private final ProgramAdminRepository programAdmins;
    private final DayExerciseRepository assignments;
    private final ExerciseRepository exercises;

    @Transactional(readOnly = true)
    public List<Exercise> replacementOptions(int assignmentId, int revision, TgUser user) {
        DayExercise assignment = findReview(assignmentId, revision, user).orElse(null);
        if (assignment == null) {
            return List.of();
        }
        Set<Integer> assigned = assignments.findByProgramDay_IdOrderById(assignment.getProgramDay().getId()).stream()
                .map(entry -> entry.getExercise().getId())
                .collect(Collectors.toSet());
        return exercises.findAll().stream()
                .filter(this::canUseExercise)
                .filter(exercise -> !assigned.contains(exercise.getId()))
                .sorted(Comparator.comparing(Exercise::getName, String.CASE_INSENSITIVE_ORDER).thenComparing(Exercise::getId))
                .toList();
    }

    @Transactional
    public ProgramActionResult approve(int assignmentId, int revision, TgUser user) {
        DayExercise assignment = findReview(assignmentId, revision, user).orElse(null);
        if (assignment == null || !canUseExercise(assignment.getExercise())) {
            return ProgramActionResult.NOT_FOUND;
        }
        if (assignment.isReviewApproved()) {
            return ProgramActionResult.NO_CHANGES;
        }
        return assignments.approveForReview(assignmentId, revision) == 1 ? ProgramActionResult.SUCCESS : ProgramActionResult.NOT_FOUND;
    }

    @Transactional
    public ProgramActionResult replace(int assignmentId, int revision, int exerciseId, TgUser user) {
        if (findReview(assignmentId, revision, user).isEmpty() || exercises.findById(exerciseId).filter(this::canUseExercise).isEmpty()) {
            return ProgramActionResult.NOT_FOUND;
        }
        return assignments.replaceForReview(assignmentId, revision, exerciseId) == 1 ? ProgramActionResult.SUCCESS : ProgramActionResult.NOT_FOUND;
    }

    private Optional<DayExercise> findReview(int assignmentId, int revision, TgUser user) {
        if (!user.isAdmin() || user.getId() == null) {
            return Optional.empty();
        }
        return assignments.findById(assignmentId)
                .filter(assignment -> assignment.getReviewRevision() == revision)
                .filter(assignment -> {
                    ProgramDay day = assignment.getProgramDay();
                    return day.isReviewRequired() && "planned".equals(day.getStatus())
                            && programAdmins.isAdministrator(day.getProgram().getId(), user.getId());
                });
    }

    private boolean canUseExercise(Exercise exercise) {
        return Boolean.TRUE.equals(exercise.getEnabled()) && !Exercise.isBuiltInAlternativeGroup(exercise.normalizedSelectionGroup());
    }
}
