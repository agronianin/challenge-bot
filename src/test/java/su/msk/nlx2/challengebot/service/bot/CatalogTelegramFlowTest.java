package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

// Проходит путь от Telegram update до SQLite с реальной маршрутизацией и локализацией кнопок.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CatalogTelegramFlowTest {
    @TempDir
    static Path databaseDirectory;

    @Autowired private UpdateHandler updates;
    @Autowired private JdbcTemplate jdbc;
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
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, role) VALUES (41, 5, 'USER'), (42, 10, 'ADMIN')");
        jdbc.update("INSERT INTO exercise(id, name, base_reps) VALUES (71, 'Тестовое движение', 8)");
        doAnswer(call -> {
            keyboard = call.getArgument(2);
            return null;
        }).when(sender).sendText(anyLong(), anyString(), any(InlineKeyboardMarkup.class));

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

    private void start(int user) {
        String json = """
                {"update_id":1,"message":{"message_id":1,"date":1,"from":{"id":%d,"first_name":"Demo"},
                "chat":{"id":%d,"type":"private"},"text":"/start"}}
                """.formatted(user, user);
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
