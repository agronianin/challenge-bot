package su.msk.nlx2.challengebot.service;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.DayExercisePreview;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.ReviewSource;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.message.ReviewEdit;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;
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
        Map<Integer, ReviewSource> previous = assignments.findReviewSources();
        if (assignments.replaceForReview(assignmentId, revision, exerciseId) != 1) {
            return ProgramActionResult.NOT_FOUND;
        }
        // Заменой могло оказаться движение, доступное как облегчённый вариант в другом месте этого дня.
        renewChangedReviews(previous);
        return ProgramActionResult.SUCCESS;
    }

    Set<Integer> renewChangedReviews(Map<Integer, ReviewSource> previous) {
        Set<Integer> days = new LinkedHashSet<>();
        if (previous.isEmpty()) {
            return days;
        }
        for (ReviewSource current : assignments.findReviewSources().values()) {
            ReviewSource before = previous.get(current.dayExerciseId());
            if (before == null || before.revision() != current.revision() || before.content().equals(current.content())) {
                continue;
            }
            if (assignments.renewReview(current.dayExerciseId(), current.revision()) == 1) {
                days.add(current.programDayId());
            }
        }
        return days;
    }

    private Optional<DayExercise> findReview(int assignmentId, int revision, TgUser user) {
        if (!user.isAdmin() || user.getId() == null) {
            return Optional.empty();
        }
        return findReview(assignmentId, revision, user.getId());
    }

    @Transactional(readOnly = true)
    public Optional<DayExercise> currentEdit(ReviewEdit edit) {
        return findReview(edit.assignmentId(), edit.revision(), edit.administratorId());
    }

    @Transactional(readOnly = true)
    public Optional<DayExercise> findCard(int assignmentId, int revision, int messageId, TgUser user) {
        return findReview(assignmentId, revision, user).filter(assignment -> {
            DayExercisePreview sent = assignments.findPreviews(assignment.getProgramDay().getId(), user.getId()).get(assignmentId);
            return sent == null || sent.messageId() == messageId;
        });
    }

    private Optional<DayExercise> findReview(int assignmentId, int revision, int administratorId) {
        return assignments.findById(assignmentId)
                .filter(assignment -> assignment.getReviewRevision() == revision)
                .filter(assignment -> {
                    ProgramDay day = assignment.getProgramDay();
                    return day.isReviewRequired() && "planned".equals(day.getStatus())
                            && day.getProgram().getStatus() != ProgramStatus.PAUSED
                            && programAdmins.isAdministrator(day.getProgram().getId(), administratorId);
                });
    }

    private boolean canUseExercise(Exercise exercise) {
        return Boolean.TRUE.equals(exercise.getEnabled()) && !Exercise.isBuiltInAlternativeGroup(exercise.normalizedSelectionGroup());
    }
}
