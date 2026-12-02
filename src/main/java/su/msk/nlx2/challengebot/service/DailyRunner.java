package su.msk.nlx2.challengebot.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import su.msk.nlx2.challengebot.config.BotProperties;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.ProgramDayMessage;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;
import su.msk.nlx2.challengebot.repository.DayExerciseRepository;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayMessageRepository;
import su.msk.nlx2.challengebot.repository.ProgramParticipantRepository;
import su.msk.nlx2.challengebot.repository.ProgramRepository;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeKeyboardFactory;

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
    private final RepsCalculator repsCalculator;
    private final MessageSender messageSender;
    private final BotMessages botMessages;
    private final BotProperties botProperties;
    private final ChallengeKeyboardFactory challengeKeyboardFactory;

    @Scheduled(fixedDelayString = "${challenge.scheduler.publish-check-delay-ms:60000}")
    public void publishDueDays() {
        for (Program program : programRepository.findByStatusIn(PUBLISHABLE_PROGRAM_STATUSES)) {
            try {
                publishDueDay(program);
            } catch (RuntimeException e) {
                log.error("Daily publication failed for program {}", program.getId(), e);
            }
        }
    }

    public void runDaily(Integer programId) {
        programRepository.findById(programId).ifPresent(this::publishDueDay);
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
        if (isRestDay(day)) {
            sendPersonalRestDay(day, user, locale);
            return true;
        }
        List<DayExercise> dayExercises = dayExerciseRepository.findByProgramDay_IdOrderById(day.getId());
        sendPersonalDay(day, dayExercises, user, locale);
        return true;
    }

    public synchronized ProgramActionResult republishLastPublishedDay(Integer programId) {
        if (!programRepository.existsById(programId)) {
            return ProgramActionResult.NOT_FOUND;
        }
        ProgramDay day = programDayRepository.findFirstByProgram_IdAndStatusOrderByDayIndexDesc(programId, DAY_STATUS_PUBLISHED).orElse(null);
        if (day == null) {
            return ProgramActionResult.NO_CHANGES;
        }
        deleteGroupMessages(day);
        if (isRestDay(day)) {
            sendGroupRestDay(day);
            return ProgramActionResult.SUCCESS;
        }
        sendGroupDay(day, getOrCreateDayExercises(day));
        return ProgramActionResult.SUCCESS;
    }

    private synchronized void publishDueDay(Program program) {
        ZoneId zoneId = resolveZoneId(program);
        ZonedDateTime now = ZonedDateTime.now(zoneId);
        LocalDate today = now.toLocalDate();
        LocalTime postTime = parsePostTime(program);
        if (now.toLocalTime().isBefore(postTime)) {
            return;
        }
        ProgramDay day = programDayRepository.findByProgram_IdAndDate(program.getId(), today).orElse(null);
        if (day == null || !DAY_STATUS_PLANNED.equals(day.getStatus())) {
            return;
        }
        boolean rest = isRestDay(day);
        List<DayExercise> exercises = rest ? List.of() : transactions.execute(status -> getOrCreateDayExercises(day));
        if (!rest && exercises.isEmpty()) {
            log.warn("No exercises selected for programId={}, dayId={}", program.getId(), day.getId());
            return;
        }
        // После частичной отправки в Telegram могли остаться сообщения предыдущей попытки.
        deleteGroupMessages(day);
        if (rest) {
            sendGroupRestDay(day);
        } else {
            sendGroupDay(day, exercises);
        }
        transactions.executeWithoutResult(status -> {
            day.setStatus(DAY_STATUS_PUBLISHED);
            programDayRepository.save(day);
            programRepository.activateIfScheduled(program.getId());
        });
        for (TgUser user : programParticipantRepository.findActiveUsers(program.getId())) {
            Locale locale = botMessages.resolveLocale(user, null);
            try {
                if (rest) {
                    sendPersonalRestDay(day, user, locale);
                } else {
                    sendPersonalDay(day, exercises, user, locale);
                }
            } catch (RuntimeException e) {
                log.warn("Personal assignment delivery failed for day {}", day.getId());
            }
        }
    }

    private boolean isRestDay(ProgramDay day) {
        Integer frequency = day.getProgram().getRestDayFrequency();
        return frequency != null && frequency > 0 && day.getDayIndex() % (frequency + 1) == 0;
    }

    private List<DayExercise> getOrCreateDayExercises(ProgramDay day) {
        List<DayExercise> existingExercises = dayExerciseRepository.findByProgramDay_IdOrderById(day.getId());
        if (!existingExercises.isEmpty()) {
            return existingExercises;
        }
        List<Exercise> selectedExercises = exerciseSelector.selectDailyExercises(
                exerciseRepository.findAll(),
                day.getProgram().getTypesPerDay(),
                day.getProgram().getExercisesPerDay(),
                dayExerciseRepository.previousDayTypes(day.getProgram().getId(), day.getDayIndex()),
                dayExerciseRepository.previousExerciseIds(day.getProgram().getId(), day.getDayIndex())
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
        int reps = repsCalculator.calculateProgramReps(
                exercise,
                day.getDayIndex(),
                botProperties.getRepsGrowthPercent(),
                botProperties.getRepsRoundMode()
        );
        dayExercise.setReps(reps);
        return dayExercise;
    }

    private void sendGroupDay(ProgramDay day, List<DayExercise> dayExercises) {
        Locale locale = botMessages.defaultLocale();
        long chatId = day.getProgram().getChat().getTgChatId();
        saveGroupMessage(day, messageSender.sendTextWithResult(chatId, botMessages.text(locale, "challenge.daily.group.header", day.getDayIndex())));
        for (DayExercise dayExercise : dayExercises) {
            Exercise exercise = dayExercise.getExercise();
            SentMessageInfo sentMessage = messageSender.sendVideo(chatId, exercise, groupExerciseCaption(exercise, locale));
            saveGroupMessage(day, sentMessage);
            if (sentMessage.fileId() != null && !sentMessage.fileId().equals(exercise.getFileId())) {
                exercise.setFileId(sentMessage.fileId());
                exerciseRepository.updateFileId(exercise);
            }
        }
        saveGroupMessage(day, messageSender.sendTextWithResult(
                chatId,
                botMessages.text(locale, "challenge.daily.group.join_hint"),
                challengeKeyboardFactory.joinChallengeKeyboard(locale, day.getProgram().getId())
        ));
    }

    private void sendGroupRestDay(ProgramDay day) {
        Locale locale = botMessages.defaultLocale();
        long chatId = day.getProgram().getChat().getTgChatId();
        saveGroupMessage(day, messageSender.sendTextWithResult(chatId, botMessages.text(locale, "challenge.daily.group.header", day.getDayIndex())));
        saveGroupMessage(day, messageSender.sendTextWithResult(
                chatId,
                botMessages.text(locale, "challenge.daily.group.rest_day"),
                challengeKeyboardFactory.joinChallengeKeyboard(locale, day.getProgram().getId())
        ));
    }

    private void sendPersonalDay(ProgramDay day, List<DayExercise> dayExercises, TgUser user, Locale locale) {
        messageSender.sendText(
                user.getTgId(),
                botMessages.text(locale, "challenge.daily.private.header", day.getDayIndex()),
                challengeKeyboardFactory.completeDayKeyboard(locale, day.getId())
        );
        for (DayExercise dayExercise : dayExercises) {
            messageSender.sendVideo(user.getTgId(), dayExercise.getExercise(), personalExerciseCaption(dayExercise, user, locale));
        }
    }

    private void sendPersonalRestDay(ProgramDay day, TgUser user, Locale locale) {
        messageSender.sendText(user.getTgId(), botMessages.text(locale, "challenge.daily.private.header", day.getDayIndex()));
        messageSender.sendText(user.getTgId(), botMessages.text(locale, "challenge.daily.private.rest_day"));
    }

    private void saveGroupMessage(ProgramDay day, SentMessageInfo sentMessage) {
        if (sentMessage.messageId() == null) {
            throw new IllegalStateException("Telegram did not confirm group publication for day " + day.getId());
        }
        ProgramDayMessage dayMessage = new ProgramDayMessage();
        dayMessage.setProgramDay(day);
        dayMessage.setTgChatId(day.getProgram().getChat().getTgChatId());
        dayMessage.setMessageId(sentMessage.messageId());
        dayMessage.setCreatedAt(java.time.LocalDateTime.now());
        programDayMessageRepository.save(dayMessage);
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

    private String groupExerciseCaption(Exercise exercise, Locale locale) {
        String comment = exercise.getComment() == null || exercise.getComment().isBlank()
                ? ""
                : "\n" + escapeHtml(exercise.getComment());
        return botMessages.text(locale, "challenge.daily.group.exercise_caption", escapeHtml(exercise.getName()), comment);
    }

    private String personalExerciseCaption(DayExercise dayExercise, TgUser user, Locale locale) {
        int reps = repsCalculator.calculatePersonalReps(dayExercise, user, botProperties.getRepsGrowthPercent(), botProperties.getRepsRoundMode());
        String repsUnit = botMessages.text(locale, "challenge.daily.reps_unit." + dayExercise.getExercise().getRepsUnit().name());
        String comment = dayExercise.getExercise().getComment() == null || dayExercise.getExercise().getComment().isBlank()
                ? ""
                : "\n" + escapeHtml(dayExercise.getExercise().getComment());
        return botMessages.text(
                locale,
                "challenge.daily.private.exercise_caption",
                escapeHtml(dayExercise.getExercise().getName()),
                reps,
                repsUnit,
                comment
        );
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

    private String escapeHtml(String value) {
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
