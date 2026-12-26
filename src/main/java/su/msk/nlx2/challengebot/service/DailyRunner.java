package su.msk.nlx2.challengebot.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import su.msk.nlx2.challengebot.config.BotProperties;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.DaySaying;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.ProgramDayMessage;
import su.msk.nlx2.challengebot.model.ReviewSource;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.WorkoutReview;
import su.msk.nlx2.challengebot.model.bot.ReviewMessage;
import su.msk.nlx2.challengebot.model.message.ReviewEdit;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;
import su.msk.nlx2.challengebot.repository.DayExerciseRepository;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayMessageRepository;
import su.msk.nlx2.challengebot.repository.ProgramParticipantRepository;
import su.msk.nlx2.challengebot.repository.ProgramRepository;
import su.msk.nlx2.challengebot.service.bot.DailyAssignmentSender;
import su.msk.nlx2.challengebot.service.bot.ExerciseReviewSender;
import su.msk.nlx2.challengebot.service.bot.MessageSender;

@Service
@Slf4j
@RequiredArgsConstructor
public class DailyRunner {
    private static final List<ProgramStatus> PUBLISHABLE_PROGRAM_STATUSES = List.of(ProgramStatus.ACTIVE, ProgramStatus.SCHEDULED);
    private static final String DAY_STATUS_PLANNED = "planned";
    private static final String DAY_STATUS_PUBLISHED = "published";

    private final TransactionTemplate transactions;
    private final ProgramRepository programRepository;
    private final ProgramDayRepository programDayRepository;
    private final DayExerciseRepository dayExerciseRepository;
    private final ExerciseRepository exerciseRepository;
    private final ProgramParticipantRepository programParticipantRepository;
    private final ProgramDayMessageRepository programDayMessageRepository;
    private final ExerciseSelector exerciseSelector;
    private final ExerciseReviewSender reviews;
    private final MessageSender messageSender;
    private final BotMessages botMessages;
    private final BotProperties botProperties;
    private final DailyAssignmentSender assignments;
    private final DaySayingService sayings;
    private final ChallengeReviewService challengeReviews;
    private final ChallengeAdminService challengeAdmins;

    @Scheduled(fixedDelayString = "${challenge.scheduler.publish-check-delay-ms:60000}")
    public void publishDueDays() {
        for (Program program : programRepository.findByStatusIn(PUBLISHABLE_PROGRAM_STATUSES)) {
            try {
                runDaily(program.getId());
            } catch (RuntimeException e) {
                log.error("Daily publication failed for program {}", program.getId(), e);
            }
        }
    }

    public void runDaily(Integer programId) {
        runDaily(programId, Instant.now());
    }

    synchronized void runDaily(Integer programId, Instant instant) {
        Program program = programRepository.findById(programId).orElse(null);
        if (program == null || !PUBLISHABLE_PROGRAM_STATUSES.contains(program.getStatus())) {
            return;
        }
        ZoneId zone = resolveZoneId(program);
        ZonedDateTime now = instant.atZone(zone);
        LocalTime postTime = parsePostTime(program);
        LocalDate today = now.toLocalDate();
        // Разница в 24 часа может пересечь две календарные даты при переходе на летнее время.
        for (ProgramDay day : programDayRepository.findPlannedReviewsThrough(programId, today.plusDays(2))) {
            ZonedDateTime publishAt = day.getDate().atTime(postTime).atZone(zone);
            processReviewDay(day, publishAt, now);
        }
        if (!now.isBefore(today.atTime(postTime).atZone(zone))) {
            programDayRepository.findByProgram_IdAndDateAndStatus(programId, today, DAY_STATUS_PLANNED)
                    .filter(day -> !day.isReviewRequired())
                    .ifPresent(day -> {
                        sayings.prepare(day);
                        publish(day, day.isRestDay() ? List.of() : prepareExercises(day));
                    });
        }
    }

    public synchronized ProgramActionResult reviewWorkout(int dayId, int revision, int messageId, TgUser user, boolean approve) {
        return challengeReviews.reviewDay(dayId, revision, messageId, user, approve);
    }

    public synchronized ProgramActionResult replaceReview(int assignmentId, int revision, int exerciseId, TgUser user) {
        return challengeReviews.replace(assignmentId, revision, exerciseId, user);
    }

