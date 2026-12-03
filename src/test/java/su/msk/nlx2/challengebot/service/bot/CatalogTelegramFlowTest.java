package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.model.request.ReplyKeyboardMarkup;
import com.pengrad.telegrambot.model.request.ReplyKeyboardRemove;
import com.pengrad.telegrambot.utility.BotUtils;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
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
import su.msk.nlx2.challengebot.service.UserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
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

    // Участник открывает карточку. Администратор выключает упражнение, и устаревшая кнопка участника больше его не открывает.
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
        String json = """
                {"update_id":2,"callback_query":{"id":"a","from":{"id":%d,"first_name":"Demo"},"data":%s,
                "message":{"message_id":2,"date":1,"chat":{"id":%d,"type":"private"}}}}
                """.formatted(user, BotUtils.toJson(callback), user);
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
