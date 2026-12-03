package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.model.request.Keyboard;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.ChallengeJoinStatus;
import su.msk.nlx2.challengebot.service.ChallengeParticipationService;
import su.msk.nlx2.challengebot.service.DailyRunner;
import su.msk.nlx2.challengebot.service.UserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// Проходит путь от Telegram update до SQLite с реальной маршрутизацией и локализацией кнопок.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CatalogTelegramFlowTest {
    private static final String PULL_UPS_PROMPT = "прямо сейчас прыгни на ближайший турник и подтягивайся, "
            + "пока не сможешь выжать больше ни одного раза. После этого напиши мне количество";
    private static final String PUSH_UPS_PROMPT = "прямо сейчас прими упор лёжа и отжимайся, "
            + "пока не сможешь выжать больше ни одного раза. После этого напиши мне количество";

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

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + databaseDirectory.resolve("catalog.sqlite"));
        registry.add("challenge.bot.token", () -> "");
    }

    // Участник открывает карточку. Администратор выключает упражнение на том же экране, и участнику карточка становится недоступна.
    @Test
    void browsesAndChangesAvailabilityThroughTelegramButtons() {
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups, role) VALUES (41, 5, 12, 'USER'), (42, 10, 20, 'ADMIN')");
        jdbc.update("INSERT INTO exercise(id, name, base_reps) VALUES (71, 'Тестовое движение', 8)");
        captureInlineKeyboard();

        start(41);
        click(41, button("Каталог упражнений"));
        String oldCard = button("Тестовое движение");
        click(41, oldCard);
        assertThat(buttonLabels()).doesNotContain("Изменить");

        start(42);
        click(42, button("Каталог упражнений"));
        click(42, button("Тестовое движение"));
        click(42, button("Изменить"));
        click(42, callbackEnding(":enabled"));
        click(42, callbackEnding(":false"));
        assertThat(jdbc.queryForObject("SELECT enabled FROM exercise WHERE id = 71", Boolean.class)).isFalse();
        verify(sender, times(5)).editText(eq(42L), eq(2), anyString(), any(InlineKeyboardMarkup.class));
        verify(sender, never()).sendTextWithResult(eq(42L), anyString(), any(Keyboard.class));
        click(41, oldCard);
        assertThat(buttonLabels()).containsExactly("К списку");
        click(41, button("К списку"));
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
        assertThat(buttonLabels()).contains("Макс. подтягивания", "Макс. отжимания");
        assertMaxima(43L, 6, 0);

        click(43, button("Макс. отжимания"));
        message(43, "18");
        assertMaxima(43L, 6, 18);
        click(43, button("Макс. подтягивания"));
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
            return null;
        }).when(sender).sendVideo(eq(73L), any(), anyString(), anyString(), any(InlineKeyboardMarkup.class));

        assertThat(daily.sendCurrentPublishedDayToUser(75, participant, locale)).isTrue();
        assertThat(buttonLabels()).containsExactly("Очень легко", "Легко", "В самый раз", "Тяжело", "Очень тяжело");
        String initialRating = button("Очень тяжело");
        // В группе те же данные кнопки не должны даже открыть личное уточнение.
        click(73, initialRating, -75, "supergroup");
        verify(sender, never()).sendText(eq(73L), eq("Получилось хотя бы раз?"), any(InlineKeyboardMarkup.class));

        click(73, initialRating);
        assertThat(buttonLabels()).containsExactly("Да", "Нет");
        click(73, button("Нет"));
        assertThat(buttonLabels()).containsExactly("Попробовать: Подтягивания с опорой ногами (стартовая замена)", "Пропустить");
        click(73, buttons().getFirst().callbackData());
        assertThat(buttonLabels()).containsExactly("Очень легко", "Легко", "В самый раз", "Тяжело", "Очень тяжело");
        String replacementRating = button("Очень легко");
        click(73, replacementRating);
        click(73, replacementRating);
        assertThat(daily.sendCurrentPublishedDayToUser(75, participant, locale)).isTrue();
        verify(sender).sendVideo(eq(73L), any(), contains("Подтягивания с опорой ногами"), anyString(), isNull());

        // Переносим первый опубликованный день в прошлое, сохраняя выданное упражнение и отзыв.
        jdbc.update("UPDATE program_day SET date = date(?, '-1 day') WHERE id = 76", today);
        jdbc.update("INSERT INTO program_day (id, program_id, day_index, date, status) VALUES (78, 75, 2, ?, 'published')", today);
        jdbc.update("INSERT INTO day_exercise (id, program_day_id, exercise_id, reps) VALUES (79, 78, 74, 10)");
        assertThat(daily.sendCurrentPublishedDayToUser(75, participant, locale)).isTrue();
        verify(sender, times(2)).sendVideo(
                eq(73L),
                any(),
                contains("<b>Подтягивания</b>\nКоличество: 5"),
                anyString(),
                any(InlineKeyboardMarkup.class)
        );
        assertThat(buttonLabels()).containsExactly("Очень легко", "Легко", "В самый раз", "Тяжело", "Очень тяжело");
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

    // В личке после отдыха снижается общий прирост, а ручная динамическая замена получает тот же коэффициент дня.
    @Test
    void publishesRestAdjustedLoadForTheOriginalAndItsReplacement() {
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        jdbc.update("INSERT INTO tg_user (id, tg_id, max_pull_ups, max_push_ups) VALUES (84, 84, 6, 12)");
        jdbc.update("INSERT INTO exercise (id, name, base_reps, difficulty) VALUES (85, 'Простое движение', 80, 1)");
        jdbc.update("""
                INSERT INTO exercise (id, name, base_reps, difficulty, alternative_exercise_id)
                VALUES (86, 'Основное движение', 100, 3, 85)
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
            return null;
        }).when(sender).sendVideo(eq(84L), any(), anyString(), anyString(), any(InlineKeyboardMarkup.class));

        assertThat(daily.sendCurrentPublishedDayToUser(87, participant, locale)).isTrue();
        verify(sender).sendVideo(eq(84L), any(), contains("Количество: 116"), anyString(), any(InlineKeyboardMarkup.class));

        jdbc.update("UPDATE program_day SET date = date(?, '-2 day') WHERE id = 88", today);
        jdbc.update("""
                INSERT INTO program_day (id, program_id, day_index, date, status, load_coefficient)
                VALUES (90, 87, 6, ?, 'published', '1.057625')
                """, today);
        jdbc.update("INSERT INTO day_exercise (id, program_day_id, exercise_id, reps) VALUES (91, 90, 86, 0)");
        assertThat(daily.sendCurrentPublishedDayToUser(87, participant, locale)).isTrue();
        verify(sender).sendVideo(eq(84L), any(), contains("Количество: 106"), anyString(), any(InlineKeyboardMarkup.class));
        click(84, button("Очень тяжело"));
        click(84, button("Нет"));
        click(84, button("Попробовать: Простое движение"));
        verify(sender).sendVideo(eq(84L), any(), contains("Количество: 85"), anyString(), any(InlineKeyboardMarkup.class));
    }

    private void assertMaxima(long tgId, Integer pullUps, Integer pushUps) {
        TgUser user = users.getRequiredByTgId(tgId);
        assertThat(user.getMaxPullUps()).isEqualTo(pullUps);
        assertThat(user.getMaxPushUps()).isEqualTo(pushUps);
    }

    private void captureInlineKeyboard() {
        doAnswer(call -> {
            keyboard = call.getArgument(2);
            return null;
        }).when(sender).sendText(anyLong(), anyString(), any(InlineKeyboardMarkup.class));
        doAnswer(call -> {
            keyboard = call.getArgument(3);
            return true;
        }).when(sender).editText(anyLong(), anyInt(), anyString(), any(InlineKeyboardMarkup.class));
    }

    private void start(int user) {
        message(user, "/start");
    }

    private void message(int user, String text) {
        String json = """
                {"update_id":1,"message":{"message_id":1,"date":1,"from":{"id":%d,"first_name":"Demo"},
                "chat":{"id":%d,"type":"private"},"text":%s}}
                """.formatted(user, user, BotUtils.toJson(text));
        updates.process(List.of(BotUtils.parseUpdate(json)));
    }

    private void click(int user, String callback) {
        click(user, callback, user, "private");
    }

    private void click(int user, String callback, long chatId, String chatType) {
        String json = """
                {"update_id":2,"callback_query":{"id":"a","from":{"id":%d,"first_name":"Demo"},"data":%s,
                "message":{"message_id":2,"date":1,"chat":{"id":%d,"type":"%s"}}}}
                """.formatted(user, BotUtils.toJson(callback), chatId, chatType);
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
