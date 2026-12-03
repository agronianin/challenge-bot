package su.msk.nlx2.challengebot.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import su.msk.nlx2.challengebot.model.bot.AdminChallengeView;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.Chat;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;
import su.msk.nlx2.challengebot.repository.ChatRepository;
import su.msk.nlx2.challengebot.repository.CompletionRepository;
import su.msk.nlx2.challengebot.repository.DayExerciseRepository;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ProgramParticipantRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayMessageRepository;
import su.msk.nlx2.challengebot.repository.ProgramRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChallengeAdminService {
    private static final List<ProgramStatus> MANAGEABLE_STATUSES = List.of(ProgramStatus.ACTIVE, ProgramStatus.SCHEDULED, ProgramStatus.PAUSED);
    // При таком коэффициенте даже минимальная положительная нагрузка превышает диапазон целых повторений.
    private static final BigDecimal MAX_LOAD_COEFFICIENT = BigDecimal.valueOf(10_000_000_000_000_000L);

    private final ChatRepository chatRepository;
    private final ProgramRepository programRepository;
    private final ProgramDayRepository programDayRepository;
    private final DayExerciseRepository dayExerciseRepository;
    private final CompletionRepository completionRepository;
    private final ProgramParticipantRepository programParticipantRepository;
    private final ProgramDayMessageRepository programDayMessageRepository;
    private final ExerciseRepository exerciseRepository;
    private final ExerciseSelector exerciseSelector;

    public boolean hasActiveOrScheduledProgram(Long tgChatId) {
        return programRepository.existsByChat_TgChatIdAndStatusIn(tgChatId, List.of(ProgramStatus.ACTIVE, ProgramStatus.SCHEDULED));
    }

    @Transactional(readOnly = true)
    public List<AdminChallengeView> findManageablePrograms() {
        return programRepository.findByStatusInOrderByStartDateDescIdDesc(MANAGEABLE_STATUSES).stream()
                .map(program -> new AdminChallengeView(
                        program.getId(),
                        program.getChat().getTitle() != null ? program.getChat().getTitle() : "chat " + program.getChat().getTgChatId(),
                        program.getStartDate(),
                        program.getPostTime(),
                        program.getTimezone(),
                        program.getDaysTotal(),
                        program.getDifficulty(),
                        program.getStatus()
                ))
                .toList();
    }

    @Transactional
    public Optional<Program> createProgram(ConversationSession session) {
        Program program = new Program();
        program.setRestDayFrequency(session.getRestDayFrequency());
        int trainingDays = program.trainingDayIndex(session.getDaysTotal());
        if (!exerciseSelector.canSelectDailyExercises(exerciseRepository.findAll(), trainingDays)) {
            return Optional.empty();
        }
        Chat chat = chatRepository.findByTgChatId(session.getChatTgId())
                .map(existing -> updateChat(existing, session))
                .orElseGet(() -> createChat(session));

        program.setChat(chat);
        program.setDaysTotal(session.getDaysTotal());
        program.setStartDate(session.getStartDate());
        program.setPostTime(session.getPostTime());
        program.setTimezone(session.getTimezone());
        program.setDifficulty(session.getDifficulty());
        program.setTypesPerDay(session.getTypesPerDay());
        program.setDailyGrowthPercent(session.getDailyGrowthPercent());
        program.setRestRollbackPercent(session.getRestRollbackPercent());
        program.setStatus(session.getStartDate().isAfter(LocalDate.now()) ? ProgramStatus.SCHEDULED : ProgramStatus.ACTIVE);
        Program savedProgram = programRepository.save(program);

        BigDecimal dailyGrowth = savedProgram.getDailyGrowthPercent().movePointLeft(2);
        BigDecimal workoutMultiplier = BigDecimal.ONE.add(dailyGrowth);
        int workoutsBeforeRest = Objects.requireNonNullElse(savedProgram.getRestDayFrequency(), 0);
        BigDecimal restRollback = dailyGrowth.multiply(BigDecimal.valueOf(workoutsBeforeRest))
                .multiply(savedProgram.getRestRollbackPercent().movePointLeft(2));
        BigDecimal loadCoefficient = BigDecimal.ONE;
        boolean previousDayWasRest = false;
        List<ProgramDay> days = new ArrayList<>();
        for (int i = 0; i < session.getDaysTotal(); i++) {
            ProgramDay day = new ProgramDay();
            day.setProgram(savedProgram);
            day.setDayIndex(i + 1);
            day.setDate(session.getStartDate().plusDays(i));
            day.setStatus("planned");
            boolean restDay = day.isRestDay();
            if (restDay) {
                loadCoefficient = loadCoefficient.subtract(restRollback).max(BigDecimal.ONE);
            } else if (i > 0 && !previousDayWasRest) {
                loadCoefficient = loadCoefficient.multiply(workoutMultiplier).min(MAX_LOAD_COEFFICIENT);
            }
            loadCoefficient = loadCoefficient.setScale(12, RoundingMode.HALF_UP).stripTrailingZeros();
            day.setLoadCoefficient(loadCoefficient);
            previousDayWasRest = restDay;
            days.add(day);
        }
        programDayRepository.saveAll(days);

        return Optional.of(savedProgram);
    }

    @Transactional
    public ProgramActionResult pauseProgram(Integer programId) {
        Program program = programRepository.findById(programId).orElse(null);
        if (program == null) {
            return ProgramActionResult.NOT_FOUND;
        }
        if (program.getStatus() == ProgramStatus.PAUSED) {
            return ProgramActionResult.NO_CHANGES;
        }
        program.setStatus(ProgramStatus.PAUSED);
        programRepository.save(program);
        return ProgramActionResult.SUCCESS;
    }

    @Transactional
    public ProgramActionResult deleteProgram(Integer programId) {
        Program program = programRepository.findById(programId).orElse(null);
        if (program == null) {
            return ProgramActionResult.NOT_FOUND;
        }
        completionRepository.deleteByProgramDay_Program_Id(programId);
        programDayMessageRepository.deleteByProgramDay_Program_Id(programId);
        dayExerciseRepository.deleteByProgramDay_Program_Id(programId);
        programDayRepository.deleteByProgram_Id(programId);
        programParticipantRepository.deleteByProgram_Id(programId);
        programRepository.delete(program);
        return ProgramActionResult.SUCCESS;
    }

    private Chat createChat(ConversationSession session) {
        Chat chat = new Chat();
        chat.setTgChatId(session.getChatTgId());
        chat.setTitle(session.getChatTitle());
        return chatRepository.save(chat);
    }

    private Chat updateChat(Chat existing, ConversationSession session) {
        existing.setTitle(session.getChatTitle());
        return chatRepository.save(existing);
    }
}
