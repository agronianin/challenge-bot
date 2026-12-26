package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.utility.BotUtils;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.service.DailyRunner;
import su.msk.nlx2.challengebot.service.UserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Проверяет личную сводку и кнопки под заменой через настоящую маршрутизацию Telegram и SQLite.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class PersonalDayCardsTest {
    private static final long CHAT = 201L;
    private static final int REPLACEMENT_MESSAGE = 950;

    @TempDir
    static Path databaseDirectory;

    @Autowired private UpdateHandler updates;
    @Autowired private JdbcTemplate db;
    @Autowired private DailyRunner daily;
    @Autowired private UserService users;
    @MockitoBean private TelegramBot bot;
    @MockitoBean private MessageSender sender;

    private int messageId = 700;
    private String summary;
    private InlineKeyboardMarkup actions;
    private InlineKeyboardMarkup replacementActions;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + databaseDirectory.resolve("personal-cards.sqlite"));
        registry.add("challenge.bot.token", () -> "");
    }

    @BeforeEach
    void prepareWorkout() {
        db.update("INSERT INTO tg_user (id, tg_id, max_pull_ups, max_push_ups) VALUES (201, 201, 10, 20)");
        db.update("INSERT INTO chat (tg_chat_id) VALUES (-202)");
        db.update("""
                INSERT INTO program (id, chat_tg_id, days_total, start_date, post_time, timezone, status)
                VALUES (203, -202, 2, date('now'), '08:00', 'UTC', 'ACTIVE')
                """);
        db.update("INSERT INTO program_day(id, program_id, day_index, date, status) VALUES (204, 203, 1, date('now'), 'published')");
        db.update("INSERT INTO program_participant(program_id, user_id, joined_at) VALUES (203, 201, CURRENT_TIMESTAMP)");
        db.update("""
                INSERT INTO exercise(id, name, selection_group, base_reps, comment) VALUES
                (205, 'Турник & кольца', '1', 10, 'Сделай # раз'), (206, 'Шаг', NULL, 8, NULL)
                """);
        db.update("INSERT INTO day_exercise(id, program_day_id, exercise_id, reps) VALUES (207, 204, 205, 0), (208, 204, 206, 0)");
        when(sender.sendTextWithResult(eq(CHAT), anyString(), any(InlineKeyboardMarkup.class))).thenAnswer(call -> {
            summary = call.getArgument(1);
            actions = call.getArgument(2);
            return new SentMessageInfo(++messageId, null);
        });
        when(sender.editText(eq(CHAT), anyInt(), anyString(), any(InlineKeyboardMarkup.class))).thenAnswer(call -> {
            assertThat((int) call.getArgument(1)).isEqualTo(messageId);
            summary = call.getArgument(2);
            actions = call.getArgument(3);
            return true;
        });
        when(sender.sendVideo(eq(CHAT), any(), anyString(), anyString(), any(InlineKeyboardMarkup.class))).thenAnswer(call -> {
            replacementActions = call.getArgument(4);
            return new SentMessageInfo(REPLACEMENT_MESSAGE, "test-replacement");
        });
    }

    // Участник отменяет выбор, затем оценивает одно упражнение, отмечает, отменяет и снова отмечает тренировку.
    // Исходное описание, доза, оценка и доступ ко второму упражнению сохраняются при каждом обновлении.
    @Test
    void keepsTheIssuedLoadAndRatingsWhenMarkingAndUndoingCompletion() {
        sendAssignment();
        int firstCard = messageId;
        String issued = summary;
        assertThat(issued).contains("<b>Турник &amp; кольца</b>\nСделай 15 раз");
        click(button("Оценить · Турник & кольца"));
        click(button("← К заданию"));
        assertThat(summary).isEqualTo(issued);
        assertThat(db.queryForObject("SELECT count(*) FROM exercise_rating", Integer.class)).isZero();

        // Редактирование каталога не должно изменить уже выданное количество во время обновления кнопок.
        db.update("UPDATE exercise SET variant_reps_percent = 50, comment = 'Исправленное описание' WHERE id = 205");
        click(button("Оценить · Турник & кольца"));
        String hard = button("Тяжело");
        click(hard);
        click(hard);
        assertThat(summary).startsWith(issued).containsOnlyOnce("Турник &amp; кольца — Тяжело");
        assertThat(db.queryForObject("SELECT multiplier FROM exercise_preference WHERE exercise_id = 205", Double.class)).isEqualTo(0.8);
        assertThat(labels()).containsExactly("Выполнил", "Оценить · Шаг");

        String complete = button("Выполнил");
        click(complete);
        String completedAt = db.queryForObject("SELECT completed_at FROM completion", String.class);
        click(complete);
        assertThat(db.queryForObject("SELECT completed_at FROM completion", String.class)).isEqualTo(completedAt).isNotBlank();
        assertThat(summary).contains("✅ Тренировка выполнена", "Турник &amp; кольца — Тяжело");
        assertThat(labels()).containsExactly("↩ Отменить отметку", "Оценить · Шаг");
        String oldUndo = button("↩ Отменить отметку");
        click(oldUndo);
        // Запоздалый повтор старой кнопки из очереди Telegram не возвращает отменённую отметку.
        click(complete);
        assertThat(summary).startsWith(issued).contains("Отметка о выполнении снята").doesNotContain("Тренировка выполнена");
        assertThat(db.queryForObject("SELECT is_completed FROM completion", Boolean.class)).isFalse();
        click(button("Выполнил"));
        click(oldUndo);
        assertThat(db.queryForObject("SELECT count(*) FROM completion WHERE is_completed = 1", Integer.class)).isOne();
        assertThat(messageId).isEqualTo(firstCard);

        // При повторной выдаче новая сводка тоже открывается уже выполненной, со старой оценкой.
        sendAssignment();
        verify(sender).clearInlineKeyboard(CHAT, firstCard);
        assertThat(summary).contains("✅ Тренировка выполнена", "Турник &amp; кольца — Тяжело");
        assertThat(labels()).containsExactly("↩ Отменить отметку", "Оценить · Шаг");
    }

    // Оценка замены из любой точки обновляет историю в сводке, а у видео пропадают кнопки.
    // Повторная доставка того же callback не может изменить коэффициент второй раз.
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void ratesReplacementFromTheSummaryOrItsVideo(boolean fromVideo) {
        sendAssignment();
        click(button("Оценить · Турник & кольца"));
        click(button("Очень тяжело"));
        click(button("Нет"));
        String alternative = db.queryForObject("SELECT name FROM exercise WHERE selection_group = 'feedback_pull_up'", String.class);
        String choose = button("Попробовать: " + alternative);
        click(choose);
        click(choose);
        verify(sender).sendVideo(eq(CHAT), any(), anyString(), anyString(), any(InlineKeyboardMarkup.class));
        assertThat(summary).contains("Турник &amp; кольца — Очень тяжело, выбрана замена → " + alternative);
        assertThat(labels()).contains("Оценить · " + alternative);
        if (!fromVideo) {
            click(button("Оценить · " + alternative));
        }
        String choice = button(fromVideo ? replacementActions : actions, "Легко");
        int source = fromVideo ? REPLACEMENT_MESSAGE : messageId;
        click(choice, source, CHAT, "private", "");
        click(choice, source, CHAT, "private", "");

        verify(sender, atLeastOnce()).clearInlineKeyboard(CHAT, REPLACEMENT_MESSAGE);
        assertThat(summary).containsOnlyOnce(alternative + " — Легко");
        assertThat(db.queryForObject("SELECT count(*) FROM exercise_rating", Integer.class)).isEqualTo(2);
        assertThat(labels()).containsExactly("Выполнил", "Оценить · Шаг");
    }

    // При отсутствии облегчённой замены и при явном пропуске история фиксирует решение, а второе движение остаётся доступным.
    @Test
    void handlesMissingAlternativeAndExplicitSkip() {
        sendAssignment();
        click(button("Оценить · Шаг"));
        click(button("Очень тяжело"));
        click(button("Нет"));
        assertThat(summary).contains("Шаг — Очень тяжело, пропустил");
        click(button("Оценить · Турник & кольца"));
        click(button("Очень тяжело"));
        click(button("Нет"));
        click(button("Пропустить"));
        assertThat(summary).contains("Турник &amp; кольца — Очень тяжело, пропустил", "Шаг — Очень тяжело, пропустил");
        assertThat(labels()).containsExactly("Выполнил");
    }

    // Личное задание V7 приходит в callback без сохранённого снимка. Нажатия в группе и после выхода не меняют результат.
    @Test
    void adoptsLegacySummaryAndRequiresPrivateChatAndActiveParticipation() {
        db.update("INSERT INTO exercise_preference (user_id, exercise_id, assignment_id) VALUES (201, 205, 207)");
        String text = "💪 Обычная нагрузка < 20 & 30";
        click("complete_day:204", messageId, -202L, "supergroup", text);
        assertThat(db.queryForObject("SELECT count(*) FROM completion", Integer.class)).isZero();

        // Участник уже отметил день в V7. Старая кнопка показывает актуальный статус с возможностью отмены.
        db.update("INSERT INTO completion (program_day_id, user_id, completed_at, is_completed) VALUES (204, 201, '2026-01-01', 1)");
        // У эмодзи две позиции UTF-16. При добавлении статуса выделяем прежний заголовок и экранируем описание.
        String callback = """
                {"update_id":1,"callback_query":{"id":"a","from":{"id":201,"first_name":"Demo"},"data":"complete_day:204",
                "message":{"message_id":%d,"date":1,"chat":{"id":201,"type":"private"},"text":%s,
                "entities":[{"type":"bold","offset":3,"length":16}]}}}
                """.formatted(messageId, BotUtils.toJson(text));
        updates.process(List.of(BotUtils.parseUpdate(callback)));
        assertThat(summary).startsWith("💪 <b>Обычная нагрузка</b> &lt; 20 &amp; 30").contains("✅ Тренировка выполнена");
        assertThat(db.queryForObject("SELECT completed_at FROM completion", String.class)).isEqualTo("2026-01-01");
        String undo = button("↩ Отменить отметку");
        click(button("Оценить · Турник & кольца"));
        click(button("Очень тяжело"));
        String rating = button("Да");
        db.update("UPDATE program_participant SET active = 0");
        click(undo);
        click(rating);
        assertThat(db.queryForObject("SELECT is_completed FROM completion", Boolean.class)).isTrue();
        assertThat(db.queryForObject("SELECT count(*) FROM exercise_rating", Integer.class)).isZero();
        db.update("UPDATE program_participant SET active = 1");
        click(rating);
        assertThat(summary).contains("Очень тяжело, получилось");
        assertThat(db.queryForObject("SELECT multiplier FROM exercise_preference", Double.class)).isEqualTo(0.6);
    }

    // У выданного в следующий день упражнения истекает старая кнопка. Остальные действия в первой сводке доступны.
    @Test
    void retiresOnlyTheSupersededRatingWhenAnExerciseIsIssuedAgain() {
        sendAssignment();
        String expired = button("Оценить · Шаг");
        // Выдача того же движения в другой день заменяет его текущее назначение в предпочтениях.
        db.update("INSERT INTO program_day(id, program_id, day_index, date, status) VALUES (209, 203, 2, date('now', '+1 day'), 'published')");
        db.update("INSERT INTO day_exercise(id, program_day_id, exercise_id, reps) VALUES (210, 209, 206, 0)");
        db.update("UPDATE exercise_preference SET assignment_id = 210 WHERE exercise_id = 206");
        click(expired);
        assertThat(labels()).containsExactly("Выполнил", "Оценить · Турник & кольца");
        assertThat(db.queryForObject("SELECT count(*) FROM exercise_rating", Integer.class)).isZero();
    }

    // У старого видео замены исчезают кнопки, когда саму замену уже выдали в другой тренировке.
    @Test
    void retiresTheReplacementVideoAfterTheSameMovementIsIssuedAgain() {
        sendAssignment();
        click(button("Оценить · Турник & кольца"));
        click(button("Очень тяжело"));
        click(button("Нет"));
        click(actions.inlineKeyboard()[0][0].callbackData());
        String expired = button(replacementActions, "Легко");

        // Переносится предпочтение самой замены. Ссылка исходного упражнения на старую выдачу остаётся.
        db.update("INSERT INTO program_day(id, program_id, day_index, date, status) VALUES (209, 203, 2, date('now', '+1 day'), 'published')");
        db.update("""
                INSERT INTO day_exercise(id, program_day_id, exercise_id, reps)
                SELECT 210, 209, id, 0 FROM exercise WHERE selection_group = 'feedback_pull_up'
                """);
        db.update("UPDATE exercise_preference SET assignment_id = 210 WHERE exercise_id = (SELECT exercise_id FROM day_exercise WHERE id = 210)");
        click(expired, REPLACEMENT_MESSAGE, CHAT, "private", "");
        verify(sender).clearInlineKeyboard(CHAT, REPLACEMENT_MESSAGE);
        assertThat(labels()).containsExactly("Выполнил", "Оценить · Шаг");
        assertThat(db.queryForObject("SELECT rated FROM exercise_preference WHERE assignment_id = 210", Boolean.class)).isFalse();
    }

    // Если для оценки уже нет места в длинной сводке, исходный текст сохраняется, а действия переходят в короткое сообщение.
    @Test
    void retainsLongInstructionsAndMovesAnOversizedRatingForm() {
        sendAssignment();
        int originalId = messageId;
        db.update("UPDATE personal_day_card SET body_html = ?", "Я".repeat(4090));
        click(button("Оценить · Шаг"));
        verify(sender).clearInlineKeyboard(CHAT, originalId);
        assertThat(messageId).isNotEqualTo(originalId);
        assertThat(summary).contains("Тренировка за день 1", "Как тебе нагрузка").hasSizeLessThan(4096);
        click(button("Тяжело"));
        assertThat(summary).contains("Шаг — Тяжело");
        assertThat(labels()).contains("Выполнил", "Оценить · Турник & кольца");
    }

    // Если исходное сообщение нельзя отредактировать, новая карточка сохраняет оценку. Старый callback её не меняет.
    @Test
    void replacesAnUneditableCardAndRejectsLateClicksFromIt() {
        sendAssignment();
        int originalId = messageId;
        String oldComplete = button("Выполнил");
        click(button("Оценить · Шаг"));
        doReturn(false).when(sender).editText(eq(CHAT), eq(originalId), anyString(), any(InlineKeyboardMarkup.class));
        click(button("Тяжело"));
        assertThat(messageId).isNotEqualTo(originalId);
        assertThat(summary).contains("Шаг — Тяжело");
        verify(sender).clearInlineKeyboard(CHAT, originalId);

        // На старом сообщении могла остаться кнопка, уже нажатая до того, как Telegram снял клавиатуру.
        click(oldComplete, originalId, CHAT, "private", "");
        assertThat(db.queryForObject("SELECT count(*) FROM completion", Integer.class)).isZero();
        click(button("Выполнил"));
        assertThat(summary).contains("✅ Тренировка выполнена", "Шаг — Тяжело");
    }

    // Старое предложение после правки каталога возвращает актуальный вариант, не засчитывая пропуск или замену.
    @Test
    void refreshesTheOfferWhenTheAlternativeChanges() {
        sendAssignment();
        click(button("Оценить · Турник & кольца"));
        click(button("Очень тяжело"));
        click(button("Нет"));
        String previousChoice = actions.inlineKeyboard()[0][0].callbackData();

        // Администратор настроил другую допустимую замену, пока участник принимал решение.
        db.update("INSERT INTO exercise(id, name, difficulty, base_reps) VALUES (211, 'Новое движение', 1, 5)");
        db.update("INSERT INTO exercise_type_link(exercise_id, type_name) VALUES (205, 'спина'), (211, 'спина')");
        db.update("UPDATE exercise SET alternative_exercise_id = 211 WHERE id = 205");
        click(previousChoice);
        assertThat(labels()).containsExactly("Попробовать: Новое движение", "Пропустить");
        assertThat(db.queryForObject("SELECT alternative_open FROM exercise_preference WHERE exercise_id = 205", Boolean.class)).isTrue();
        click(button("Попробовать: Новое движение"));
        assertThat(summary).contains("выбрана замена → Новое движение");
    }

    private void sendAssignment() {
        assertThat(daily.sendCurrentPublishedDayToUser(203, users.getRequiredByTgId(CHAT), Locale.forLanguageTag("ru"))).isTrue();
    }

    private List<String> labels() {
        return Arrays.stream(actions.inlineKeyboard()).flatMap(Arrays::stream).map(InlineKeyboardButton::text).toList();
    }

    private String button(String label) {
        return button(actions, label);
    }

    private String button(InlineKeyboardMarkup keyboard, String label) {
        return Arrays.stream(keyboard.inlineKeyboard()).flatMap(Arrays::stream).filter(button -> button.text().equals(label))
                .findFirst().orElseThrow().callbackData();
    }

    private void click(String data) {
        click(data, messageId, CHAT, "private", "");
    }

    private void click(String data, int id, long chat, String type, String body) {
        String json = """
                {"update_id":1,"callback_query":{"id":"a","from":{"id":201,"first_name":"Demo"},"data":%s,
                "message":{"message_id":%d,"date":1,"chat":{"id":%d,"type":"%s"},"text":%s}}}
                """.formatted(BotUtils.toJson(data), id, chat, type, BotUtils.toJson(body));
        updates.process(List.of(BotUtils.parseUpdate(json)));
    }
}
