package su.msk.nlx2.challengebot.service;

import com.google.gson.JsonArray;
import com.pengrad.telegrambot.model.Message;
import com.pengrad.telegrambot.model.Video;
import com.pengrad.telegrambot.model.request.ForceReply;
import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.model.request.Keyboard;
import com.pengrad.telegrambot.utility.BotUtils;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;
import su.msk.nlx2.challengebot.config.BotProperties;
import su.msk.nlx2.challengebot.config.LocalizationConfig;
import su.msk.nlx2.challengebot.config.LocalizationProperties;
import su.msk.nlx2.challengebot.config.SqliteConfiguration;
import su.msk.nlx2.challengebot.model.Chat;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.DaySaying;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.model.PastExercise;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.ProgramParticipant;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.UserReminder;
import su.msk.nlx2.challengebot.model.bot.AlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentAlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.model.csv.ExerciseCsvImportResult;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.message.ExerciseEditState;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.model.type.ExerciseEditField;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;
import su.msk.nlx2.challengebot.model.type.RepsUnit;
import su.msk.nlx2.challengebot.model.type.UserRole;
import su.msk.nlx2.challengebot.repository.ChatRepository;
import su.msk.nlx2.challengebot.repository.CompletionRepository;
import su.msk.nlx2.challengebot.repository.DayExerciseRepository;
import su.msk.nlx2.challengebot.repository.DaySayingRepository;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ExerciseTypeRepository;
import su.msk.nlx2.challengebot.repository.ProgramAdminRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayMessageRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayRepository;
import su.msk.nlx2.challengebot.repository.ProgramParticipantRepository;
import su.msk.nlx2.challengebot.repository.ProgramRepository;
import su.msk.nlx2.challengebot.repository.UserRepository;
import su.msk.nlx2.challengebot.service.bot.DailyAssignmentSender;
import su.msk.nlx2.challengebot.service.bot.ExerciseReviewSender;
import su.msk.nlx2.challengebot.service.bot.FirstAdminInvite;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.PersonalExerciseSender;
import su.msk.nlx2.challengebot.service.bot.PersonalDayCards;
import su.msk.nlx2.challengebot.service.bot.catalog.CatalogScreen;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogBrowser;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogEditor;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.conversation.MenuDialog;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeReviewKeyboard;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseEditorKeyboard;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseFeedbackKeyboard;
import su.msk.nlx2.challengebot.service.bot.keyboard.UserKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerProvider;
import su.msk.nlx2.challengebot.service.bot.message.admin.AdminAwaitConfirmationMessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.admin.AdminAwaitDailyGrowthMessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.admin.AdminAwaitDifficultyMessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.admin.AdminAwaitRestDayFrequencyMessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.admin.AdminAwaitRestRollbackMessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.admin.AdminAwaitTimezoneMessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.admin.AdminAwaitTypesPerDayMessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.admin.ChallengeSummaryBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Проверяет схему SQLite, связи MyBatis и публикацию задания на временной базе с подменой Telegram.
@SpringBootTest(classes = SqliteChallengeIntegrationTest.TestConfiguration.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Timeout(30)
class SqliteChallengeIntegrationTest {
    private static final long GROUP_CHAT = -10001L;
    private static final long FIRST_USER = 10001L;
    private static final String EXERCISE_NAME = "Тестовое упражнение";
    private static final String TYPE_NAME = "Тестовый тип";
    private static final long INACTIVE_USER = 20000L;

    @TempDir
    static Path databaseDirectory;

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private DailyRunner dailyRunner;
    @Autowired
    private ChallengeAdminService challengeAdmin;
    @Autowired
    private MessageHandlerProvider messageHandlers;
    @Autowired
    private ChallengeSummaryBuilder challengeSummary;
    @Autowired
    private ChatRepository chats;
    @Autowired
    private UserRepository users;
    @Autowired
    private ProgramRepository programs;
    @Autowired
    private ProgramAdminRepository programAdmins;
    @Autowired
    private ProgramDayRepository days;
    @Autowired
    private ProgramParticipantRepository participants;
    @Autowired
    private ExerciseRepository exercises;
    @Autowired
    private ExerciseTypeRepository exerciseTypes;
    @Autowired
    private DayExerciseRepository dayExercises;
    @Autowired
    private DaySayingRepository sayings;
    @Autowired
    private ProgramDayMessageRepository dayMessages;
    @Autowired
    private CompletionRepository completions;
    @Autowired
    private UserReminderService reminders;
    @Autowired
    private CsvImporter csvImporter;
    @Autowired
    private ConversationService conversations;
    @Autowired
    private ExerciseCatalogEditor editor;
    @Autowired
    private CatalogScreen catalogScreen;
    @MockitoBean
    private ExerciseCatalogBrowser catalogBrowser;
    @MockitoBean
    private MessageSender telegram;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + databaseDirectory.resolve("challenge-test.sqlite"));
        registry.add("challenge.bot.token", () -> "");
    }

    @AfterEach
    void closeCatalogScreen() {
        editor.close(FIRST_USER);
        catalogScreen.close(FIRST_USER, null);
    }

    @BeforeEach
    void clearFixtures() {
        for (String table : new String[] {
                "completion", "program_day_message", "exercise_preference", "day_exercise", "program_participant", "program_day", "program", "chat",
                "user_reminder", "tg_user", "exercise_type_link", "exercise"
        }) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    // Подходящая ссылка повышает только отправителя, гасится и не позволяет назначить второго администратора.
    @Test
    void claimsFirstAdminInviteOnlyOnce() throws Exception {
        TgUser first = addUser(FIRST_USER);
        TgUser staleProfile = users.findByTgId(FIRST_USER).orElseThrow();
        TgUser second = addUser(FIRST_USER + 1);
        String token = inviteToken();
        Path file = databaseDirectory.resolve("first-admin-once");
        writeFirstAdminInvite(file, token, Instant.now().plusSeconds(120));
        FirstAdminInvite invite = new FirstAdminInvite(file.toString(), users);
        com.pengrad.telegrambot.model.Chat.Type privateChat = com.pengrad.telegrambot.model.Chat.Type.Private;

        assertThat(invite.claim(inviteMessage(first.getTgId(), first.getTgId(), privateChat, token), first)).isTrue();
        assertThat(first.isAdmin()).isTrue();
        assertThat(file).doesNotExist();

        staleProfile.setName("Updated profile");
        users.updateName(staleProfile);
        assertThat(users.findByTgId(first.getTgId()).orElseThrow().isAdmin()).isTrue();

        writeFirstAdminInvite(file, token, Instant.now().plusSeconds(120));
        assertThat(invite.claim(inviteMessage(second.getTgId(), second.getTgId(), privateChat, token), second)).isFalse();
        assertThat(users.findByTgId(second.getTgId()).orElseThrow().isAdmin()).isFalse();
    }

    // Просрочка, отключённая настройка, неверный токен и чужой или групповой чат не меняют роль.
    @Test
    void rejectsInvalidFirstAdminInviteRequests() throws Exception {
        TgUser user = addUser(FIRST_USER);
        String token = inviteToken();
        Path file = databaseDirectory.resolve("first-admin-validation");
        FirstAdminInvite invite = new FirstAdminInvite(file.toString(), users);
        com.pengrad.telegrambot.model.Chat.Type privateChat = com.pengrad.telegrambot.model.Chat.Type.Private;
        Message privateMessage = inviteMessage(user.getTgId(), user.getTgId(), privateChat, token);

        writeFirstAdminInvite(file, token, Instant.now().minusSeconds(1));
        assertThat(invite.claim(privateMessage, user)).isFalse();

        writeFirstAdminInvite(file, token, Instant.now().plusSeconds(120));
        assertThat(new FirstAdminInvite("", users).claim(privateMessage, user)).isFalse();
        assertThat(invite.claim(inviteMessage(user.getTgId(), user.getTgId() + 1, privateChat, token), user)).isFalse();
        assertThat(invite.claim(inviteMessage(user.getTgId(), user.getTgId(), privateChat, inviteToken()), user)).isFalse();
        Message groupMessage = inviteMessage(user.getTgId(), GROUP_CHAT, com.pengrad.telegrambot.model.Chat.Type.supergroup, token);
        assertThat(invite.claim(groupMessage, user)).isFalse();
        assertThat(users.findByTgId(user.getTgId()).orElseThrow().isAdmin()).isFalse();
        assertThat(file).exists();
    }

    // Во время рассылки 50 участникам другая запись проходит, а ручной и плановый запуски дают одну публикацию.
    // Упражнение в группе подписано только названием, а в личке видны нагрузка и обычное описание.
    @Test
    void publishesOnceAndKeepsDatabaseWritableDuringDelivery() throws Exception {
        ProgramDay day = plannedDay();
        String description = "Сделайте паузу в верхней точке #техника";
        jdbc.update("UPDATE exercise SET comment = ? WHERE name = ?", description, EXERCISE_NAME);
        for (long telegramId = FIRST_USER; telegramId < FIRST_USER + 50; telegramId++) {
            addParticipant(day, addUser(telegramId), true);
        }
        addParticipant(day, addUser(INACTIVE_USER), false);
        CountDownLatch groupStarted = new CountDownLatch(1);
        CountDownLatch releaseGroup = new CountDownLatch(1);
        CountDownLatch scheduleStarted = new CountDownLatch(1);
        CountDownLatch personalStarted = new CountDownLatch(1);
        CountDownLatch releasePersonal = new CountDownLatch(1);
        stubSuccessfulGroupMessages();
        when(telegram.sendTextWithResult(eq(GROUP_CHAT), anyString(), any(Keyboard.class))).thenAnswer(invocation -> {
            groupStarted.countDown();
            assertThat(releaseGroup.await(15, TimeUnit.SECONDS)).isTrue();
            return new SentMessageInfo(11, null);
        });
        when(telegram.sendAlbum(eq(FIRST_USER), anyList())).thenAnswer(invocation -> {
            personalStarted.countDown();
            assertThat(releasePersonal.await(15, TimeUnit.SECONDS)).isTrue();
            throw new IllegalStateException("Имитация ошибки Telegram при личной отправке");
        });
        try (ExecutorService executor = Executors.newFixedThreadPool(3)) {
            Future<?> manual = executor.submit(() -> dailyRunner.runDaily(day.getProgram().getId()));
            try {
                assertThat(groupStarted.await(5, TimeUnit.SECONDS)).isTrue();
                Future<?> scheduled = executor.submit(() -> {
                    scheduleStarted.countDown();
                    dailyRunner.publishDueDays();
                });
                assertThat(scheduleStarted.await(5, TimeUnit.SECONDS)).isTrue();
                releaseGroup.countDown();
                assertThat(personalStarted.await(5, TimeUnit.SECONDS)).isTrue();
                // Личная отправка ждёт разрешения, поэтому запись должна завершиться при заблокированном вызове Telegram.
                LocalTime reminderTime = LocalTime.of(19, 30);
                Future<Boolean> write = executor.submit(() -> reminders.addReminder(FIRST_USER, reminderTime));
                assertThat(write.get(5, TimeUnit.SECONDS)).isTrue();
                assertThat(reminders.findByTgUserId(FIRST_USER)).extracting(UserReminder::getRemindTime).containsExactly(reminderTime);
                releasePersonal.countDown();
                manual.get(5, TimeUnit.SECONDS);
                scheduled.get(5, TimeUnit.SECONDS);
            } finally {
                releaseGroup.countDown();
                releasePersonal.countDown();
            }
        }
        assertPublished(day, 12, 11);
        assertThat(dayExercises.findByProgramDay_IdOrderById(day.getId())).singleElement().satisfies(link -> {
            assertThat(link.getProgramDay().getLoadCoefficient()).isEqualByComparingTo("1");
            assertThat(link.getExercise().getTypes()).extracting(ExerciseType::getName).containsExactly(TYPE_NAME);
            assertThat(link.getExercise().getFileId()).isEqualTo("telegram-file");
        });
        DaySaying saying = sayings.find(day.getId()).orElseThrow();
        verify(telegram).sendTextWithResult(eq(GROUP_CHAT), contains(saying.textRu()), any(Keyboard.class));
        verify(telegram).sendAlbum(eq(GROUP_CHAT), argThat(videos -> videos.getFirst().caption().equals("<b>" + EXERCISE_NAME + "</b>")));
        verify(telegram, times(51)).sendAlbum(anyLong(), anyList());
        for (long telegramId = FIRST_USER; telegramId < FIRST_USER + 50; telegramId++) {
            String caption = "<b>" + EXERCISE_NAME + "</b>\nCount: 9 reps\n" + description;
            verify(telegram).sendTextWithResult(
                    eq(telegramId),
                    eq(saying.textEn() + "\n\nDay 1. Your personal task:\n\n" + caption),
                    argThat(markup -> markup instanceof InlineKeyboardMarkup inline
                            && ("complete_day:" + day.getId()).equals(inline.inlineKeyboard()[0][0].callbackData())
                            && inline.inlineKeyboard()[1][0].callbackData().endsWith(":rate"))
            );
        }
        verify(telegram, never()).sendAlbum(eq(INACTIVE_USER), anyList());
    }

    // Если Telegram отклонил сообщение группы, повтор очищает частичную публикацию и использует сохранённое задание.
    @Test
    void retriesAnIncompleteGroupPublication() {
        ProgramDay day = plannedDay();
        addParticipant(day, addUser(FIRST_USER), true);
        stubSuccessfulGroupMessages();
        when(telegram.sendTextWithResult(eq(GROUP_CHAT), anyString(), any(Keyboard.class)))
                .thenReturn(new SentMessageInfo(null, null), new SentMessageInfo(13, null));
        when(telegram.deleteMessage(GROUP_CHAT, 12)).thenReturn(true);
        dailyRunner.publishDueDays();
        assertThat(days.findById(day.getId()).orElseThrow().getStatus()).isEqualTo("planned");
        assertThat(dayMessages.findByProgramDay_IdOrderById(day.getId())).extracting(message -> message.getMessageId()).containsExactly(12);
        Integer firstExerciseLink = dayExercises.findByProgramDay_IdOrderById(day.getId()).getFirst().getId();
        verify(telegram, never()).sendAlbum(eq(FIRST_USER), anyList());
        DaySaying original = sayings.find(day.getId()).orElseThrow();
        dailyRunner.publishDueDays();
        verify(telegram).deleteMessage(GROUP_CHAT, 12);
        assertPublished(day, 12, 13);
        assertThat(sayings.find(day.getId())).contains(original);
        assertThat(dayExercises.findByProgramDay_IdOrderById(day.getId())).extracting(link -> link.getId()).containsExactly(firstExerciseLink);
    }

    // Сводка и подписи видео у каждого администратора совпадают с личной выдачей участнику.
    // Проверяем повтор доставки, смену фразы и упражнения, единое подтверждение и публикацию просроченного дня.
    @Test
    void previewsPersonalExercisesAndPublishesOnlyTheApprovedVersions() {
        ProgramDay day = plannedDay();
        Program program = day.getProgram();
        program.setExercisesPerDay(2);
        program.setTimezone("Europe/Moscow");
        program.setPostTime("09:00");
        programs.save(program);
        day.setDate(day.getDate().plusDays(2));
        days.save(day);
        int programId = program.getId();
        Exercise main = exercises.findByName(EXERCISE_NAME).orElseThrow();
        main.setVariantRepsPercent(60);
        exercises.save(main);
        Exercise regular = saveSelectionExercise("Дополнительное движение", null);
        Exercise replacement = saveSelectionExercise("Другое движение", null);
        replacement.setComment("Finish with [2*#] reps.");
        exercises.save(replacement);
        TgUser owner = addAdmin(FIRST_USER);
        TgUser second = addAdmin(FIRST_USER + 1);
        second.setMaxPullUps(18);
        users.updateMaxPullUps(second);
        TgUser outsider = addAdmin(FIRST_USER + 2);
        TgUser participant = addUser(FIRST_USER + 3);
        addParticipant(day, owner, true);
        assertThat(challengeAdmin.adoptProgram(programId, owner)).isEqualTo(ProgramActionResult.SUCCESS);
        assertThat(challengeAdmin.adoptProgram(programId, outsider)).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertThat(challengeAdmin.appointAdministrator(programId, owner, participant.getTgId())).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertThat(challengeAdmin.appointAdministrator(programId, owner, second.getTgId())).isEqualTo(ProgramActionResult.SUCCESS);
        assertThat(challengeAdmin.appointAdministrator(programId, second, outsider.getTgId())).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertThat(challengeAdmin.findManageablePrograms(outsider)).isEmpty();
        assertThat(challengeAdmin.pauseProgram(programId, outsider)).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertThat(challengeAdmin.deleteProgram(programId, outsider)).isEqualTo(ProgramActionResult.NOT_FOUND);
        stubSuccessfulGroupMessages();
        when(telegram.sendTextWithResult(eq(owner.getTgId()), anyString(), any(InlineKeyboardMarkup.class)))
                .thenReturn(new SentMessageInfo(16, null), new SentMessageInfo(19, null));
        when(telegram.sendTextWithResult(eq(second.getTgId()), anyString(), any(InlineKeyboardMarkup.class)))
                .thenReturn(new SentMessageInfo(null, null), new SentMessageInfo(17, null));
        when(telegram.editText(anyLong(), anyInt(), anyString(), any())).thenReturn(true);
        Instant publishAt = day.getDate().atTime(9, 0).atZone(ZoneId.of(program.getTimezone())).toInstant();
        Instant previewAt = publishAt.minusSeconds(86_400);
        dailyRunner.runDaily(programId, previewAt.minusSeconds(1));
        verifyNoInteractions(telegram);
        dailyRunner.runDaily(programId, previewAt);
        dailyRunner.runDaily(programId, previewAt.plusSeconds(60));

        List<DayExercise> selected = dayExercises.findByProgramDay_IdOrderById(day.getId());
        assertThat(selected).hasSize(2);
        DayExercise first = selected.getFirst();
        DayExercise secondSlot = selected.getLast();
        assertThat(first.isFirstOfDay()).isTrue();
        assertThat(secondSlot.isFirstOfDay()).isFalse();
        assertThat(secondSlot.getExercise().getId()).isEqualTo(regular.getId());
        DaySaying firstChoice = sayings.find(day.getId()).orElseThrow();
        assertThat(firstChoice.approved()).isFalse();

        // Для максимумов 6 и 18 один коэффициент варианта даёт разные персональные нормы.
        String firstLine = "<b>" + EXERCISE_NAME + "</b>\nCount: 5 reps";
        String header = firstChoice.textEn() + "\n\nDay 1. Your personal task:\n\n";
        String lastLine = "<b>Дополнительное движение</b>\nCount: 10 reps";
        verify(telegram).sendTextWithResult(eq(FIRST_USER), eq(header + firstLine + "\n\n" + lastLine), any(InlineKeyboardMarkup.class));
        String colleaguePreview = header + "<b>" + EXERCISE_NAME + "</b>\nCount: 16 reps\n\n" + lastLine;
        verify(telegram, times(2)).sendTextWithResult(eq(second.getTgId()), eq(colleaguePreview), any(InlineKeyboardMarkup.class));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM exercise_preference", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM personal_day_card", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_preview", Integer.class)).isEqualTo(2);

        // Посторонний администратор и нажатие с чужого сообщения не могут принять решение.
        int dayId = day.getId();
        assertThat(dailyRunner.reviewWorkout(dayId, 0, 16, outsider, true)).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertThat(dailyRunner.reviewWorkout(dayId, 0, 17, owner, true)).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertThat(dailyRunner.replaceReview(secondSlot.getId(), 0, replacement.getId(), outsider)).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertThat(dailyRunner.reviewWorkout(dayId, 0, 16, owner, false)).isEqualTo(ProgramActionResult.SUCCESS);
        // Ещё до обновления сводки у второго администратора подтверждение старой фразы устарело.
        assertThat(dailyRunner.reviewWorkout(dayId, 0, 17, second, true)).isEqualTo(ProgramActionResult.NOT_FOUND);
        dailyRunner.refreshExercisePreviews(dayId);
        DaySaying next = sayings.find(dayId).orElseThrow();
        assertThat(next.sayingId()).isNotEqualTo(firstChoice.sayingId());
        verify(telegram).editText(eq(FIRST_USER), eq(16), contains(next.textEn()), any(InlineKeyboardMarkup.class));
        verify(telegram).editText(eq(second.getTgId()), eq(17), contains(next.textEn()), any(InlineKeyboardMarkup.class));
        assertThat(dailyRunner.reviewWorkout(dayId, 1, 17, second, true)).isEqualTo(ProgramActionResult.SUCCESS);
        assertThat(sayings.find(dayId).orElseThrow().approved()).isTrue();
        assertThat(dayExercises.findByProgramDay_IdOrderById(dayId)).allMatch(DayExercise::isReviewApproved);
        dailyRunner.runDaily(programId, previewAt.plusSeconds(120));
        verify(telegram, never()).sendAlbum(eq(GROUP_CHAT), anyList());

        // После замены требуется решение по обновлённому дню. До него время публикации уже наступило.
        assertThat(dailyRunner.replaceReview(secondSlot.getId(), 0, first.getExercise().getId(), second)).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertThat(dailyRunner.replaceReview(secondSlot.getId(), 0, replacement.getId(), second)).isEqualTo(ProgramActionResult.SUCCESS);
        assertThat(dailyRunner.reviewWorkout(dayId, 2, 16, owner, true)).isEqualTo(ProgramActionResult.NOT_FOUND);
        dailyRunner.runDaily(programId, publishAt);
        verify(telegram, never()).sendAlbum(eq(GROUP_CHAT), anyList());
        String replacementCaption = "<b>Другое движение</b>\nFinish with 20 reps.";
        String finalBody = next.textEn() + "\n\nDay 1. Your personal task:\n\n" + firstLine + "\n\n" + replacementCaption;
        verify(telegram).editText(eq(FIRST_USER), eq(16), eq(finalBody), any(InlineKeyboardMarkup.class));
        assertThat(dailyRunner.reviewWorkout(dayId, 3, 16, owner, true)).isEqualTo(ProgramActionResult.SUCCESS);

        // Публикация через сутки даёт ровно тот же текст, а общая группа видит только названия.
        dailyRunner.runDaily(programId, publishAt.plusSeconds(86_400));
        dailyRunner.runDaily(programId, publishAt.plusSeconds(86_460));
        verify(telegram).sendAlbum(
                eq(GROUP_CHAT),
                argThat(videos -> videos.size() == 2 && videos.getLast().caption().equals("<b>Другое движение</b>"))
        );
        verify(telegram).sendAlbum(
                eq(FIRST_USER),
                argThat(videos -> videos.size() == 2 && videos.getFirst().caption().equals(firstLine)
                        && videos.getLast().caption().equals(replacementCaption))
        );
        verify(telegram).sendTextWithResult(
                eq(GROUP_CHAT),
                argThat(text -> text.contains(next.textRu()) && !text.contains("60%")),
                any(Keyboard.class)
        );
        verify(telegram).sendTextWithResult(eq(FIRST_USER), eq(finalBody), any(InlineKeyboardMarkup.class));
        assertPublished(day, 12, 14, 13);
        assertThat(dailyRunner.reviewWorkout(dayId, 3, 16, owner, true)).isEqualTo(ProgramActionResult.NOT_FOUND);
    }

    // У администратора изменился максимум до следующей проверки расписания. Подтвердить можно только новый расчёт.
    // Если сводка не обновилась, прежняя подпись видео восстанавливается, повтор использует тот же альбом.
    @Test
    void retriesAnIncompleteRevisionAndRequiresTheDisplayedPersonalLoad() {
        ProgramDay day = plannedDay();
        TgUser admin = addAdmin(FIRST_USER);
        assertThat(dailyRunner.adoptProgram(day.getProgram().getId(), admin)).isEqualTo(ProgramActionResult.SUCCESS);
        when(telegram.sendAlbum(eq(FIRST_USER), anyList())).thenAnswer(call -> {
            List<AlbumVideo> videos = call.getArgument(1);
            return List.of(new SentAlbumVideo(videos.getFirst().exercise(), new SentMessageInfo(61, "clip")));
        });
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(InlineKeyboardMarkup.class)))
                .thenReturn(new SentMessageInfo(62, null), new SentMessageInfo(null, null));
        when(telegram.editCaption(eq(FIRST_USER), eq(61), anyString(), isNull())).thenReturn(true);
        when(telegram.editText(eq(FIRST_USER), eq(62), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(false, true);
        dailyRunner.runDaily(day.getProgram().getId());
        int dayId = day.getId();
        admin.setMaxPullUps(20);
        users.updateMaxPullUps(admin);

        // Пока бот показывал 9 повторений, администратор изменил замер. Отказ не подтверждает даже фразу дня.
        assertThat(dailyRunner.reviewWorkout(dayId, 0, 62, admin, true)).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertThat(sayings.find(dayId).orElseThrow().approved()).isFalse();
        dailyRunner.refreshExercisePreviews(dayId);
        verify(telegram).editCaption(eq(FIRST_USER), eq(61), contains("Count: 9 reps"), isNull());
        assertThat(jdbc.queryForObject("SELECT revision FROM workout_preview", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT body_html FROM workout_preview", String.class)).contains("Count: 9 reps");

        // Повторная попытка успешна. Ни у альбома, ни у сводки не меняется номер сообщения.
        dailyRunner.refreshExercisePreviews(dayId);
        verify(telegram).sendAlbum(eq(FIRST_USER), anyList());
        verify(telegram, times(2)).editCaption(eq(FIRST_USER), eq(61), contains("Count: 30 reps"), isNull());
        assertThat(jdbc.queryForObject("SELECT body_html FROM workout_preview", String.class)).contains("Count: 30 reps");
        assertThat(dailyRunner.reviewWorkout(dayId, 1, 62, admin, true)).isEqualTo(ProgramActionResult.SUCCESS);
        assertThat(dayExercises.findByProgramDay_IdOrderById(dayId)).allMatch(DayExercise::isReviewApproved);
        assertThat(sayings.find(dayId).orElseThrow().approved()).isTrue();
    }

    // В выходной администратор получает только фразу для отдыха. После её утверждения и при перевыкладке текст сохраняется.
    @Test
    void reviewsRestDaySayingWithoutPreparingExercises() {
        ProgramDay day = plannedDay();
        Program program = day.getProgram();
        program.setRestDayFrequency(1);
        programs.save(program);
        day.setDate(day.getDate().plusDays(1));
        day.setDayIndex(2);
        days.save(day);
        int programId = program.getId();
        TgUser owner = addAdmin(FIRST_USER);
        addParticipant(day, owner, true);
        assertThat(dailyRunner.adoptProgram(programId, owner)).isEqualTo(ProgramActionResult.SUCCESS);
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(25, null));
        when(telegram.editText(eq(FIRST_USER), eq(25), anyString(), any())).thenReturn(true);
        when(telegram.sendTextWithResult(eq(GROUP_CHAT), anyString(), any(Keyboard.class)))
                .thenReturn(new SentMessageInfo(30, null), new SentMessageInfo(31, null));
        when(telegram.deleteMessage(GROUP_CHAT, 30)).thenReturn(true);
        Instant publishAt = day.getDate().atStartOfDay(ZoneOffset.UTC).toInstant();
        dailyRunner.runDaily(programId, publishAt.minusSeconds(86_400));
        DaySaying saying = sayings.find(day.getId()).orElseThrow();
        assertThat(jdbc.queryForObject("SELECT rest_day FROM daily_saying WHERE id = ?", Boolean.class, saying.sayingId())).isTrue();
        dailyRunner.runDaily(programId, publishAt);
        verify(telegram).sendTextWithResult(eq(FIRST_USER), contains(saying.textEn()), any(InlineKeyboardMarkup.class));
        verify(telegram, never()).sendTextWithResult(eq(GROUP_CHAT), anyString(), any(Keyboard.class));
        assertThat(dayExercises.findByProgramDay_IdOrderById(day.getId())).isEmpty();

        assertThat(dailyRunner.reviewSaying(day.getId(), saying.revision(), true, owner)).isEqualTo(ProgramActionResult.SUCCESS);
        dailyRunner.runDaily(programId, publishAt.plusSeconds(60));
        assertPublished(day, 30);
        verify(telegram).sendText(eq(FIRST_USER), contains(saying.textEn()));
        assertThat(dailyRunner.republishLastPublishedDay(programId, owner)).isEqualTo(ProgramActionResult.SUCCESS);
        verify(telegram, times(2)).sendTextWithResult(eq(GROUP_CHAT), contains(saying.textRu()), any(Keyboard.class));
        verify(telegram, never()).sendAlbum(anyLong(), anyList());
        assertThat(dailyRunner.reviewSaying(day.getId(), saying.revision(), false, owner)).isEqualTo(ProgramActionResult.NOT_FOUND);
        assertPublished(day, 31);
    }

    // Перевыкладка старого дня без задания не создаёт новое задание задним числом.
    @Test
    void doesNotRegenerateAnAlreadyPublishedDay() {
        ProgramDay day = plannedDay();
        TgUser admin = addAdmin(FIRST_USER);
        day.setStatus("published");
        days.save(day);

        assertThat(dailyRunner.republishLastPublishedDay(day.getProgram().getId(), admin)).isEqualTo(ProgramActionResult.NO_CHANGES);
        assertThat(dayExercises.findByProgramDay_IdOrderById(day.getId())).isEmpty();
        verifyNoInteractions(telegram);
    }

    // Отметку может сохранить только активный участник опубликованного тренировочного дня, один раз.
    @Test
    void recordsCompletionOnlyForEligibleParticipantAndDay() {
        ProgramDay trainingDay = plannedDay();
        TgUser activeUser = addUser(FIRST_USER);
        TgUser inactiveUser = addUser(INACTIVE_USER);
        TgUser outsider = addUser(INACTIVE_USER + 1);
        addParticipant(trainingDay, activeUser, true);
        addParticipant(trainingDay, inactiveUser, false);
        Integer dayId = trainingDay.getId();
        Integer userId = activeUser.getId();
        DayExercise trainingExercise = new DayExercise();
        trainingExercise.setProgramDay(trainingDay);
        trainingExercise.setExercise(exercises.findByName(EXERCISE_NAME).orElseThrow());
        dayExercises.save(trainingExercise);
        assertThat(completions.markCompleted(dayId, userId)).isZero();
        jdbc.update("UPDATE program_day SET status = 'published' WHERE id = ?", dayId);
        jdbc.update("UPDATE program SET rest_day_frequency = 1 WHERE id = ?", trainingDay.getProgram().getId());
        ProgramDay restDay = new ProgramDay();
        restDay.setProgram(trainingDay.getProgram());
        restDay.setDayIndex(2);
        restDay.setDate(trainingDay.getDate().plusDays(1));
        restDay.setStatus("published");
        days.save(restDay);
        assertThat(completions.markCompleted(dayId, inactiveUser.getId())).isZero();
        assertThat(completions.markCompleted(dayId, outsider.getId())).isZero();
        assertThat(completions.markCompleted(Integer.MAX_VALUE, userId)).isZero();
        assertThat(completions.markCompleted(restDay.getId(), userId)).isZero();
        assertThat(completions.markCompleted(dayId, userId)).isOne();
        assertThat(completions.markCompleted(dayId, userId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM completion WHERE program_day_id = ? AND user_id = ?", Integer.class, dayId, userId))
                .isOne();
    }

    // Дата вступления читается в формате SQLite CURRENT_TIMESTAMP и в формате импорта PostgreSQL с дробной секундой.
    @Test
    void readsSqliteAndImportedParticipantTimestamps() {
        ProgramDay day = plannedDay();
        Integer programId = day.getProgram().getId();
        Integer firstUserId = addUser(FIRST_USER).getId();
        Integer secondUserId = addUser(INACTIVE_USER).getId();
        String importedTimestamp = "2026-12-02T19:16:33.123456";
        jdbc.update("INSERT INTO program_participant (program_id, user_id, joined_at) VALUES (?, ?, CURRENT_TIMESTAMP)", programId, firstUserId);
        jdbc.update("INSERT INTO program_participant (program_id, user_id, joined_at) VALUES (?, ?, ?)", programId, secondUserId, importedTimestamp);
        String sqliteTimestamp = jdbc.queryForObject(
                "SELECT joined_at FROM program_participant WHERE program_id = ? AND user_id = ?",
                String.class,
                programId,
                firstUserId
        );

        assertThat(participants.findByProgram_IdAndUser_Id(programId, firstUserId).orElseThrow().getJoinedAt())
                .isEqualTo(LocalDateTime.parse(sqliteTimestamp.replace(' ', 'T')));
        assertThat(participants.findByProgram_IdAndUser_Id(programId, secondUserId).orElseThrow().getJoinedAt())
                .isEqualTo(LocalDateTime.of(2026, 12, 2, 19, 16, 33, 123_456_000));
    }

    // Нарушение внешнего ключа отменяет предшествующую запись MyBatis в той же транзакции.
    @Test
    void rollsBackMyBatisWritesWhenDatabaseRejectsInvalidForeignKey() {
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            addUser(FIRST_USER);
            jdbc.update("INSERT INTO program_participant (program_id, user_id, joined_at) VALUES (999, 999, CURRENT_TIMESTAMP)");
        })).rootCause().isInstanceOfSatisfying(SQLiteException.class, failure ->
                assertThat(failure.getResultCode()).isEqualTo(SQLiteErrorCode.SQLITE_CONSTRAINT_FOREIGNKEY));
        assertThat(users.findByTgId(FIRST_USER)).isEmpty();
    }

    // Повторный импорт заменяет связи с типами, а ошибка во второй строке откатывает изменения первой.
    @Test
    void importsUnicodeAndReplacesTypesAtomically() throws IOException {
        String header = "name,type_name,base_reps,is_static_reps,static_reps,reps_unit,enabled,selection_group,video_path,comment\n";
        Path csv = databaseDirectory.resolve("exercises.csv");
        Files.writeString(csv, header + "Жим гантелей,Первый тип;Второй тип,10,false,0,reps,false,1,videos/old.mp4,Исходное описание\n");
        assertThat(csvImporter.importExercises(csv)).isEqualTo(new ExerciseCsvImportResult(1, 0));
        Exercise original = exercises.findByName("Жим гантелей").orElseThrow();
        assertThat(original.getTypes()).extracting(ExerciseType::getName).containsExactlyInAnyOrder("Первый тип", "Второй тип");
        assertThat(original.getEnabled()).isFalse();
        assertThat(original.getSelectionGroup()).isEqualTo("1");
        assertThat(exercises.updateFileId(original, "cached-old-video")).isOne();
        assertThat(csvImporter.importExercises(csv)).isEqualTo(new ExerciseCsvImportResult(0, 1));
        assertThat(exercises.findById(original.getId()).orElseThrow().getFileId()).isEqualTo("cached-old-video");
        Files.writeString(csv, header + "Жим гантелей,Второй тип|Третий тип,12,false,0,reps,,7,,Обновлённое описание\n");
        assertThat(csvImporter.importExercises(csv)).isEqualTo(new ExerciseCsvImportResult(0, 1));
        Exercise updated = exercises.findByName("Жим гантелей").orElseThrow();
        assertThat(updated.getId()).isEqualTo(original.getId());
        assertThat(updated.getTypes()).extracting(ExerciseType::getName).containsExactlyInAnyOrder("Второй тип", "Третий тип");
        assertThat(updated.getEnabled()).isFalse();
        assertThat(updated.getSelectionGroup()).isEqualTo("7");
        assertThat(updated.getComment()).isEqualTo("Обновлённое описание");
        assertThat(updated.getVideoPath()).isNull();
        assertThat(updated.getFileId()).isNull();
        Files.writeString(csv, header
                + "Жим гантелей,Временный тип,99,false,0,reps,true,9,,Частичное изменение\n"
                + "Другое упражнение,Тип ошибочной строки,не число,false,0,reps,true,,,\n");
        assertThatThrownBy(() -> csvImporter.importExercises(csv)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Строка 3");
        Exercise afterFailure = exercises.findByName("Жим гантелей").orElseThrow();
        assertThat(afterFailure.getTypes()).extracting(ExerciseType::getName).containsExactlyInAnyOrder("Второй тип", "Третий тип");
        assertThat(afterFailure.getBaseReps()).isEqualTo(12);
        assertThat(afterFailure.getEnabled()).isFalse();
        assertThat(afterFailure.getSelectionGroup()).isEqualTo("7");
        assertThat(afterFailure.getComment()).isEqualTo("Обновлённое описание");
        assertThat(exerciseTypes.findByName("Временный тип")).isEmpty();
        assertThat(exerciseTypes.findByName("Тип ошибочной строки")).isEmpty();
    }

    // После удаления челленджа у единой сводки исчезает управление. Проверяем права и каскадную очистку.
    @Test
    void retiresWorkoutPreviewWhenDeletingAProgram() {
        ProgramDay day = plannedDay();
        TgUser owner = addAdmin(FIRST_USER);
        TgUser outsider = addAdmin(FIRST_USER + 1);
        int programId = day.getProgram().getId();
        assertThat(challengeAdmin.adoptProgram(programId, owner)).isEqualTo(ProgramActionResult.SUCCESS);
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(21, null));
        when(telegram.sendAlbum(eq(FIRST_USER), anyList())).thenAnswer(call -> {
            List<AlbumVideo> videos = call.getArgument(1);
            return List.of(new SentAlbumVideo(videos.getFirst().exercise(), new SentMessageInfo(22, "clip")));
        });
        dailyRunner.runDaily(programId);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_preview_part", Integer.class)).isOne();

        // Запрос другого администратора бота не должен лишить владельца возможности завершить проверку.
        assertThat(dailyRunner.deleteProgram(programId, outsider)).isEqualTo(ProgramActionResult.NOT_FOUND);
        verify(telegram, never()).clearInlineKeyboard(anyLong(), anyInt());
        assertThat(dailyRunner.deleteProgram(programId, owner)).isEqualTo(ProgramActionResult.SUCCESS);
        verify(telegram).clearInlineKeyboard(FIRST_USER, 21);
        verify(telegram, never()).clearInlineKeyboard(FIRST_USER, 22);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_preview", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_preview_part", Integer.class)).isZero();
        assertThat(days.findById(day.getId())).isEmpty();
    }

    // У повторного импорта той же карточки и у неудачного пакета нет последствий для проверки.
    // После реальной правки всем администраторам уходит пересчитанная версия с отдельным подтверждением.
    @Test
    void renewsOnlyCommittedChangesToAnApprovedExercise() throws IOException {
        ProgramDay day = plannedDay();
        TgUser owner = addAdmin(FIRST_USER);
        assertThat(challengeAdmin.adoptProgram(day.getProgram().getId(), owner)).isEqualTo(ProgramActionResult.SUCCESS);
        Exercise exercise = exercises.findByName(EXERCISE_NAME).orElseThrow();
        jdbc.update(
                "INSERT INTO day_exercise (program_day_id, exercise_id, reps, review_approved) VALUES (?, ?, 0, 1)",
                day.getId(),
                exercise.getId()
        );
        String header = "name,type_name,base_reps,is_static_reps,static_reps,selection_group,variant_reps_percent\n";
        String row = EXERCISE_NAME + "," + TYPE_NAME + ",10,false,0,1,";
        Path csv = databaseDirectory.resolve("approved.csv");

        // CSV пересоздаёт связи с типами. Пока их состав и содержимое полей те же, подтверждение должно сохраниться.
        Files.writeString(csv, header + row + "100\n");
        csvImporter.importExercises(csv);
        Files.writeString(csv, header + row + "60\nОшибка,Тест,2,false,0,1,0\n");
        assertThatThrownBy(() -> csvImporter.importExercises(csv)).isInstanceOf(IllegalArgumentException.class);
        DayExercise original = dayExercises.findByProgramDay_IdOrderById(day.getId()).getFirst();
        assertThat(original.isReviewApproved()).isTrue();
        assertThat(original.getReviewRevision()).isZero();
        assertThat(original.getExercise().getVariantRepsPercent()).isEqualTo(100);
        verifyNoInteractions(telegram);

        // Максимум владельца равен 6. При 60% от стартовых девяти повторений результат округляется до пяти.
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(51, null));
        Files.writeString(csv, header + row + "60\n");
        csvImporter.importExercises(csv);
        DayExercise edited = dayExercises.findById(original.getId()).orElseThrow();
        assertThat(edited.getReviewRevision()).isOne();
        assertThat(edited.isReviewApproved()).isFalse();
        verify(telegram).sendTextWithResult(
                eq(FIRST_USER),
                argThat(body -> body.contains("Count: 5 reps") && !body.contains("60%")),
                any(InlineKeyboardMarkup.class)
        );
    }

    // При нулевом максимуме первое место использует облегчённую замену. Если её заняли в другом месте,
    // прежний предпросмотр первого места теряет силу. Подтверждение третьего движения сохраняется.
    @Test
    void renewsAffectedAlternativeWhenAnotherSlotTakesIt() {
        ProgramDay day = plannedDay();
        TgUser owner = addAdmin(FIRST_USER);
        owner.setMaxPullUps(0);
        users.updateMaxPullUps(owner);
        assertThat(challengeAdmin.adoptProgram(day.getProgram().getId(), owner)).isEqualTo(ProgramActionResult.SUCCESS);
        Exercise main = exercises.findByName(EXERCISE_NAME).orElseThrow();
        Exercise easier = saveSelectionExercise("Supported pull-up", null);
        easier.getTypes().addAll(main.getTypes());
        easier.setDifficulty(1);
        exercises.save(easier);
        exercises.editField(main.getId(), ExerciseEditField.ALTERNATIVE, null, easier.getId());
        Exercise second = saveSelectionExercise("Step up", null);
        Exercise third = saveSelectionExercise("Balance", null);
        for (Exercise assigned : List.of(main, second, third)) {
            jdbc.update(
                    "INSERT INTO day_exercise (program_day_id, exercise_id, reps, review_approved) VALUES (?, ?, 0, 1)",
                    day.getId(),
                    assigned.getId()
            );
        }

        // Повтор одной замены в двух местах исключён. Владелец должен увидеть пропуск вместо прежнего первого движения.
        int slot = dayExercises.findByProgramDay_IdOrderById(day.getId()).get(1).getId();
        assertThat(dailyRunner.replaceReview(slot, 0, easier.getId(), owner)).isEqualTo(ProgramActionResult.SUCCESS);
        List<DayExercise> updated = dayExercises.findByProgramDay_IdOrderById(day.getId());
        assertThat(updated).extracting(DayExercise::getReviewRevision).containsExactly(1, 1, 0);
        assertThat(updated).extracting(DayExercise::isReviewApproved).containsExactly(false, false, true);
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(61, null));
        dailyRunner.refreshExercisePreviews(day.getId());
        verify(telegram).sendTextWithResult(eq(FIRST_USER), contains("Skip “" + EXERCISE_NAME + "”"), any(InlineKeyboardMarkup.class));
    }

    // Пропущенная сложность даёт 3 новой записи и сохраняет старую, а значение вне шкалы отменяет весь импорт.
    @Test
    void importsOptionalDifficultyAndRejectsOutOfRangeValues() throws IOException {
        String header = "name,type_name,base_reps,is_static_reps,static_reps";
        String first = "Fixture A,Fixture type,10,false,0";
        String second = "Fixture B,Fixture type,10,false,0";
        Path csv = databaseDirectory.resolve("difficulty.csv");
        Files.writeString(csv, header + "\n" + first + "\n");
        csvImporter.importExercises(csv);
        assertThat(exercises.findByName("Fixture A").orElseThrow().getDifficulty()).isEqualTo(3);

        Files.writeString(csv, header + ",difficulty\n" + first + ",5\n" + second + ",1\n");
        csvImporter.importExercises(csv);
        assertThat(exercises.findByName("Fixture A").orElseThrow().getDifficulty()).isEqualTo(5);
        assertThat(exercises.findByName("Fixture B").orElseThrow().getDifficulty()).isOne();

        Files.writeString(csv, header + ",difficulty\n" + first + ",\n");
        csvImporter.importExercises(csv);
        Files.writeString(csv, header + "\n" + first + "\n");
        csvImporter.importExercises(csv);
        assertThat(exercises.findByName("Fixture A").orElseThrow().getDifficulty()).isEqualTo(5);

        for (String invalid : List.of("0", "6", "2.5", "hard")) {
            Files.writeString(csv, header + ",difficulty\n" + first + ",2\n" + second + "," + invalid + "\n");
            assertThatThrownBy(() -> csvImporter.importExercises(csv))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Строка 3")
                    .hasMessageContaining("difficulty");
        }
        assertThat(exercises.findByName("Fixture A").orElseThrow().getDifficulty()).isEqualTo(5);
        assertThat(exercises.findByName("Fixture B").orElseThrow().getDifficulty()).isOne();
    }

    // Редактор сохраняет точную нагрузку, блокирует устаревшую правку и сохраняет идентификатор и связи при переименовании.
    @Test
    void editsOnlyTheExpectedFieldAndKeepsExerciseId() {
        plannedDay();
        Exercise original = exercises.findByName(EXERCISE_NAME).orElseThrow();
        original.setStaticRepsValue(5);
        exercises.save(original);
        Exercise another = new Exercise();
        another.setName("Other exercise");
        another.setBaseReps(3);
        exercises.save(another);
        int id = original.getId();

        // Значение меньше прежней добавки нельзя записать простым вычитанием из базовой нагрузки.
        assertThat(original.getDynamicBaseReps()).isEqualTo(15);
        assertThat(exercises.editLoad(original, false, 3)).isOne();
        assertThat(exercises.editLoad(original, false, 15)).isZero();
        Exercise updatedLoad = exercises.findById(id).orElseThrow();
        assertThat(updatedLoad.getDynamicBaseReps()).isEqualTo(3);
        assertThat(updatedLoad.getStaticRepsValue()).isZero();
        assertThat(exercises.editField(id, ExerciseEditField.COMMENT, null, "Описание")).isOne();
        assertThat(exercises.editField(id, ExerciseEditField.UNIT, RepsUnit.REPS, RepsUnit.SEC)).isOne();
        assertThat(exercises.editLoad(updatedLoad, true, updatedLoad.getDynamicBaseReps())).isOne();
        assertThat(exercises.editLoad(updatedLoad, false, 9)).isZero();
        assertThat(exercises.editField(id, ExerciseEditField.NAME, EXERCISE_NAME, another.getName())).isZero();
        assertThat(exercises.editField(id, ExerciseEditField.NAME, EXERCISE_NAME, "New name")).isOne();

        Exercise changed = exercises.findByName("New name").orElseThrow();
        assertThat(changed.getId()).isEqualTo(id);
        assertThat(changed.getStaticRepsValue()).isEqualTo(3);
        assertThat(changed.getComment()).isEqualTo("Описание");
        assertThat(changed.getStaticReps()).isTrue();
        assertThat(changed.getRepsUnit()).isEqualTo(RepsUnit.SEC);
        assertThat(changed.getTypes()).extracting(ExerciseType::getName).containsExactly(TYPE_NAME);

        assertThat(exercises.editLoad(changed, false, changed.getStaticRepsValue())).isOne();
        Exercise dynamicAgain = exercises.findById(id).orElseThrow();
        assertThat(dynamicAgain.getStaticReps()).isFalse();
        assertThat(dynamicAgain.getDynamicBaseReps()).isEqualTo(3);
    }

    // Редактор показывает текущее описание, экранирует HTML и сокращает длинную старую запись.
    @Test
    void previewsExistingCommentSafely() {
        stubSuccessfulCatalogScreen();
        plannedDay();
        Exercise exercise = exercises.findByName(EXERCISE_NAME).orElseThrow();
        String comment = "A < B & C " + "текст ".repeat(200) + "конец";
        assertThat(exercises.editField(exercise.getId(), ExerciseEditField.COMMENT, null, comment)).isOne();
        TgUser user = addUser(FIRST_USER);
        user.setRole(UserRole.ADMIN);
        user.setLocale(Locale.ENGLISH);
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(ForceReply.class))).thenReturn(new SentMessageInfo(62, null));
        editor.handle(FIRST_USER, user, "xed:open:" + exercise.getId());
        ExerciseEditState menu = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        editor.handle(FIRST_USER, user, "xed:" + menu.token() + ":comment");

        verify(telegram).editText(
                eq(FIRST_USER),
                eq(49),
                argThat(text -> text.startsWith("📝 Description\nCurrent value: A &lt; B &amp; C ")
                        && text.endsWith("…") && !text.contains("конец")),
                any(InlineKeyboardMarkup.class)
        );
        assertThat(exercises.findById(exercise.getId()).orElseThrow().getComment()).isEqualTo(comment);
    }

    // Кнопки администратора задают только целую сложность 1–5 и сразу сохраняют выбранное значение.
    @Test
    void editsDifficultyThroughAdminButtons() {
        stubSuccessfulCatalogScreen();
        plannedDay();
        Exercise exercise = exercises.findByName(EXERCISE_NAME).orElseThrow();
        TgUser user = addUser(FIRST_USER);
        user.setRole(UserRole.ADMIN);
        user.setLocale(Locale.ENGLISH);
        editor.handle(FIRST_USER, user, "xed:open:" + exercise.getId());
        ExerciseEditState menu = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        editor.handle(FIRST_USER, user, "xed:" + menu.token() + ":difficulty");

        ArgumentCaptor<InlineKeyboardMarkup> keyboard = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(telegram).editText(eq(FIRST_USER), eq(49), eq("📊 Difficulty\nCurrent value: 3"), keyboard.capture());
        ExerciseEditState field = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        assertThat(field.promptMessageId()).isNull();
        assertThat(keyboard.getValue().inlineKeyboard()[0]).extracting(InlineKeyboardButton::text)
                .containsExactly("1", "2", "3", "4", "5");

        editor.handle(FIRST_USER, user, "xed:" + field.token() + ":6");
        assertThat(exercises.findById(exercise.getId()).orElseThrow().getDifficulty()).isEqualTo(3);
        editor.handle(FIRST_USER, user, keyboard.getValue().inlineKeyboard()[0][4].callbackData());
        assertThat(exercises.findById(exercise.getId()).orElseThrow().getDifficulty()).isEqualTo(5);
    }

    // Администратор задаёт положительный процент. Старый CSV и пустой столбец сохраняют его, явный процент обновляет.
    @Test
    void editsVariantRepsPercentAndPreservesItOnLegacyImport() throws IOException {
        stubSuccessfulCatalogScreen();
        String header = "name,type_name,base_reps,is_static_reps,static_reps,selection_group";
        String row = "Towel pull-up,Arms,10,false,0,1";
        Path csv = databaseDirectory.resolve("variant-reps.csv");
        Files.writeString(csv, header + "\n" + row + "\n");
        csvImporter.importExercises(csv);
        Exercise exercise = exercises.findByName("Towel pull-up").orElseThrow();
        assertThat(exercise.getVariantRepsPercent()).isEqualTo(100);

        TgUser user = addAdmin(FIRST_USER);
        user.setLocale(Locale.ENGLISH);
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(ForceReply.class))).thenReturn(new SentMessageInfo(62, null));
        editor.handle(FIRST_USER, user, "xed:open:" + exercise.getId());
        ExerciseEditState menu = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        editor.handle(FIRST_USER, user, "xed:" + menu.token() + ":variant_reps_percent");

        Message message = mock(Message.class);
        Message reply = mock(Message.class);
        when(message.replyToMessage()).thenReturn(reply);
        when(reply.messageId()).thenReturn(62);
        editor.handleInput(new MessageHandlerContext(FIRST_USER, FIRST_USER, message, "0", Locale.ENGLISH, true, false));
        assertThat(exercises.findById(exercise.getId()).orElseThrow().getVariantRepsPercent()).isEqualTo(100);
        editor.handleInput(new MessageHandlerContext(FIRST_USER, FIRST_USER, message, "60", Locale.ENGLISH, true, false));

        // Повторный импорт той же карточки не стирает настройку, сделанную в Telegram.
        csvImporter.importExercises(csv);
        Files.writeString(csv, header + ",variant_reps_percent\n" + row + ",\n");
        csvImporter.importExercises(csv);
        assertThat(exercises.findById(exercise.getId()).orElseThrow().getVariantRepsPercent()).isEqualTo(60);
        Files.writeString(csv, header + ",variant_reps_percent\n" + row + ",70\n");
        csvImporter.importExercises(csv);
        assertThat(exercises.findById(exercise.getId()).orElseThrow().getVariantRepsPercent()).isEqualTo(70);
    }

    // Редактор отклоняет ссылку на себя, сохраняет подходящую замену, а повторный CSV-импорт сохраняет эту связь.
    @Test
    void editsAndClearsAnEasierAlternative() throws IOException {
        stubSuccessfulCatalogScreen();
        String header = "name,type_name,base_reps,is_static_reps,static_reps,difficulty\n";
        Path csv = databaseDirectory.resolve("alternative-exercises.csv");
        Files.writeString(csv, header + "Step-up,Legs,5,false,0,3\nLow step-up,Legs,3,false,0,1\n");
        csvImporter.importExercises(csv);
        Exercise source = exercises.findByName("Step-up").orElseThrow();
        Exercise candidate = exercises.findByName("Low step-up").orElseThrow();
        TgUser user = addUser(FIRST_USER);
        user.setRole(UserRole.ADMIN);
        user.setLocale(Locale.ENGLISH);
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(ForceReply.class))).thenReturn(new SentMessageInfo(62, null));
        editor.handle(FIRST_USER, user, "xed:open:" + source.getId());
        ExerciseEditState menu = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        editor.handle(FIRST_USER, user, "xed:" + menu.token() + ":alternative");
        Message message = mock(Message.class);
        Message reply = mock(Message.class);
        when(message.replyToMessage()).thenReturn(reply);
        when(reply.messageId()).thenReturn(62);
        editor.handleInput(new MessageHandlerContext(FIRST_USER, FIRST_USER, message, source.getId().toString(), Locale.ENGLISH, true, false));
        assertThat(exercises.findById(source.getId()).orElseThrow().getAlternativeExerciseId()).isNull();
        editor.handleInput(new MessageHandlerContext(FIRST_USER, FIRST_USER, message, candidate.getId().toString(), Locale.ENGLISH, true, false));
        assertThat(exercises.findById(source.getId()).orElseThrow().getAlternativeExerciseId()).isEqualTo(candidate.getId());
        csvImporter.importExercises(csv);
        assertThat(exercises.findById(source.getId()).orElseThrow().getAlternativeExerciseId()).isEqualTo(candidate.getId());

        assertThat(conversations.find(FIRST_USER)).isEmpty();
        editor.handle(FIRST_USER, user, "xed:open:" + source.getId());
        ExerciseEditState reopenedMenu = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        editor.handle(FIRST_USER, user, "xed:" + reopenedMenu.token() + ":alternative");
        ExerciseEditState field = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        editor.handle(FIRST_USER, user, "xed:" + field.token() + ":clear");
        assertThat(exercises.findById(source.getId()).orElseThrow().getAlternativeExerciseId()).isNull();
    }

    // Устаревший ответ и потеря роли не сохраняют видео. Корректная загрузка убирает прежний путь.
    @Test
    void editsVideoOnlyForAnAdminReplyToTheActivePrompt() {
        stubSuccessfulCatalogScreen();
        plannedDay();
        Exercise original = exercises.findByName(EXERCISE_NAME).orElseThrow();
        assertThat(exercises.editVideo(original, "videos/old.mp4", "old-id")).isOne();
        conversations.clear(FIRST_USER);
        TgUser user = addUser(FIRST_USER);
        user.setLocale(Locale.ENGLISH);
        String open = "xed:open:" + original.getId();
        editor.handle(FIRST_USER, user, open);
        assertThat(conversations.find(FIRST_USER)).isEmpty();

        user.setRole(UserRole.ADMIN);
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(ForceReply.class)))
                .thenReturn(new SentMessageInfo(50, null), new SentMessageInfo(51, null), new SentMessageInfo(52, null));
        editor.handle(FIRST_USER, user, open);
        ExerciseEditState firstMenu = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        editor.handle(FIRST_USER, user, "xed:" + firstMenu.token() + ":video");
        verify(telegram).editText(
                eq(FIRST_USER),
                eq(49),
                eq("🎥 Video\nCurrent value: Telegram video\nvideos/old.mp4"),
                any(InlineKeyboardMarkup.class)
        );
        verify(telegram).sendTextWithResult(eq(FIRST_USER), argThat(text -> text.contains("./videos/example.mp4")), any(ForceReply.class));
        ExerciseEditState firstPrompt = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        editor.handle(FIRST_USER, user, "xed:" + firstPrompt.token() + ":cancel");
        editor.handle(FIRST_USER, user, "xed:" + firstMenu.token() + ":video");
        ExerciseEditState secondMenu = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        assertThat(secondMenu.field()).isNull();
        editor.handle(FIRST_USER, user, "xed:" + secondMenu.token() + ":video");

        Message message = mock(Message.class);
        Message reply = mock(Message.class);
        Video video = mock(Video.class);
        when(message.replyToMessage()).thenReturn(reply);
        when(message.video()).thenReturn(video);
        when(video.fileId()).thenReturn("new-id");
        when(reply.messageId()).thenReturn(50);
        editor.handleInput(new MessageHandlerContext(FIRST_USER, FIRST_USER, message, null, Locale.ENGLISH, true, false));
        assertThat(exercises.findById(original.getId()).orElseThrow().getFileId()).isEqualTo("old-id");

        when(reply.messageId()).thenReturn(51);
        editor.handleInput(new MessageHandlerContext(FIRST_USER, FIRST_USER, message, null, Locale.ENGLISH, false, false));
        assertThat(conversations.find(FIRST_USER)).isEmpty();
        assertThat(exercises.findById(original.getId()).orElseThrow().getFileId()).isEqualTo("old-id");

        editor.handle(FIRST_USER, user, open);
        ExerciseEditState thirdMenu = conversations.find(FIRST_USER).orElseThrow().getExerciseEdit();
        editor.handle(FIRST_USER, user, "xed:" + thirdMenu.token() + ":video");
        when(reply.messageId()).thenReturn(52);
        editor.handleInput(new MessageHandlerContext(FIRST_USER, FIRST_USER, message, null, Locale.ENGLISH, true, false));
        Exercise changed = exercises.findById(original.getId()).orElseThrow();
        assertThat(changed.getVideoPath()).isNull();
        assertThat(changed.getFileId()).isEqualTo("new-id");
        assertThat(exercises.updateFileId(original, "old-cache")).isZero();

        // Отмена поля убирает запрос, а потеря роли и сохранение также закрывают редактор.
        assertThat(conversations.find(FIRST_USER)).isEmpty();
        verify(telegram, times(2)).deleteMessage(FIRST_USER, 49);
        verify(telegram).deleteMessage(FIRST_USER, 50);
        verify(telegram).deleteMessage(FIRST_USER, 51);
        verify(telegram).deleteMessage(FIRST_USER, 52);
    }

    // Два независимых изменения типов сохраняют остальные связи и не позволяют удалить последний тип.
    @Test
    void editsIndividualTypeLinks() {
        plannedDay();
        Exercise exercise = exercises.findByName(EXERCISE_NAME).orElseThrow();
        int id = exercise.getId();
        assertThat(exercises.removeType(id, TYPE_NAME)).isZero();
        ExerciseType another = new ExerciseType();
        another.setName("Another type");
        exerciseTypes.save(another);
        assertThat(exercises.addType(id, another.getName())).isOne();
        assertThat(exercises.addType(id, another.getName())).isZero();
        assertThat(exercises.removeType(id, TYPE_NAME)).isOne();
        assertThat(exercises.findById(id).orElseThrow().getTypes()).extracting(ExerciseType::getName).containsExactly(another.getName());
    }

    // Программа сохраняет проценты и коэффициенты двух циклов, включая отдых и первый день после него.
    @Test
    void createsProgramWithStoredLoadCoefficients() {
        TgUser creator = addAdmin(FIRST_USER);
        saveSelectionExercise("Pull-ups", "1");
        saveSelectionExercise("Push-ups", "2");
        saveSelectionExercise("Core", null);
        saveSelectionExercise("Legs", null);
        ConversationSession session = new ConversationSession();
        session.setChatTgId(GROUP_CHAT);
        session.setChatTitle("Training group");
        session.setDaysTotal(7);
        session.setStartDate(LocalDate.now(ZoneOffset.UTC).plusDays(1));
        session.setPostTime("09:00");
        session.setTimezone("UTC");
        session.setTypesPerDay(2);
        session.setRestDayFrequency(2);
        session.setDailyGrowthPercent(BigDecimal.TEN);
        session.setRestRollbackPercent(BigDecimal.valueOf(35));

        Program created = challengeAdmin.createProgram(session, creator.getTgId()).orElseThrow();
        Program saved = programs.findById(created.getId()).orElseThrow();
        assertThat(programAdmins.isOwner(saved.getId(), creator.getId())).isTrue();
        assertThat(saved.getDailyGrowthPercent()).isEqualByComparingTo("10");
        assertThat(saved.getRestRollbackPercent()).isEqualByComparingTo("35");
        // На третьем и шестом днях отдых вычитает 0,07. Следующая тренировка сохраняет этот коэффициент.
        List<String> expectedCoefficients = List.of("1", "1.1", "1.03", "1.03", "1.133", "1.063", "1.063");
        for (int i = 0; i < expectedCoefficients.size(); i++) {
            LocalDate date = saved.getStartDate().plusDays(i);
            ProgramDay day = days.findByProgram_IdAndDate(saved.getId(), date).orElseThrow();
            assertThat(day.getLoadCoefficient()).as("day %s", i + 1).isEqualByComparingTo(expectedCoefficients.get(i));
            assertThat(day.isReviewRequired()).isTrue();
        }
    }

    // Новый челлендж сохраняет уровень и три слота при полном каталоге.
    @Test
    void createsProgramWithSelectedDifficultyAndThreeExercises() {
        TgUser creator = addAdmin(FIRST_USER);
        ConversationSession session = conversations.start(FIRST_USER, ConversationStep.CREATE_CHALLENGE_AWAIT_DIFFICULTY);
        session.setChatTgId(GROUP_CHAT);
        session.setChatTitle("Training group");
        session.setDaysTotal(5);
        session.setStartDate(LocalDate.now(ZoneOffset.UTC).plusDays(1));
        session.setPostTime("09:00");
        session.setTimezone("UTC");
        session.setTypesPerDay(2);
        session.setRestDayFrequency(2);
        MessageHandlerContext invalidDifficulty = new MessageHandlerContext(FIRST_USER, FIRST_USER, null, "6", Locale.ENGLISH, true, false);
        messageHandlers.handle(session.getStep(), invalidDifficulty);
        assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_DIFFICULTY);
        MessageHandlerContext validDifficulty = new MessageHandlerContext(FIRST_USER, FIRST_USER, null, "5", Locale.ENGLISH, true, false);
        messageHandlers.handle(session.getStep(), validDifficulty);
        assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_TYPES_PER_DAY);
        assertThat(challengeSummary.build(session, Locale.ENGLISH)).contains("Difficulty: 5", "Exercises per day: 3");

        Exercise first = saveSelectionExercise("Pull-ups", "1");
        Exercise regular = saveSelectionExercise("Core", null);
        saveSelectionExercise("Legs", null);
        assertThat(challengeAdmin.createProgram(session, creator.getTgId())).isEmpty();
        assertThat(chats.findByTgChatId(GROUP_CHAT)).isEmpty();

        saveSelectionExercise("Push-ups", "2");
        Program program = challengeAdmin.createProgram(session, creator.getTgId()).orElseThrow();
        Program saved = programs.findById(program.getId()).orElseThrow();
        assertThat(saved.getDifficulty()).isEqualTo(5);
        assertThat(saved.getExercisesPerDay()).isEqualTo(3);
        ProgramDay day = days.findByProgram_IdAndDate(saved.getId(), saved.getStartDate()).orElseThrow();
        for (Exercise exercise : List.of(first, regular)) {
            DayExercise entry = new DayExercise();
            entry.setProgramDay(day);
            entry.setExercise(exercise);
            dayExercises.save(entry);
        }
        assertThat(dayExercises.findPriorExercises(saved.getId(), 1)).isEmpty();
        assertThat(dayExercises.findPriorExercises(saved.getId(), 4))
                .containsExactly(new PastExercise(1, first.getId()), new PastExercise(1, regular.getId()));
        conversations.clear(FIRST_USER);
    }

    // Мастер предлагает стандартные проценты, проверяет ввод и сохраняет подтверждённые настройки программы.
    @Test
    void createsProgramThroughAdminConversation() {
        TgUser creator = addAdmin(FIRST_USER);
        saveSelectionExercise("Pull-ups", "1");
        saveSelectionExercise("Push-ups", "2");
        saveSelectionExercise("Core", null);
        saveSelectionExercise("Legs", null);
        ConversationSession session = conversations.start(FIRST_USER, ConversationStep.CREATE_CHALLENGE_AWAIT_TIMEZONE);
        session.setChatTgId(GROUP_CHAT);
        session.setChatTitle("Training group");
        session.setDaysTotal(5);
        session.setStartDate(LocalDate.now(ZoneOffset.UTC).plusDays(1));
        session.setPostTime("09:00");

        submitAdminMessage(session, "UTC");
        assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_DIFFICULTY);
        ArgumentCaptor<Keyboard> keyboard = ArgumentCaptor.forClass(Keyboard.class);
        verify(telegram).sendText(eq(FIRST_USER), argThat(text -> text.startsWith("🚀 Program difficulty")), keyboard.capture());
        JsonArray rows = BotUtils.GSON.toJsonTree(keyboard.getValue()).getAsJsonObject().getAsJsonArray("keyboard");
        assertThat(rows.get(0).getAsJsonArray()).extracting(button -> button.getAsJsonObject().get("text").getAsString())
                .containsExactly("1", "2", "3", "4", "5");

        for (String invalid : List.of("0", "6")) {
            submitAdminMessage(session, invalid);
            assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_DIFFICULTY);
        }
        verify(telegram, times(2)).sendText(eq(FIRST_USER), eq("🚀 Program difficulty\n\nEnter a number from 1 to 5."), any(Keyboard.class));
        submitAdminMessage(session, "5");
        assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_TYPES_PER_DAY);
        submitAdminMessage(session, "2");
        submitAdminMessage(session, "0");
        assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_DAILY_GROWTH);
        verify(telegram).sendText(eq(FIRST_USER), argThat(text -> text.startsWith("🚀 Load increase")), keyboard.capture());
        rows = BotUtils.GSON.toJsonTree(keyboard.getValue()).getAsJsonObject().getAsJsonArray("keyboard");
        assertThat(rows.get(0).getAsJsonArray().get(0).getAsJsonObject().get("text").getAsString()).isEqualTo("5");

        // Ошибочный ввод не продвигает диалог и не позволяет подтвердить программу раньше времени.
        for (String invalid : List.of("-1", "100.01", "5.123", "5e0", "Create challenge")) {
            submitAdminMessage(session, invalid);
            assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_DAILY_GROWTH);
        }
        submitAdminMessage(session, "7,25");
        assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_REST_ROLLBACK);
        verify(telegram).sendText(eq(FIRST_USER), argThat(text -> text.startsWith("🚀 Load rollback")), keyboard.capture());
        rows = BotUtils.GSON.toJsonTree(keyboard.getValue()).getAsJsonObject().getAsJsonArray("keyboard");
        assertThat(rows.get(0).getAsJsonArray().get(0).getAsJsonObject().get("text").getAsString()).isEqualTo("50");
        submitAdminMessage(session, "101");
        assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_REST_ROLLBACK);
        submitAdminMessage(session, "62.50");
        assertThat(session.getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_CONFIRMATION);
        verify(telegram).sendText(
                eq(FIRST_USER),
                argThat(text -> text.startsWith("🚀 Check challenge parameters")
                        && text.contains("Difficulty: 5") && text.contains("Exercises per day: 3")
                        && text.contains("Increase per training day (%): 7.25") && text.contains("Rollback after a rest day (%): 62.5")),
                any(Keyboard.class)
        );
        submitAdminMessage(session, "Create challenge");

        assertThat(conversations.find(FIRST_USER)).isEmpty();
        assertThat(programs.findByStatusIn(List.of(ProgramStatus.SCHEDULED))).singleElement().satisfies(saved -> {
            assertThat(saved.getChat().getTgChatId()).isEqualTo(GROUP_CHAT);
            assertThat(saved.getDifficulty()).isEqualTo(5);
            assertThat(saved.getExercisesPerDay()).isEqualTo(3);
            assertThat(saved.getDailyGrowthPercent()).isEqualByComparingTo("7.25");
            assertThat(saved.getRestRollbackPercent()).isEqualByComparingTo("62.50");
            assertThat(programAdmins.isOwner(saved.getId(), creator.getId())).isTrue();
        });
    }

    private void submitAdminMessage(ConversationSession session, String text) {
        messageHandlers.handle(session.getStep(), new MessageHandlerContext(FIRST_USER, FIRST_USER, null, text, Locale.ENGLISH, true, false));
    }

    private Exercise saveSelectionExercise(String name, String group) {
        Exercise exercise = new Exercise();
        exercise.setName(name);
        exercise.setSelectionGroup(group);
        exercise.setBaseReps(10);
        return exercises.save(exercise);
    }

    private ProgramDay plannedDay() {
        Chat chat = new Chat();
        chat.setTgChatId(GROUP_CHAT);
        chats.save(chat);
        ExerciseType type = exerciseTypes.findByName(TYPE_NAME).orElseGet(() -> {
            ExerciseType newType = new ExerciseType();
            newType.setName(TYPE_NAME);
            return exerciseTypes.save(newType);
        });
        Exercise exercise = new Exercise();
        exercise.setName(EXERCISE_NAME);
        exercise.setSelectionGroup("1");
        exercise.setBaseReps(10);
        exercise.getTypes().add(type);
        exercises.save(exercise);
        Program program = new Program();
        program.setChat(chat);
        program.setStatus(ProgramStatus.SCHEDULED);
        program.setStartDate(LocalDate.now(ZoneOffset.UTC));
        program.setDaysTotal(2);
        program.setPostTime("00:00");
        program.setTimezone("UTC");
        program.setExercisesPerDay(1);
        programs.save(program);
        ProgramDay day = new ProgramDay();
        day.setProgram(program);
        day.setDayIndex(1);
        day.setDate(program.getStartDate());
        return days.save(day);
    }

    private TgUser addUser(long telegramId) {
        TgUser user = new TgUser();
        user.setTgId(telegramId);
        user.setLocaleCode("en");
        user.setMaxPullUps(6);
        user.setMaxPushUps(12);
        return users.save(user);
    }

    private TgUser addAdmin(long telegramId) {
        TgUser user = addUser(telegramId);
        user.setRole(UserRole.ADMIN);
        return users.save(user);
    }

    private String inviteToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void writeFirstAdminInvite(Path file, String token, Instant expiry) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        Files.writeString(file, expiry.getEpochSecond() + "\n" + HexFormat.of().formatHex(digest) + "\n");
    }

    private Message inviteMessage(long senderId, long chatId, com.pengrad.telegrambot.model.Chat.Type type, String token) {
        Message message = mock(Message.class);
        com.pengrad.telegrambot.model.User sender = mock(com.pengrad.telegrambot.model.User.class);
        com.pengrad.telegrambot.model.Chat chat = mock(com.pengrad.telegrambot.model.Chat.class);
        when(message.from()).thenReturn(sender);
        when(message.chat()).thenReturn(chat);
        when(message.text()).thenReturn("/start setup_" + token);
        when(sender.id()).thenReturn(senderId);
        when(chat.id()).thenReturn(chatId);
        when(chat.type()).thenReturn(type);
        return message;
    }

    private void addParticipant(ProgramDay day, TgUser user, boolean active) {
        ProgramParticipant participant = new ProgramParticipant();
        participant.setProgram(day.getProgram());
        participant.setUser(user);
        participant.setJoinedAt(LocalDateTime.now(ZoneOffset.UTC));
        participant.setActive(active);
        participants.save(participant);
    }

    private void stubSuccessfulCatalogScreen() {
        when(telegram.sendTextWithResult(eq(FIRST_USER), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(49, null));
        when(telegram.editText(eq(FIRST_USER), eq(49), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(true);
    }

    private void stubSuccessfulGroupMessages() {
        when(telegram.sendTextWithResult(anyLong(), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(31, null));
        when(telegram.sendAlbum(eq(GROUP_CHAT), anyList())).thenAnswer(invocation -> {
            List<AlbumVideo> videos = invocation.getArgument(1);
            List<SentAlbumVideo> sent = new ArrayList<>();
            for (AlbumVideo video : videos) {
                sent.add(new SentAlbumVideo(video.exercise(), new SentMessageInfo(12 + 2 * sent.size(), "telegram-file")));
            }
            return sent;
        });
        when(telegram.sendTextWithResult(eq(GROUP_CHAT), anyString(), any(Keyboard.class))).thenReturn(new SentMessageInfo(13, null));
    }

    private void assertPublished(ProgramDay day, Integer... messageIds) {
        assertThat(days.findById(day.getId()).orElseThrow().getStatus()).isEqualTo("published");
        assertThat(programs.findById(day.getProgram().getId()).orElseThrow().getStatus()).isEqualTo(ProgramStatus.ACTIVE);
        assertThat(dayMessages.findByProgramDay_IdOrderById(day.getId())).extracting(message -> message.getMessageId()).containsExactly(messageIds);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EnableConfigurationProperties({BotProperties.class, LocalizationProperties.class})
    @MapperScan("su.msk.nlx2.challengebot.repository")
    @Import({
            SqliteConfiguration.class, LocalizationConfig.class, BotMessages.class, DailyRunner.class, ExerciseSelector.class,
            RepsCalculator.class, ChallengeKeyboardFactory.class, ChallengeReviewKeyboard.class, ChallengeReviewService.class,
            DaySayingService.class, DailyAssignmentSender.class, PersonalDayCards.class, ExerciseReviewSender.class, MenuDialog.class,
            UserReminderService.class, UserService.class, CsvImporter.class,
            ExerciseFeedbackService.class, ExerciseAlternativeService.class, PersonalExerciseSender.class, ExerciseFeedbackKeyboard.class,
            ExerciseCatalogEditor.class, ExerciseEditorKeyboard.class, CatalogScreen.class, ConversationService.class, ChallengeAdminService.class,
            AdminKeyboardFactory.class, UserKeyboardFactory.class, ChallengeSummaryBuilder.class, MessageHandlerProvider.class,
            AdminAwaitTimezoneMessageHandler.class, AdminAwaitDifficultyMessageHandler.class, AdminAwaitTypesPerDayMessageHandler.class,
            AdminAwaitRestDayFrequencyMessageHandler.class, AdminAwaitDailyGrowthMessageHandler.class,
            AdminAwaitRestRollbackMessageHandler.class, AdminAwaitConfirmationMessageHandler.class
    })
    static class TestConfiguration {
    }
}
