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
import su.msk.nlx2.challengebot.model.DaySaying;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.ReviewSource;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.WorkoutPreview;
import su.msk.nlx2.challengebot.model.WorkoutReview;
import su.msk.nlx2.challengebot.model.message.ReviewEdit;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;
import su.msk.nlx2.challengebot.repository.DayExerciseRepository;
import su.msk.nlx2.challengebot.repository.DaySayingRepository;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ProgramAdminRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayRepository;
import su.msk.nlx2.challengebot.repository.WorkoutPreviewRepository;

@Service
@RequiredArgsConstructor
public class ChallengeReviewService {
    private final ProgramAdminRepository programAdmins;
    private final DayExerciseRepository assignments;
    private final ExerciseRepository exercises;
    private final ProgramDayRepository days;
    private final DaySayingRepository sayings;
    private final WorkoutPreviewRepository previews;
    private final ExerciseFeedbackService feedback;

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
    public ProgramActionResult reviewDay(int dayId, int revision, int messageId, TgUser user, boolean approve) {
        WorkoutReview review = currentDay(dayId, revision, messageId, user).orElse(null);
        if (review == null) {
            return ProgramActionResult.NOT_FOUND;
        }
        DaySaying saying = review.saying();
        if (!approve) {
            if (saying.approved()) {
                return ProgramActionResult.NO_CHANGES;
            }
            return sayings.replace(review.day(), saying.revision()) == 1 ? ProgramActionResult.SUCCESS : ProgramActionResult.NOT_FOUND;
        }
        if (!review.canApprove()) {
            return ProgramActionResult.NOT_FOUND;
        }
        if (review.approved()) {
            return ProgramActionResult.NO_CHANGES;
        }
        // SQLite начинает IMMEDIATE-транзакцию до проверки версии. Решение относится ко всему показанному набору.
        if (!saying.approved() && sayings.approve(dayId, saying.revision()) != 1) {
            return ProgramActionResult.NOT_FOUND;
        }
        assignments.approveDay(dayId);
        return ProgramActionResult.SUCCESS;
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
    public Optional<DayExercise> findCard(int dayId, int revision, int messageId, int assignmentId, TgUser user) {
        return currentDay(dayId, revision, messageId, user)
                .flatMap(review -> review.assignments().stream().filter(entry -> entry.getId() == assignmentId).findFirst());
    }

    @Transactional(readOnly = true)
    public boolean canRefresh(int dayId, int messageId, TgUser user) {
        return user.isAdmin() && user.getId() != null
                && previews.find(dayId, user.getId()).filter(preview -> preview.messageId() == messageId).isPresent()
                && days.findById(dayId).filter(day -> reviewable(day, user.getId())).isPresent();
    }

    private Optional<WorkoutReview> currentDay(int dayId, int revision, int messageId, TgUser user) {
        if (!user.isAdmin() || user.getId() == null) {
            return Optional.empty();
        }
        WorkoutPreview preview = previews.find(dayId, user.getId()).orElse(null);
        if (preview == null || preview.messageId() != messageId || preview.revision() != revision) {
            return Optional.empty();
        }
        ProgramDay day = days.findById(dayId).orElse(null);
        if (day == null || day.isRestDay() || !reviewable(day, user.getId())) {
            return Optional.empty();
        }
        List<DayExercise> exercises = assignments.findByProgramDay_IdOrderById(dayId);
        // Пока открыта сводка, администратор мог изменить максимум или оценить движение за предыдущий день.
        return sayings.find(dayId).map(saying -> new WorkoutReview(day, exercises, saying))
                .filter(review -> review.sourceVersion(user, feedback.preview(exercises, user)).equals(preview.sourceVersion()));
    }

    private Optional<DayExercise> findReview(int assignmentId, int revision, int administratorId) {
        return assignments.findById(assignmentId)
                .filter(assignment -> assignment.getReviewRevision() == revision)
                .filter(assignment -> reviewable(assignment.getProgramDay(), administratorId));
    }

    private boolean reviewable(ProgramDay day, int administratorId) {
        return day.isReviewRequired() && "planned".equals(day.getStatus())
                && day.getProgram().getStatus() != ProgramStatus.PAUSED && programAdmins.isAdministrator(day.getProgram().getId(), administratorId);
    }

    private boolean canUseExercise(Exercise exercise) {
        return Boolean.TRUE.equals(exercise.getEnabled()) && !Exercise.isBuiltInAlternativeGroup(exercise.normalizedSelectionGroup());
    }
}
