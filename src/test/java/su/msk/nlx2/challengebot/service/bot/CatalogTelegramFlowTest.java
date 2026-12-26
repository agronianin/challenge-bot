package su.msk.nlx2.challengebot.service.bot;

import com.google.gson.JsonObject;
import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.ForceReply;
import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.model.request.ReplyKeyboardMarkup;
import com.pengrad.telegrambot.model.request.ReplyKeyboardRemove;
import com.pengrad.telegrambot.utility.BotUtils;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.AlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentAlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.model.type.ChallengeJoinStatus;
import su.msk.nlx2.challengebot.service.ChallengeParticipationService;
import su.msk.nlx2.challengebot.service.DailyRunner;
import su.msk.nlx2.challengebot.service.UserService;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.UserKeyboardFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Проходит путь от Telegram update до SQLite с реальной маршрутизацией и локализацией кнопок.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CatalogTelegramFlowTest {
    private static final int CATALOG_MESSAGE_ID = 2;
    private static final int EDITOR_MESSAGE_ID = 3;
    private static final int PROMPT_MESSAGE_ID = 4;
    private static final int VIDEO_MESSAGE_ID = 5;
    private static final String PULL_UPS_PROMPT = "⬆️ Максимум подтягиваний\n\nПрямо сейчас прыгни на ближайший турник и подтягивайся "
            + "обычным прямым хватом, пока не сможешь выжать больше ни одного раза. После этого напиши мне количество";
    private static final String PUSH_UPS_PROMPT = "💪 Максимум отжиманий\n\nПрямо сейчас прими упор лёжа и делай классические "
            + "отжимания от пола, пока не сможешь выжать больше ни одного раза. После этого напиши мне количество";

    @TempDir
    static Path databaseDirectory;

    @Autowired private UpdateHandler updates;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DailyRunner daily;
    @Autowired private UserService users;
    @Autowired private ChallengeParticipationService participation;
    @MockitoBean private TelegramBot bot;
    @MockitoBean private MessageSender sender;

    private InlineKeyboardMarkup keyboard;
    private int keyboardMessageId = CATALOG_MESSAGE_ID;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + databaseDirectory.resolve("catalog.sqlite"));
        registry.add("challenge.bot.token", () -> "");
    }

    // Администратор видит подсказку, получает ошибку для неверной формулы и сохраняет правильный шаблон.
    // Карточка обновляется, видео остаётся, запрос и принятый ответ удаляются.
    // Редактор можно снова открыть с карточки и выключить упражнение, после чего участник не сможет его открыть.
    @Test
    void browsesAndChangesAvailabilityThroughTelegramButtons() {
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups, role) VALUES (41, 5, 12, 'USER'), (42, 10, 20, 'ADMIN')");
        jdbc.update("INSERT INTO exercise(id, name, base_reps, file_id) VALUES (71, 'Тестовое движение', 8, 'catalog-video')");
        captureInlineKeyboard();
        when(sender.sendVideo(eq(41L), any(), anyString(), anyString())).thenReturn(new SentMessageInfo(6, "catalog-video"));
        when(sender.sendVideo(eq(42L), any(), anyString(), anyString())).thenReturn(new SentMessageInfo(VIDEO_MESSAGE_ID, "catalog-video"));
        doAnswer(call -> {
            keyboard = call.getArgument(2);
            keyboardMessageId = EDITOR_MESSAGE_ID;
            return new SentMessageInfo(EDITOR_MESSAGE_ID, null);
        }).when(sender).sendTextWithResult(eq(42L), anyString(), any(InlineKeyboardMarkup.class));
        when(sender.sendTextWithResult(eq(42L), anyString(), any(ForceReply.class))).thenReturn(new SentMessageInfo(PROMPT_MESSAGE_ID, null));

        start(41);
        click(41, button("📚 Каталог упражнений"));
        String oldCard = button("Тестовое движение");
        click(41, oldCard);
        assertThat(buttonLabels()).doesNotContain("✏️ Изменить", "🗑️ Удалить");

        start(42);
        click(42, button("📚 Каталог упражнений"));
        click(42, button("Тестовое движение"));
        String editCard = button("✏️ Изменить");
        // Кнопка открытия принадлежит карточке. Действия редактора принимаются только из редактора.
        click(42, editCard, EDITOR_MESSAGE_ID, 42, "private");
        verify(sender, never()).sendTextWithResult(eq(42L), anyString(), any(InlineKeyboardMarkup.class));
        click(42, editCard);
        assertThat(buttonLabels()).doesNotContain("🗑️ Удалить");
        String editComment = button("📝 Описание");
        click(42, editComment, CATALOG_MESSAGE_ID, 42, "private");
        verify(sender, never()).sendTextWithResult(eq(42L), anyString(), any(ForceReply.class));
        click(42, editComment);
        verify(sender).sendTextWithResult(eq(42L), contains("<code>#</code>"), any(ForceReply.class));
        verify(sender, times(2)).editText(eq(42L), eq(CATALOG_MESSAGE_ID), anyString(), any(InlineKeyboardMarkup.class));
        message(42, "[#/0] повторений", PROMPT_MESSAGE_ID);
        verify(sender).editText(eq(42L), eq(EDITOR_MESSAGE_ID), contains("Проверьте формулу"), any(InlineKeyboardMarkup.class));
        assertThat(jdbc.queryForObject("SELECT comment FROM exercise WHERE id = 71", String.class)).isNull();
        String template = "По # повторений, затем [2*#] повторений двумя ногами";
        message(42, template, PROMPT_MESSAGE_ID);
        assertThat(jdbc.queryForObject("SELECT comment FROM exercise WHERE id = 71", String.class)).isEqualTo(template);
        verify(sender).editText(eq(42L), eq(CATALOG_MESSAGE_ID), contains(template), any(InlineKeyboardMarkup.class));
        verify(sender).deleteMessage(42L, EDITOR_MESSAGE_ID);
        verify(sender).deleteMessage(42L, PROMPT_MESSAGE_ID);
        verify(sender).deleteMessage(42L, 1);
        verify(sender, times(3)).deleteMessage(eq(42L), anyInt());
        verify(sender).sendVideo(eq(42L), any(), anyString(), anyString());
        assertThat(keyboardMessageId).isEqualTo(CATALOG_MESSAGE_ID);

        click(42, button("✏️ Изменить"));
        click(42, callbackEnding(":enabled"));
        click(42, callbackEnding(":false"));
        assertThat(jdbc.queryForObject("SELECT enabled FROM exercise WHERE id = 71", Boolean.class)).isFalse();
        verify(sender, times(2)).sendTextWithResult(eq(42L), anyString(), any(InlineKeyboardMarkup.class));
        verify(sender).sendVideo(eq(42L), any(), anyString(), anyString());
        click(41, oldCard);
        assertThat(buttonLabels()).containsExactly("← К списку");
        click(41, button("← К списку"));
        assertThat(buttonLabels()).doesNotContain("Тестовое движение");
    }

    // Новый пользователь сохраняет два максимума по очереди и может отдельно изменить каждый из них.
    @Test
    void completesOnboardingAndEditsMaximaSeparately() {
        captureInlineKeyboard();
        start(43);
        verify(sender).sendText(eq(43L), eq(PULL_UPS_PROMPT), any(ReplyKeyboardMarkup.class));
        message(43, "6");
        verify(sender).sendText(eq(43L), eq(PUSH_UPS_PROMPT), any(ReplyKeyboardMarkup.class));
        message(43, "2147483648");
        assertThat(users.getRequiredByTgId(43L).getMaxPushUps()).isNull();
        message(43, "0");
        assertThat(buttonLabels()).contains("⬆️ Макс. подтягивания", "💪 Макс. отжимания");
        assertMaxima(43L, 6, 0);

        click(43, button("💪 Макс. отжимания"));
        message(43, "18");
        assertMaxima(43L, 6, 18);
        click(43, button("⬆️ Макс. подтягивания"));
        message(43, "8");
        assertMaxima(43L, 8, 18);
    }

    // Пользователь с сохранёнными подтягиваниями видит только запрос отжиманий и может отложить его без потери данных.
    @Test
    void resumesLegacyOnboardingAfterCancelAndRequiresBothMaximaForJoin() {
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups) VALUES (44, 9)");
        captureInlineKeyboard();
        TgUser legacy = users.getRequiredByTgId(44L);
        assertThat(participation.join(legacy, 99).status()).isEqualTo(ChallengeJoinStatus.SETUP_REQUIRED);

        start(44);
        verify(sender).sendText(eq(44L), eq(PUSH_UPS_PROMPT), any(ReplyKeyboardMarkup.class));
        verify(sender, never()).sendText(eq(44L), eq(PULL_UPS_PROMPT), any(ReplyKeyboardMarkup.class));
        message(44, "/cancel");
        verify(sender).sendText(eq(44L), anyString(), any(ReplyKeyboardRemove.class));
        assertMaxima(44L, 9, null);

        message(44, "15");
        assertMaxima(44L, 9, null);
        message(44, "15");
        assertMaxima(44L, 9, 15);
        assertThat(participation.join(legacy, 99).status()).isEqualTo(ChallengeJoinStatus.PROGRAM_NOT_FOUND);
    }

    // В личке замена действует в текущем задании. В следующий день бот снова выдаёт оригинал с его коэффициентом.
    @Test
    void offersAndRatesAnEasierExerciseInTheParticipantsPrivateChat() {
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        jdbc.update("INSERT INTO tg_user (id, tg_id, max_pull_ups, max_push_ups) VALUES (73, 73, 6, 12)");
        jdbc.update("INSERT INTO exercise (id, name, selection_group, base_reps) VALUES (74, 'Подтягивания', '1', 10)");
        jdbc.update("INSERT INTO chat (tg_chat_id) VALUES (-75)");
        jdbc.update("""
                INSERT INTO program (id, chat_tg_id, days_total, start_date, post_time, timezone, status)
                VALUES (75, -75, 2, ?, '08:00', 'UTC', 'ACTIVE')
                """, today);
        jdbc.update("INSERT INTO program_day (id, program_id, day_index, date, status) VALUES (76, 75, 1, ?, 'published')", today);
        jdbc.update("INSERT INTO program_participant (program_id, user_id, joined_at, active) VALUES (75, 73, CURRENT_TIMESTAMP, 1)");
        jdbc.update("INSERT INTO day_exercise (id, program_day_id, exercise_id, reps) VALUES (77, 76, 74, 10)");
        jdbc.update("INSERT INTO exercise_preference (user_id, exercise_id, multiplier) VALUES (73, 74, 1.5)");
        TgUser participant = users.getRequiredByTgId(73L);
        Locale locale = Locale.forLanguageTag("ru");
        captureInlineKeyboard();
        doAnswer(call -> {
            keyboard = call.getArgument(4);
            keyboardMessageId = VIDEO_MESSAGE_ID;
            return new SentMessageInfo(VIDEO_MESSAGE_ID, "replacement");
        }).when(sender).sendVideo(eq(73L), any(), anyString(), anyString(), any(InlineKeyboardMarkup.class));

        assertThat(daily.sendCurrentPublishedDayToUser(75, participant, locale)).isTrue();
        verify(sender).sendTextWithResult(eq(73L), contains("<b>Подтягивания</b>\nКоличество: 9 раз"), any(InlineKeyboardMarkup.class));
        click(73, button("Оценить · Подтягивания"));
        assertThat(buttonLabels()).containsExactly("Очень легко", "Легко", "В самый раз", "Тяжело", "Очень тяжело", "← К заданию");
        String initialRating = button("Очень тяжело");
        // В группе те же данные кнопки не должны даже открыть личное уточнение.
        click(73, initialRating, -75, "supergroup");
        verify(sender, never()).sendText(eq(73L), eq("Получилось хотя бы раз?"), any(InlineKeyboardMarkup.class));

        click(73, initialRating);
        assertThat(buttonLabels()).containsExactly("Да", "Нет", "← К заданию");
        click(73, button("Нет"));
        assertThat(buttonLabels()).containsExactly("Попробовать: Подтягивания с опорой ногами (стартовая замена)", "Пропустить");
        click(73, buttons().getFirst().callbackData());
        assertThat(buttonLabels()).containsExactly("Очень легко", "Легко", "В самый раз", "Тяжело", "Очень тяжело");
        String replacementRating = button("Очень легко");
        click(73, replacementRating);
        click(73, replacementRating);
        assertThat(daily.sendCurrentPublishedDayToUser(75, participant, locale)).isTrue();
        verify(sender).sendTextWithResult(
                eq(73L),
                contains("Более лёгкий вариант\n<b>Подтягивания с опорой ногами"),
                any(InlineKeyboardMarkup.class)
        );
        assertThat(buttonLabels()).noneMatch(label -> label.startsWith("Оценить"));

        // Переносим первый опубликованный день в прошлое, сохраняя выданное упражнение и отзыв.
        jdbc.update("UPDATE program_day SET date = date(?, '-1 day') WHERE id = 76", today);
        jdbc.update("INSERT INTO program_day (id, program_id, day_index, date, status) VALUES (78, 75, 2, ?, 'published')", today);
        jdbc.update("INSERT INTO day_exercise (id, program_day_id, exercise_id, reps) VALUES (79, 78, 74, 10)");
        assertThat(daily.sendCurrentPublishedDayToUser(75, participant, locale)).isTrue();
        verify(sender).sendTextWithResult(eq(73L), contains("<b>Подтягивания</b>\nКоличество: 14 раз"), any(InlineKeyboardMarkup.class));
        click(73, button("Оценить · Подтягивания"));
        assertThat(buttonLabels()).containsExactly("Очень легко", "Легко", "В самый раз", "Тяжело", "Очень тяжело", "← К заданию");
        click(73, button("Очень тяжело"));
        click(73, button("Нет"));
        click(73, buttons().getFirst().callbackData());
        verify(sender).sendVideo(
                eq(73L),
                any(),
                contains("Количество: 4"),
                contains("Количество: 4"),
                any(InlineKeyboardMarkup.class)
        );
        assertThat(jdbc.queryForObject("""
                SELECT multiplier FROM exercise_preference WHERE user_id = 73 AND exercise_id <> 74
                """, String.class)).isEqualTo("1.25");
    }

    // У обычного упражнения и его замены нет календарного прироста даже в первом слоте. Хештег остаётся частью текста.
    @Test
    void keepsAdditionalExerciseAndAlternativeLoadIndependentOfTheTrainingDay() {
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        jdbc.update("INSERT INTO tg_user (id, tg_id, max_pull_ups, max_push_ups) VALUES (84, 84, 6, 12)");
        jdbc.update("""
                INSERT INTO exercise (id, name, base_reps, difficulty, comment) VALUES (85, 'Простое движение', 80, 1, '# повторений')
                """);
        jdbc.update("""
                INSERT INTO exercise (id, name, base_reps, difficulty, alternative_exercise_id, reps_unit, comment)
                VALUES (86, 'Основное движение', 100, 3, 85, 'SEC', 'По # секунд, затем ещё [2*#] секунд. Угол < 90°. #техника')
                """);
        jdbc.update("INSERT INTO exercise_type_link (exercise_id, type_name) VALUES (85, 'пресс'), (86, 'пресс')");
        jdbc.update("INSERT INTO chat (tg_chat_id) VALUES (-87)");
        jdbc.update("""
                INSERT INTO program (id, chat_tg_id, days_total, start_date, post_time, timezone, status, rest_day_frequency)
                VALUES (87, -87, 6, date(?, '-3 day'), '08:00', 'UTC', 'ACTIVE', 4)
                """, today);
        jdbc.update("""
                INSERT INTO program_day (id, program_id, day_index, date, status, load_coefficient)
                VALUES (88, 87, 4, ?, 'published', '1.157625')
                """, today);
        jdbc.update("INSERT INTO program_participant (program_id, user_id, joined_at, active) VALUES (87, 84, CURRENT_TIMESTAMP, 1)");
        jdbc.update("INSERT INTO day_exercise (id, program_day_id, exercise_id, reps) VALUES (89, 88, 86, 0)");
        TgUser participant = users.getRequiredByTgId(84L);
        Locale locale = Locale.forLanguageTag("ru");
        captureInlineKeyboard();
        doAnswer(call -> {
            keyboard = call.getArgument(4);
            keyboardMessageId = VIDEO_MESSAGE_ID;
            return new SentMessageInfo(VIDEO_MESSAGE_ID, "replacement");
        }).when(sender).sendVideo(eq(84L), any(), anyString(), anyString(), any(InlineKeyboardMarkup.class));

        assertThat(daily.sendCurrentPublishedDayToUser(87, participant, locale)).isTrue();
        String caption = "<b>Основное движение</b>\nПо 100 секунд, затем ещё 200 секунд. Угол &lt; 90°. #техника";
        verify(sender).sendTextWithResult(eq(84L), contains(caption), any(InlineKeyboardMarkup.class));

        jdbc.update("UPDATE program_day SET date = date(?, '-2 day') WHERE id = 88", today);
        jdbc.update("""
                INSERT INTO program_day (id, program_id, day_index, date, status, load_coefficient)
                VALUES (90, 87, 6, ?, 'published', '1.057625')
                """, today);
        jdbc.update("INSERT INTO day_exercise (id, program_day_id, exercise_id, reps) VALUES (91, 90, 86, 0)");
        assertThat(daily.sendCurrentPublishedDayToUser(87, participant, locale)).isTrue();
        verify(sender, times(2)).sendTextWithResult(eq(84L), contains(caption), any(InlineKeyboardMarkup.class));
        click(84, button("Оценить · Основное движение"));
        click(84, button("Очень тяжело"));
        click(84, button("Нет"));
        click(84, button("Попробовать: Простое движение"));
        verify(sender).sendVideo(eq(84L), any(), contains("80 повторений"), contains("80 повторений"), any(InlineKeyboardMarkup.class));
    }

    // Администратор читает описания групп, подтверждает назначение и очистку, а служебные группы доступны только для просмотра.
    @Test
    void showsExerciseGroupOptionsAndSavesSelectableGroups() {
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups, role) VALUES (12597, 5, 12, 'ADMIN')");
        jdbc.update("INSERT INTO exercise(id, name, base_reps, selection_group) VALUES (12573, 'Движение с группой', 8, '2')");
        captureExerciseEditor(12597L);
        start(12597);
        click(12597, button("📚 Каталог упражнений"));
        click(12597, button("Движение с группой"));
        click(12597, button("✏️ Изменить"));
        click(12597, button("🗂️ Группа основного упражнения"));
        assertThat(buttonLabels()).containsExactly(
                "⬆️ 1 · Основные подтягивания",
                "💪 2 · Основные отжимания",
                "🧩 Без группы · Дополнительное упражнение",
                "🔁 Облегчённая замена подтягиваний",
                "🔁 Облегчённая замена отжиманий",
                "Отмена"
        );
        assertThat(buttons()).allMatch(button -> button.callbackData().length() <= 64);
        click(12597, button("🔁 Облегчённая замена подтягиваний"));
        verify(sender).editText(eq(12597L), eq(EDITOR_MESSAGE_ID), contains("feedback_pull_up"), any(InlineKeyboardMarkup.class));
        assertThat(buttonLabels()).containsExactly("← К вариантам группы");
        String back = button("← К вариантам группы");
        click(12597, back.replace(":group-back", ":set-feedback_pull_up"));
        assertThat(jdbc.queryForObject("SELECT selection_group FROM exercise WHERE id = 12573", String.class)).isEqualTo("2");
        click(12597, back);
        click(12597, button("🔁 Облегчённая замена отжиманий"));
        verify(sender).editText(eq(12597L), eq(EDITOR_MESSAGE_ID), contains("feedback_push_up"), any(InlineKeyboardMarkup.class));
        assertThat(buttonLabels()).containsExactly("← К вариантам группы");
        click(12597, button("← К вариантам группы"));
        click(12597, button("⬆️ 1 · Основные подтягивания"));
        verify(sender).editText(eq(12597L), eq(EDITOR_MESSAGE_ID), contains("для первого места"), any(InlineKeyboardMarkup.class));
        assertThat(jdbc.queryForObject("SELECT selection_group FROM exercise WHERE id = 12573", String.class)).isEqualTo("2");
        click(12597, button("Выбрать"));
        assertThat(jdbc.queryForObject("SELECT selection_group FROM exercise WHERE id = 12573", String.class)).isEqualTo("1");

        click(12597, button("✏️ Изменить"));
        click(12597, button("🗂️ Группа основного упражнения"));
        click(12597, button("🧩 Без группы · Дополнительное упражнение"));
        click(12597, button("Выбрать"));
        assertThat(jdbc.queryForObject("SELECT selection_group FROM exercise WHERE id = 12573", String.class)).isNull();
        verify(sender, never()).sendTextWithResult(eq(12597L), anyString(), any(ForceReply.class));
    }

    // Удаление открывается с карточки рядом с редактированием. Отмена сохраняет карточку, а устаревшее подтверждение не действует.
    @Test
    void deletesExerciseOnlyAfterCurrentConfirmation() {
        int admin = 12601;
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups, role) VALUES (?, 5, 12, 'ADMIN')", admin);
        jdbc.update("INSERT INTO exercise(id, name, base_reps, file_id) VALUES (12601, '0 Движение для удаления', 8, 'delete-video')");
        jdbc.update("INSERT INTO exercise_type_link(exercise_id, type_name) VALUES (12601, 'спина')");
        captureExerciseEditor(admin);
        when(sender.sendVideo(eq((long) admin), any(), anyString(), anyString())).thenReturn(new SentMessageInfo(VIDEO_MESSAGE_ID, "delete-video"));
        start(admin);
        click(admin, button("📚 Каталог упражнений"));
        click(admin, button("0 Движение для удаления"));
        assertThat(keyboard.inlineKeyboard()[0]).extracting(InlineKeyboardButton::text).containsExactly("✏️ Изменить", "🗑️ Удалить");
        String deleteFromCard = button("🗑️ Удалить");
        click(admin, deleteFromCard);
        String oldConfirm = button("Подтвердить удаление");
        click(admin, button("Отмена"));
        verify(sender, never()).deleteMessage(admin, VIDEO_MESSAGE_ID);
        click(admin, deleteFromCard, CATALOG_MESSAGE_ID, admin, "private");
        click(admin, oldConfirm);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM exercise WHERE id = 12601", Integer.class)).isEqualTo(1);

        click(admin, button("Подтвердить удаление"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM exercise WHERE id = 12601", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM exercise_type_link WHERE exercise_id = 12601", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM exercise_type WHERE name = 'спина'", Integer.class)).isEqualTo(1);
        assertThat(keyboardMessageId).isEqualTo(CATALOG_MESSAGE_ID);
        assertThat(buttonLabels()).doesNotContain("0 Движение для удаления", "✏️ Изменить");
        verify(sender, times(2)).deleteMessage(admin, EDITOR_MESSAGE_ID);
        verify(sender).deleteMessage(admin, VIDEO_MESSAGE_ID);
    }

    // Если упражнение назначено на тренировку, подтверждение оставляет задание, упражнение и его тип в SQLite.
    @Test
    void keepsExerciseReferencedByTrainingAssignment() {
        int admin = 12602;
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups, role) VALUES (?, 5, 12, 'ADMIN')", admin);
        jdbc.update("INSERT INTO exercise(id, name, base_reps) VALUES (12602, '0 Назначенное движение', 8)");
        jdbc.update("INSERT INTO exercise_type_link(exercise_id, type_name) VALUES (12602, 'спина')");
        jdbc.update("INSERT INTO chat(tg_chat_id) VALUES (-12602)");
        jdbc.update("""
                INSERT INTO program(id, chat_tg_id, days_total, start_date, post_time, timezone, status)
                VALUES (12602, -12602, 1, '2026-01-01', '12:00', 'UTC', 'PAUSED')
                """);
        jdbc.update("INSERT INTO program_day(id, program_id, day_index, date) VALUES (12602, 12602, 1, '2026-01-01')");
        jdbc.update("INSERT INTO day_exercise(program_day_id, exercise_id, reps) VALUES (12602, 12602, 8)");
        captureExerciseEditor(admin);
        start(admin);
        click(admin, button("📚 Каталог упражнений"));
        click(admin, button("0 Назначенное движение"));
        click(admin, button("🗑️ Удалить"));
        click(admin, button("Подтвердить удаление"));

        verify(sender).editText(eq((long) admin), eq(EDITOR_MESSAGE_ID), contains("Упражнение связано с заданиями"), any(InlineKeyboardMarkup.class));
        assertThat(buttonLabels()).contains("🔘 Участие в подборе");
        assertThat(jdbc.queryForObject("SELECT enabled FROM exercise WHERE id = 12602", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT type_name FROM exercise_type_link WHERE exercise_id = 12602", String.class)).isEqualTo("спина");
        assertThat(jdbc.queryForObject("SELECT reps FROM day_exercise WHERE exercise_id = 12602", Integer.class)).isEqualTo(8);
    }

    // Участник совмещает поиск и фильтр, возвращается из карточки и выходит из режима ввода через главное меню.
    @Test
    void searchesExerciseNamesWithinMuscleGroups() {
        int user = 12603;
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups, role) VALUES (?, 5, 12, 'USER')", user);
        jdbc.update("INSERT INTO exercise_type(name) VALUES ('0 Учебная группа А'), ('0 Учебная группа Б')");
        jdbc.update("""
                INSERT INTO exercise(id, name, base_reps, enabled) VALUES
                    (12603, 'Ярус — тяга А', 8, 1), (12604, 'Ярус — тяга Б', 8, 1),
                    (12605, 'Ярус — жим', 8, 1), (12606, 'Ярус — скрытая тяга', 8, 0)
                """);
        jdbc.update("""
                INSERT INTO exercise_type_link(exercise_id, type_name) VALUES
                    (12603, '0 Учебная группа А'), (12604, '0 Учебная группа Б'),
                    (12605, '0 Учебная группа А'), (12606, '0 Учебная группа А')
                """);
        captureInlineKeyboard();
        start(user);
        click(user, button("📚 Каталог упражнений"));
        click(user, button("🔎 По названию"));
        message(user, 31, "  ТЯГ  ", null);
        assertThat(buttonLabels()).contains("Ярус — тяга А", "Ярус — тяга Б").noneMatch(label -> label.contains("скрытая тяга"));
        assertThat(buttonLabels()).doesNotContain("Ярус — жим");
        verify(sender).deleteMessage(user, 31);

        click(user, button("🏷️ По мышечной группе"));
        click(user, button("0 Учебная группа А"));
        assertThat(buttonLabels()).contains("Ярус — тяга А").doesNotContain("Ярус — тяга Б", "Ярус — жим");
        click(user, button("Ярус — тяга А"));
        click(user, button("← К списку"));
        assertThat(buttonLabels()).contains("Ярус — тяга А", "✕ Сбросить поиск").doesNotContain("Ярус — тяга Б", "Ярус — жим");

        click(user, button("🔎 По названию"));
        message(user, "тяга Б");
        verify(sender).editText(eq((long) user), eq(CATALOG_MESSAGE_ID), contains("по запросу не найдены"), any(InlineKeyboardMarkup.class));
        click(user, button("✕ Сбросить поиск"));
        assertThat(buttonLabels()).contains("Ярус — тяга А", "Ярус — жим").doesNotContain("Ярус — тяга Б", "✕ Сбросить поиск");

        String mainMenu = button("🏠 Главное меню");
        click(user, button("🔎 По названию"));
        // Ранее показанная кнопка меню может прийти, когда каталог уже ожидает текст поиска.
        click(user, mainMenu);
        message(user, "тяга");
        assertThat(buttonLabels()).contains("📚 Каталог упражнений").doesNotContain("✕ Сбросить поиск");
    }

    // Владелец принимает старый челлендж и назначает соадминистратора через выбор Telegram.
    // Ответ от другого запроса и обычный пользователь не меняют права.
    @Test
    void appointsChallengeAdminThroughTheScopedUserPicker() {
        int owner = 12801;
        int colleague = 12802;
        int participant = 12803;
        jdbc.update("""
                INSERT INTO tg_user(id, tg_id, max_pull_ups, max_push_ups, role) VALUES
                    (12801, 12801, 5, 12, 'ADMIN'), (12802, 12802, 8, 15, 'ADMIN'), (12803, 12803, 5, 9, 'USER')
                """);
        jdbc.update("INSERT INTO chat(tg_chat_id, title) VALUES (-12810, 'Старый челлендж'), (-12811, 'Чужой челлендж')");
        jdbc.update("""
                INSERT INTO program(id, chat_tg_id, days_total, start_date, post_time, timezone, status) VALUES
                    (12810, -12810, 1, '2026-01-01', '12:00', 'UTC', 'PAUSED'),
                    (12811, -12811, 1, '2026-01-01', '12:00', 'UTC', 'PAUSED')
                """);
        jdbc.update("INSERT INTO program_admin(program_id, user_id, is_owner) VALUES (12811, 12802, 1)");
        captureInlineKeyboard();
        start(owner);
        click(owner, UserKeyboardFactory.USER_MENU_OPEN_ADMIN_SECTION_CALLBACK);
        click(owner, AdminKeyboardFactory.ADMIN_MENU_MANAGE_CHALLENGES_CALLBACK);
        assertThat(buttons()).noneMatch(button -> button.callbackData().endsWith(":12811"));
        click(owner, callbackEnding(":adopt:12810"));
        assertThat(jdbc.queryForObject("SELECT user_id FROM program_admin WHERE program_id = 12810 AND is_owner = 1", Integer.class))
                .isEqualTo(owner);

        click(owner, callbackEnding(":appoint:12810"));
        shareUser(owner, -12811, colleague);
        shareUser(owner, -12810, participant);
        assertThat(jdbc.queryForList("SELECT user_id FROM program_admin WHERE program_id = 12810 ORDER BY user_id", Integer.class))
                .containsExactly(owner);
        assertThat(users.getRequiredByTgId((long) participant).isAdmin()).isFalse();

        shareUser(owner, -12810, colleague);
        assertThat(jdbc.queryForList("SELECT user_id FROM program_admin WHERE program_id = 12810 ORDER BY user_id", Integer.class))
                .containsExactly(owner, colleague);
        start(colleague);
        click(colleague, UserKeyboardFactory.USER_MENU_OPEN_ADMIN_SECTION_CALLBACK);
        click(colleague, AdminKeyboardFactory.ADMIN_MENU_MANAGE_CHALLENGES_CALLBACK);
        assertThat(buttons()).anyMatch(button -> button.callbackData().equals("challenge_delete:12810"))
                .noneMatch(button -> button.callbackData().equals("challenge_admin:appoint:12810"));
    }

    private void assertMaxima(long tgId, Integer pullUps, Integer pushUps) {
        TgUser user = users.getRequiredByTgId(tgId);
        assertThat(user.getMaxPullUps()).isEqualTo(pullUps);
        assertThat(user.getMaxPushUps()).isEqualTo(pushUps);
    }

    // В личке один администратор подтверждает, а второй меняет упражнение и подтверждает новую версию.
    // Кнопки из группы, от чужого администратора и из прежнего предпросмотра состояние не меняют.
    @Test
    @Sql(statements = {
            "DELETE FROM day_exercise WHERE id = 12914",
            "DELETE FROM program_day WHERE id = 12911",
            "DELETE FROM program WHERE id = 12910",
            "DELETE FROM exercise WHERE id IN (12912, 12913)",
            "DELETE FROM chat WHERE tg_chat_id = -12910",
            "DELETE FROM tg_user WHERE id IN (12901, 12902, 12903)"
    }, executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void reviewsAnExerciseThroughThePrivateTelegramButtons() {
        int owner = 12901;
        int colleague = 12902;
        int outsider = 12903;
        jdbc.update("""
                INSERT INTO tg_user (id, tg_id, max_pull_ups, max_push_ups, role) VALUES
                    (12901, 12901, 5, 12, 'ADMIN'), (12902, 12902, 8, 15, 'ADMIN'), (12903, 12903, 2, 4, 'ADMIN')
                """);
        jdbc.update("INSERT INTO chat(tg_chat_id, title) VALUES (-12910, 'Проверка задания')");
        jdbc.update("""
                INSERT INTO program (id, chat_tg_id, days_total, start_date, post_time, timezone, status)
                VALUES (12910, -12910, 1, '2099-01-01', '12:00', 'UTC', 'SCHEDULED')
                """);
        jdbc.update("INSERT INTO program_admin (program_id, user_id, is_owner) VALUES (12910, 12901, 1), (12910, 12902, 0)");
        jdbc.update("""
                INSERT INTO program_day (id, program_id, day_index, date, review_required) VALUES (12911, 12910, 1, '2099-01-01', 1)
                """);
        jdbc.update("INSERT INTO exercise (id, name, base_reps) VALUES (12912, 'Движение дня', 8), (12913, 'Движение на замену', 12)");
        jdbc.update("INSERT INTO day_exercise (id, program_day_id, exercise_id, reps) VALUES (12914, 12911, 12912, 0)");
        captureReviewMessages();
        daily.refreshExercisePreviews(12911);
        String approve = button("Подтвердить");
        click(owner, approve, -12910, "supergroup");
        click(outsider, approve);
        click(owner, approve, 99, owner, "private");
        assertThat(jdbc.queryForObject("SELECT review_approved FROM day_exercise WHERE id = 12914", Boolean.class)).isFalse();

        // Кнопка меняет сразу и упражнения, и фразу. После этого остаётся возможность исправить любое место.
        click(owner, approve);
        assertThat(jdbc.queryForObject("SELECT review_approved FROM day_exercise WHERE id = 12914", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT approved FROM program_day_saying WHERE program_day_id = 12911", Boolean.class)).isTrue();
        assertThat(buttonLabels()).containsExactly("✏️ Изменить №1 · Движение дня");
        String edit = button("✏️ Изменить №1 · Движение дня");

        // Пока первый администратор вводит описание, второй меняет само упражнение через временную карточку.
        click(owner, edit);
        String oldCommentButton = button("📝 Описание");
        click(owner, oldCommentButton);
        click(colleague, edit, CATALOG_MESSAGE_ID, colleague, "private");
        click(colleague, button("Заменить упражнение"));
        click(colleague, button("← К карточке"));
        assertThat(buttonLabels()).contains("Заменить упражнение", "📝 Описание", "← К сводке дня");
        click(colleague, button("Заменить упражнение"));
        click(colleague, button("Движение на замену"));
        verify(sender).editText(eq((long) owner), eq(CATALOG_MESSAGE_ID), contains("Движение на замену"), any(InlineKeyboardMarkup.class));
        verify(sender).editText(eq((long) colleague), eq(CATALOG_MESSAGE_ID), contains("Движение на замену"), any(InlineKeyboardMarkup.class));
        verify(sender).deleteMessage(owner, PROMPT_MESSAGE_ID);
        verify(sender).deleteMessage(owner, EDITOR_MESSAGE_ID);
        verify(sender).deleteMessage(colleague, EDITOR_MESSAGE_ID);
        assertThat(buttonLabels()).containsExactly("Подтвердить", "✏️ Изменить №1 · Движение на замену");
        String approveReplacement = button("Подтвердить");

        // Запоздалые кнопки прежнего редактора и прежней сводки не затрагивают нового решения.
        click(owner, oldCommentButton, EDITOR_MESSAGE_ID, owner, "private");
        verify(sender).sendTextWithResult(eq((long) owner), anyString(), any(ForceReply.class));
        assertThat(jdbc.queryForObject("SELECT exercise_id FROM day_exercise WHERE id = 12914", Integer.class)).isEqualTo(12913);
        click(owner, approve, CATALOG_MESSAGE_ID, owner, "private");
        verify(sender, never()).clearInlineKeyboard(owner, CATALOG_MESSAGE_ID);
        assertThat(jdbc.queryForObject("SELECT review_approved FROM day_exercise WHERE id = 12914", Boolean.class)).isFalse();
        click(colleague, approveReplacement, CATALOG_MESSAGE_ID, colleague, "private");
        assertThat(jdbc.queryForObject("SELECT review_approved FROM day_exercise WHERE id = 12914", Boolean.class)).isTrue();
        assertThat(buttonLabels()).doesNotContain("Подтвердить");
    }

    // Коэффициент и шаблон видны только в открытой для правки карточке. После сохранения все три упражнения
    // остаются в одном сообщении, а подпись первого видео и сводка пересчитываются отдельно для каждого администратора.
    @Test
    @Sql(statements = {
            "DELETE FROM day_exercise WHERE id IN (14105, 14106, 14110, 14111)",
            "DELETE FROM program_day WHERE id IN (14103, 14104)",
            "DELETE FROM program WHERE id = 14100",
            "DELETE FROM chat WHERE tg_chat_id = -14100",
            "DELETE FROM exercise WHERE id IN (14107, 14108, 14109)",
            "DELETE FROM tg_user WHERE id IN (14101, 14102)"
    }, executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void editsApprovedExerciseFromPreviewAndRefreshesBothAdministrators() {
        int owner = 14101;
        int colleague = 14102;
        jdbc.update("""
                INSERT INTO tg_user (id, tg_id, max_pull_ups, max_push_ups, role) VALUES
                    (14101, 14101, 20, 40, 'ADMIN'), (14102, 14102, 10, 25, 'ADMIN')
                """);
        jdbc.update("INSERT INTO chat(tg_chat_id, title) VALUES (-14100, 'Пример')");
        jdbc.update("""
                INSERT INTO program (id, chat_tg_id, days_total, start_date, post_time, timezone, status)
                VALUES (14100, -14100, 2, '2099-01-01', '12:00', 'UTC', 'ACTIVE')
                """);
        jdbc.update("INSERT INTO program_admin (program_id, user_id, is_owner) VALUES (14100, 14101, 1), (14100, 14102, 0)");
        jdbc.update("""
                INSERT INTO program_day (id, program_id, day_index, date, status, review_required) VALUES
                    (14103, 14100, 1, '2099-01-01', 'published', 1), (14104, 14100, 2, '2099-01-02', 'planned', 1)
                """);
        jdbc.update("""
                INSERT INTO exercise (id, name, selection_group, base_reps, comment, file_id) VALUES
                    (14107, 'Хват <А>', '1', 5, 'Сделай # раз', 'fixture-1'),
                    (14108, 'Шаг', NULL, 8, 'Всего [2*#] шагов', 'fixture-2'), (14109, 'Баланс', NULL, 3, NULL, NULL)
                """);
        jdbc.update("""
                INSERT INTO day_exercise (id, program_day_id, exercise_id, reps, review_approved) VALUES
                    (14105, 14103, 14107, 0, 1), (14106, 14104, 14107, 0, 1), (14110, 14104, 14108, 0, 1), (14111, 14104, 14109, 0, 1)
                """);
        // Старая версия уже отправила раздельные карточки. Решения по упражнениям переносим без повторного сброса.
        jdbc.update("INSERT INTO day_exercise_preview (day_exercise_id, user_id, review_revision, message_id) VALUES (14106, 14101, 0, 71)");
        captureReviewMessages();
        // Первая попытка убрать сообщение V8 не удалась. Повторяем только очистку, сводку при этом не дублируем.
        when(sender.deleteMessage(owner, 71)).thenReturn(false, true);
        when(sender.sendVideo(eq((long) owner), any(), anyString(), anyString())).thenAnswer(call -> {
            Exercise selected = call.getArgument(1);
            return new SentMessageInfo(VIDEO_MESSAGE_ID, selected.getFileId());
        });
        when(sender.sendAlbum(anyLong(), anyList())).thenAnswer(call -> {
            List<AlbumVideo> videos = call.getArgument(1);
            return List.of(
                    new SentAlbumVideo(videos.get(0).exercise(), new SentMessageInfo(51, "fixture-1")),
                    new SentAlbumVideo(videos.get(1).exercise(), new SentMessageInfo(52, "fixture-2"))
            );
        });
        when(sender.editCaption(anyLong(), anyInt(), anyString(), isNull())).thenReturn(true);
        daily.refreshExercisePreviews(14104);
        daily.refreshExercisePreviews(14104);
        verify(sender, times(2)).deleteMessage(owner, 71);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_preview_cleanup WHERE program_day_id = 14104", Integer.class)).isZero();
        verify(sender).sendAlbum(eq((long) owner), anyList());
        ArgumentCaptor<String> summary = ArgumentCaptor.forClass(String.class);
        verify(sender).sendTextWithResult(eq((long) owner), summary.capture(), any(InlineKeyboardMarkup.class));
        assertThat(summary.getValue()).contains("День 2", "Сделай 30 раз", "Всего 16 шагов", "<b>Баланс</b>").doesNotContain("Коэффициент", "100%");
        assertThat(buttonLabels()).containsExactly(
                "Подтвердить",
                "✏️ Изменить №1 · Хват <А>",
                "✏️ Изменить №2 · Шаг",
                "✏️ Изменить №3 · Баланс",
                "🎲 Другая фраза"
        );
        String oldApproval = button("Подтвердить");
        String edit = button("✏️ Изменить №1 · Хват <А>");
        String secondEdit = button("✏️ Изменить №2 · Шаг");
        click(owner, secondEdit);
        verify(sender).sendTextWithResult(eq((long) owner), contains("Всего [2*#] шагов"), any(InlineKeyboardMarkup.class));
        click(owner, button("← К сводке дня"));
        click(owner, edit, CATALOG_MESSAGE_ID, owner, "private");
        verify(sender).sendTextWithResult(
                eq((long) owner),
                argThat(body -> body.contains("📄 Хват &lt;А&gt;") && body.contains("Сделай # раз") && body.contains("Коэффициент повторений: 100%")),
                any(InlineKeyboardMarkup.class)
        );
        click(owner, button("Коэффициент повторений (%)"));
        // Ошибочный ответ убирается вместе с остальным вводом, а запрос остаётся доступным для исправления.
        message(owner, 86, "0", PROMPT_MESSAGE_ID);
        verify(sender).deleteMessage(owner, 86);
        verify(sender, never()).deleteMessage(owner, PROMPT_MESSAGE_ID);
        message(owner, "60", PROMPT_MESSAGE_ID);

        // Изменяем существующие сообщения. Удаляем редактор, его отдельное видео, запрос и ответ, сохраняя исходный альбом.
        verify(sender).editText(eq((long) owner), eq(CATALOG_MESSAGE_ID), summary.capture(), any(InlineKeyboardMarkup.class));
        assertThat(summary.getValue()).contains("Сделай 18 раз", "Всего 16 шагов", "<b>Баланс</b>").doesNotContain("Коэффициент", "60%");
        verify(sender).editText(eq((long) colleague), eq(CATALOG_MESSAGE_ID), contains("Сделай 9 раз"), any(InlineKeyboardMarkup.class));
        verify(sender).editCaption(eq((long) owner), eq(51), eq("<b>Хват &lt;А&gt;</b>\nСделай 18 раз"), isNull());
        verify(sender).editCaption(eq((long) colleague), eq(51), contains("Сделай 9 раз"), isNull());
        verify(sender, times(2)).deleteMessage(owner, EDITOR_MESSAGE_ID);
        verify(sender, times(2)).deleteMessage(owner, VIDEO_MESSAGE_ID);
        verify(sender).deleteMessage(owner, PROMPT_MESSAGE_ID);
        verify(sender).deleteMessage(owner, 1);
        verify(sender, never()).deleteMessage(owner, CATALOG_MESSAGE_ID);
        verify(sender, never()).deleteMessage(owner, 51);
        assertThat(jdbc.queryForList("SELECT review_revision FROM day_exercise WHERE exercise_id = 14107 ORDER BY id", Integer.class))
                .containsExactly(0, 1);
        assertThat(jdbc.queryForList("SELECT review_approved FROM day_exercise WHERE exercise_id = 14107 ORDER BY id", Integer.class))
                .containsExactly(1, 0);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM exercise_preference WHERE exercise_id = 14107", Integer.class)).isZero();
        click(owner, oldApproval);
        assertThat(jdbc.queryForObject("SELECT review_approved FROM day_exercise WHERE id = 14106", Boolean.class)).isFalse();
        click(owner, button("Подтвердить"));
        assertThat(buttonLabels()).doesNotContain("Подтвердить");
        String currentEdit = button("✏️ Изменить №1 · Хват <А>");

        // Повторный ввод того же процента сохраняет принятое решение. Перевыбор карточки и отмена убирают только временные сообщения.
        click(owner, currentEdit);
        click(owner, button("Коэффициент повторений (%)"));
        message(owner, "60", PROMPT_MESSAGE_ID);
        assertThat(jdbc.queryForObject("SELECT review_revision FROM day_exercise WHERE id = 14106", Integer.class)).isOne();
        click(owner, currentEdit, CATALOG_MESSAGE_ID, owner, "private");
        message(owner, "/cancel");
        verify(sender, never()).sendText(eq((long) owner), anyString(), any(ReplyKeyboardRemove.class));

        // Удаление доступа между открытием редактора и вводом значения запрещает сохранение.
        click(owner, currentEdit, CATALOG_MESSAGE_ID, owner, "private");
        click(owner, button("Коэффициент повторений (%)"));
        jdbc.update("DELETE FROM program_admin WHERE program_id = 14100 AND user_id = ?", owner);
        message(owner, "85", PROMPT_MESSAGE_ID);
        assertThat(jdbc.queryForObject("SELECT variant_reps_percent FROM exercise WHERE id = 14107", Integer.class)).isEqualTo(60);
        assertThat(jdbc.queryForObject("SELECT review_approved FROM day_exercise WHERE id = 14106", Boolean.class)).isTrue();
        verify(sender).sendText(eq((long) owner), contains("недоступна для проверки"));
    }

    // В личном сообщении администратор может несколько раз сменить фразу и утвердить последний вариант.
    // Проверяем реальные кнопки и то, что старое подтверждение не относится к новой версии.
    @Test
    void changesAndApprovesTheSayingFromThePrivatePreview() {
        int owner = 13101;
        jdbc.update("INSERT INTO tg_user (id, tg_id, max_pull_ups, max_push_ups, role) VALUES (13101, 13101, 5, 12, 'ADMIN')");
        jdbc.update("INSERT INTO chat(tg_chat_id, title) VALUES (-13110, 'Фраза дня')");
        jdbc.update("""
                INSERT INTO program (id, chat_tg_id, days_total, start_date, post_time, timezone, status, rest_day_frequency)
                VALUES (13110, -13110, 2, date('now','-1 day'), '00:00', 'UTC', 'ACTIVE', 1)
                """);
        jdbc.update("INSERT INTO program_admin (program_id, user_id, is_owner) VALUES (13110, 13101, 1)");
        jdbc.update("""
                INSERT INTO program_day (id, program_id, day_index, date, review_required) VALUES (13111, 13110, 2, date('now'), 1)
                """);
        doAnswer(call -> {
            keyboard = call.getArgument(2);
            return new SentMessageInfo(PROMPT_MESSAGE_ID, null);
        }).when(sender).sendTextWithResult(eq((long) owner), anyString(), any(InlineKeyboardMarkup.class));
        captureInlineKeyboard();
        daily.runDaily(13110);
        assertThat(buttonLabels()).containsExactly("🎲 Другая фраза", "Подтвердить");
        String oldApproval = button("Подтвердить");
        click(owner, oldApproval, -13110, "supergroup");
        click(owner, button("🎲 Другая фраза"));
        click(owner, button("🎲 Другая фраза"));
        click(owner, oldApproval);
        assertThat(jdbc.queryForObject("SELECT revision FROM program_day_saying WHERE program_day_id = 13111", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT approved FROM program_day_saying WHERE program_day_id = 13111", Boolean.class)).isFalse();
        click(owner, button("Подтвердить"));
        assertThat(jdbc.queryForObject("SELECT approved FROM program_day_saying WHERE program_day_id = 13111", Boolean.class)).isTrue();
        assertThat(buttonLabels()).isEmpty();
    }

    // Нажатие «Начать челлендж» отправляет клавиатуру выбора группы, а ответ Telegram переводит мастер на ввод длительности.
    @Test
    void startsChallengeCreationFromTheAdminMenu() {
        int admin = 13001;
        jdbc.update("INSERT INTO tg_user (tg_id, max_pull_ups, max_push_ups, role) VALUES (13001, 5, 12, 'ADMIN')");
        captureInlineKeyboard();
        start(admin);
        click(admin, UserKeyboardFactory.USER_MENU_OPEN_ADMIN_SECTION_CALLBACK);
        assertThat(buttons()).anyMatch(button -> AdminKeyboardFactory.ADMIN_MENU_START_CHALLENGE_CALLBACK.equals(button.callbackData()));
        when(sender.sendTextWithResult(eq((long) admin), anyString(), any(ReplyKeyboardMarkup.class)))
                .thenReturn(new SentMessageInfo(PROMPT_MESSAGE_ID, null));
        click(admin, AdminKeyboardFactory.ADMIN_MENU_START_CHALLENGE_CALLBACK);
        ArgumentCaptor<ReplyKeyboardMarkup> prompt = ArgumentCaptor.forClass(ReplyKeyboardMarkup.class);
        verify(sender).sendTextWithResult(eq((long) admin), contains("групповой чат"), prompt.capture());
        JsonObject firstButton = BotUtils.GSON.toJsonTree(prompt.getValue()).getAsJsonObject().getAsJsonArray("keyboard")
                .get(0).getAsJsonArray().get(0).getAsJsonObject();
        assertThat(firstButton.getAsJsonObject("request_chat").get("request_id").getAsInt()).isEqualTo(AdminKeyboardFactory.REQUEST_ID_SELECT_CHAT);

        // Имитируем ответ от самого Telegram после выбора группы пользователем.
        String selection = """
                {"update_id":4,"message":{"message_id":6,"date":1,"from":{"id":%d,"first_name":"Demo"},
                "chat":{"id":%d,"type":"private"},"chat_shared":{"request_id":%d,"chat_id":-13010,"title":"Тестовая группа"}}}
                """.formatted(admin, admin, AdminKeyboardFactory.REQUEST_ID_SELECT_CHAT);
        updates.process(List.of(BotUtils.parseUpdate(selection)));
        verify(sender).sendText(eq((long) admin), contains("длительность"), any(ReplyKeyboardMarkup.class));
    }

    private void captureInlineKeyboard() {
        when(sender.sendTextWithResult(anyLong(), anyString(), any(ReplyKeyboardMarkup.class)))
                .thenReturn(new SentMessageInfo(PROMPT_MESSAGE_ID, null));
        doAnswer(call -> {
            keyboard = call.getArgument(2);
            keyboardMessageId = CATALOG_MESSAGE_ID;
            return new SentMessageInfo(CATALOG_MESSAGE_ID, null);
        }).when(sender).sendTextWithResult(anyLong(), anyString(), any(InlineKeyboardMarkup.class));
        // Пока активен редактор, отдельно меняются кнопки под исходной карточкой. Ввод остаётся в редакторе.
        when(sender.editKeyboard(anyLong(), anyInt(), any(InlineKeyboardMarkup.class))).thenReturn(true);
        doAnswer(call -> {
            keyboard = call.getArgument(2);
            keyboardMessageId = CATALOG_MESSAGE_ID;
            return null;
        }).when(sender).sendText(anyLong(), anyString(), any(InlineKeyboardMarkup.class));
        doAnswer(call -> {
            keyboard = call.getArgument(3);
            keyboardMessageId = call.getArgument(1);
            return true;
        }).when(sender).editText(anyLong(), anyInt(), anyString(), any(InlineKeyboardMarkup.class));
    }

    private void captureReviewMessages() {
        captureInlineKeyboard();
        // Сводка и карточка существуют одновременно, поэтому для редактора нужен отдельный номер сообщения.
        doAnswer(call -> {
            keyboard = call.getArgument(2);
            keyboardMessageId = EDITOR_MESSAGE_ID;
            return new SentMessageInfo(EDITOR_MESSAGE_ID, null);
        }).when(sender).sendTextWithResult(anyLong(), contains("📄 "), any(InlineKeyboardMarkup.class));
        when(sender.sendTextWithResult(anyLong(), anyString(), any(ForceReply.class))).thenReturn(new SentMessageInfo(PROMPT_MESSAGE_ID, null));
    }

    private void captureExerciseEditor(long admin) {
        captureInlineKeyboard();
        doAnswer(call -> {
            keyboard = call.getArgument(2);
            keyboardMessageId = EDITOR_MESSAGE_ID;
            return new SentMessageInfo(EDITOR_MESSAGE_ID, null);
        }).when(sender).sendTextWithResult(eq(admin), anyString(), any(InlineKeyboardMarkup.class));
    }

    private void start(int user) {
        message(user, "/start");
    }

    private void message(int user, String text) {
        message(user, text, null);
    }

    private void message(int user, String text, Integer replyToMessageId) {
        message(user, 1, text, replyToMessageId);
    }

    private void message(int user, int messageId, String text, Integer replyToMessageId) {
        String reply = replyToMessageId == null ? "" : ",\"reply_to_message\":{\"message_id\":" + replyToMessageId + "}";
        String json = """
                {"update_id":1,"message":{"message_id":%d,"date":1,"from":{"id":%d,"first_name":"Demo"},
                "chat":{"id":%d,"type":"private"},"text":%s%s}}
                """.formatted(messageId, user, user, BotUtils.toJson(text), reply);
        updates.process(List.of(BotUtils.parseUpdate(json)));
    }

    private void click(int user, String callback) {
        click(user, callback, user, "private");
    }

    private void shareUser(int actor, int requestId, int selectedUser) {
        String json = """
                {"update_id":3,"message":{"message_id":6,"date":1,"from":{"id":%d,"first_name":"Demo"},
                "chat":{"id":%d,"type":"private"},"users_shared":{"request_id":%d,"users":[{"user_id":%d}]}}}
                """.formatted(actor, actor, requestId, selectedUser);
        updates.process(List.of(BotUtils.parseUpdate(json)));
    }

    private void click(int user, String callback, long chatId, String chatType) {
        click(user, callback, keyboardMessageId, chatId, chatType);
    }

    private void click(int user, String callback, int messageId, long chatId, String chatType) {
        String json = """
                {"update_id":2,"callback_query":{"id":"a","from":{"id":%d,"first_name":"Demo"},"data":%s,
                "message":{"message_id":%d,"date":1,"chat":{"id":%d,"type":"%s"}}}}
                """.formatted(user, BotUtils.toJson(callback), messageId, chatId, chatType);
        updates.process(List.of(BotUtils.parseUpdate(json)));
    }

    private List<InlineKeyboardButton> buttons() {
        return Arrays.stream(keyboard.inlineKeyboard()).flatMap(Arrays::stream).toList();
    }

    private List<String> buttonLabels() {
        return buttons().stream().map(InlineKeyboardButton::text).toList();
    }

    private String button(String text) {
        return buttons().stream().filter(button -> text.equals(button.text())).findFirst().orElseThrow().callbackData();
    }

    private String callbackEnding(String suffix) {
        return buttons().stream().map(InlineKeyboardButton::callbackData).filter(value -> value.endsWith(suffix)).findFirst().orElseThrow();
    }
}