    public synchronized void refreshExercisePreviews(int dayId) {
        programDayRepository.findById(dayId)
                .filter(day -> day.isReviewRequired() && DAY_STATUS_PLANNED.equals(day.getStatus()))
                .filter(day -> PUBLISHABLE_PROGRAM_STATUSES.contains(day.getProgram().getStatus()))
                .filter(day -> !day.isRestDay())
                .ifPresent(day -> {
                    List<DayExercise> exercises = dayExerciseRepository.findByProgramDay_IdOrderById(dayId);
                    if (!exercises.isEmpty()) {
                        reviews.sendPreviews(new WorkoutReview(day, exercises, sayings.prepare(day)));
                    }
                });
    }

    // Проверка версии и изменение каталога не должны пересечься с публикацией уже подтверждённого дня.
    public Integer editExercise(int exerciseId, ReviewEdit review, Supplier<Integer> change) {
        return updateCatalog(() -> {
            if (review != null && challengeReviews.currentEdit(review).filter(entry -> entry.getExercise().getId() == exerciseId).isEmpty()) {
                return 0;
            }
            return change.get();
        });
    }

    synchronized <T> T updateCatalog(Supplier<T> write) {
        List<Integer> affectedDays = new ArrayList<>();
        T updated = transactions.execute(status -> {
            Map<Integer, ReviewSource> before = dayExerciseRepository.findReviewSources();
            T result = write.get();
            affectedDays.addAll(challengeReviews.renewChangedReviews(before));
            return result;
        });
        // Новые карточки отправляем только после успешной фиксации всей правки или всего CSV.
        affectedDays.forEach(this::refreshExercisePreviews);
        return updated;
    }

    public synchronized ProgramActionResult reviewSaying(int dayId, int revision, boolean approve, TgUser user) {
        return sayings.review(dayId, revision, approve, user);
    }

    public boolean isLegacySayingPreview(int dayId, int messageId, TgUser user) {
        return sayings.isLegacyPreview(dayId, messageId, user);
    }

    public synchronized void refreshSayingPreviews(int dayId) {
        programDayRepository.findById(dayId)
                .filter(day -> day.isRestDay() && day.isReviewRequired() && DAY_STATUS_PLANNED.equals(day.getStatus()))
                .ifPresent(day -> sayings.sendPreviews(day, sayings.prepare(day)));
    }

    public synchronized ProgramActionResult adoptProgram(int programId, TgUser user) {
        return challengeAdmins.adoptProgram(programId, user);
    }

    public synchronized ProgramActionResult pauseProgram(int programId, TgUser user) {
        ProgramActionResult result = challengeAdmins.pauseProgram(programId, user);
        if (result == ProgramActionResult.SUCCESS) {
            reviews.closePreviews(dayExerciseRepository.findReviewMessages(programId, null));
        }
        return result;
    }

    public synchronized ProgramActionResult deleteProgram(int programId, TgUser user) {
        // Удаление программы каскадно удалит номера карточек. Снимаем кнопки только при успешном удалении.
        List<ReviewMessage> previews = dayExerciseRepository.findReviewMessages(programId, null);
        ProgramActionResult result = challengeAdmins.deleteProgram(programId, user);
        if (result == ProgramActionResult.SUCCESS) {
            reviews.closePreviews(previews);
        }
        return result;
    }

    public boolean sendCurrentPublishedDayToUser(Integer programId, TgUser user, Locale locale) {
        Program program = programRepository.findById(programId).orElse(null);
        if (program == null) {
            return false;
        }
        LocalDate today = LocalDate.now(resolveZoneId(program));
        ProgramDay day = programDayRepository.findByProgram_IdAndDateAndStatus(programId, today, DAY_STATUS_PUBLISHED).orElse(null);
        if (day == null) {
            return false;
        }
        List<DayExercise> dayExercises = dayExerciseRepository.findByProgramDay_IdOrderById(day.getId());
        assignments.sendPersonalDay(day, dayExercises, user, locale);
        return true;
    }

    public synchronized ProgramActionResult republishLastPublishedDay(Integer programId, TgUser user) {
        if (!challengeAdmins.canManageProgram(programId, user)) {
            return ProgramActionResult.NOT_FOUND;
        }
        ProgramDay day = programDayRepository.findFirstByProgram_IdAndStatusOrderByDayIndexDesc(programId, DAY_STATUS_PUBLISHED).orElse(null);
        if (day == null) {
            return ProgramActionResult.NO_CHANGES;
        }
        List<DayExercise> dayExercises = dayExerciseRepository.findByProgramDay_IdOrderById(day.getId());
        if (!day.isRestDay() && dayExercises.isEmpty()) {
            return ProgramActionResult.NO_CHANGES;
        }
        deleteGroupMessages(day);
        assignments.sendGroupDay(day, dayExercises);
        return ProgramActionResult.SUCCESS;
    }

    private void processReviewDay(ProgramDay day, ZonedDateTime publishAt, ZonedDateTime now) {
        if (now.isBefore(publishAt.minusHours(24))) {
            return;
        }
        DaySaying choice = sayings.prepare(day);
        boolean due = !now.isBefore(publishAt);
        if (day.isRestDay()) {
            sayings.sendPreviews(day, choice);
            if (due && choice.approved()) {
                publish(day, List.of());
            }
            return;
        }
        List<DayExercise> exercises = prepareExercises(day);
        if (exercises.isEmpty()) {
            log.warn("Catalog cannot supply the required daily exercises for programId={}, dayId={}", day.getProgram().getId(), day.getId());
            return;
        }
        WorkoutReview review = new WorkoutReview(day, exercises, choice);
        reviews.sendPreviews(review);
        if (due && review.approved() && review.canApprove()) {
            publish(day, exercises);
        }
    }

    private List<DayExercise> prepareExercises(ProgramDay day) {
        return transactions.execute(status -> getOrCreateDayExercises(day));
    }

    private void publish(ProgramDay day, List<DayExercise> exercises) {
        Program program = day.getProgram();
        boolean rest = day.isRestDay();
        if (!rest && exercises.isEmpty()) {
            log.warn("Catalog cannot supply the required daily exercises for programId={}, dayId={}", program.getId(), day.getId());
            return;
        }
        // После частичной отправки в Telegram могли остаться сообщения предыдущей попытки.
        deleteGroupMessages(day);
        assignments.sendGroupDay(day, exercises);
        transactions.executeWithoutResult(status -> {
            day.setStatus(DAY_STATUS_PUBLISHED);
            programDayRepository.save(day);
            programRepository.activateIfScheduled(program.getId());
        });
        if (day.isReviewRequired()) {
            reviews.closePreviews(dayExerciseRepository.findReviewMessages(program.getId(), day.getId()));
        }
        for (TgUser user : programParticipantRepository.findActiveUsers(program.getId())) {
            Locale locale = botMessages.resolveLocale(user, null);
            try {
                assignments.sendPersonalDay(day, exercises, user, locale);
            } catch (RuntimeException e) {
                log.warn("Personal assignment delivery failed for day {}", day.getId());
            }
        }
    }

    private List<DayExercise> getOrCreateDayExercises(ProgramDay day) {
        List<DayExercise> existingExercises = dayExerciseRepository.findByProgramDay_IdOrderById(day.getId());
        if (!existingExercises.isEmpty()) {
            return existingExercises;
        }
        List<Exercise> selectedExercises = exerciseSelector.selectDailyExercises(
                exerciseRepository.findAll(),
                day,
                dayExerciseRepository.findPriorExercises(day.getProgram().getId(), day.getDayIndex())
        );
        List<DayExercise> dayExercises = selectedExercises.stream()
                .map(exercise -> createDayExercise(day, exercise))
                .toList();
        return dayExerciseRepository.saveAll(dayExercises);
    }

    private DayExercise createDayExercise(ProgramDay day, Exercise exercise) {
        DayExercise dayExercise = new DayExercise();
        dayExercise.setProgramDay(day);
        dayExercise.setExercise(exercise);
        return dayExercise;
    }

    private void deleteGroupMessages(ProgramDay day) {
        List<ProgramDayMessage> messages = programDayMessageRepository.findByProgramDay_IdOrderById(day.getId());
        for (ProgramDayMessage message : messages) {
            boolean deleted = messageSender.deleteMessage(message.getTgChatId(), message.getMessageId());
            if (!deleted) {
                log.warn("Could not delete Telegram message chatId={}, messageId={}", message.getTgChatId(), message.getMessageId());
            }
        }
        programDayMessageRepository.deleteByProgramDay_Id(day.getId());
    }

    private ZoneId resolveZoneId(Program program) {
        try {
            return ZoneId.of(program.getTimezone());
        } catch (Exception e) {
            log.warn("Invalid timezone for programId={}: {}", program.getId(), program.getTimezone());
            return ZoneId.of(botProperties.getTimezone());
        }
    }

    private LocalTime parsePostTime(Program program) {
        try {
            return LocalTime.parse(program.getPostTime());
        } catch (Exception e) {
            log.warn("Invalid postTime for programId={}: {}", program.getId(), program.getPostTime());
            return LocalTime.parse(botProperties.getPostTime());
        }
    }
}
