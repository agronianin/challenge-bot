package su.msk.nlx2.challengebot.service.bot.update;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.ForceReply;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.model.request.ReplyKeyboardMarkup;
import com.pengrad.telegrambot.model.request.ReplyKeyboardRemove;
import com.pengrad.telegrambot.utility.BotUtils;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.UpdateHandler;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.UserKeyboardFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Проверяем переходы между исходным меню, вводом с клавиатуры и результатом в личной переписке.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class MenuTelegramFlowTest {
    @TempDir
    static Path databaseDirectory;

    @Autowired private UpdateHandler updates;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ConversationService conversations;
    @MockitoBean private TelegramBot bot;
    @MockitoBean private MessageSender sender;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + databaseDirectory.resolve("menus.sqlite"));
        registry.add("challenge.bot.token", () -> "");
    }

    // После выбора языка и удаления последнего напоминания бот возвращает меню в том же сообщении с результатом операции.
    @Test
    void showsTheSelectedLanguageAndRemovesDeletedReminderButtonsInPlace() {
        jdbc.update("INSERT INTO tg_user(id, tg_id, max_pull_ups, max_push_ups) VALUES (10, 10, 5, 15)");
        jdbc.update("INSERT INTO user_reminder(id, user_id, remind_time) VALUES (32, 10, '12:30')");
        when(sender.editText(eq(10L), eq(41), anyString(), any())).thenReturn(true);

        click(10, UserKeyboardFactory.USER_MENU_CHANGE_LANGUAGE_CALLBACK);
        click(10, "set_locale:en");
        verify(sender).editText(eq(10L), eq(41), contains("Language set to English."), any());
        click(10, UserKeyboardFactory.USER_MENU_SHOW_REMINDERS_CALLBACK);
        verify(sender).editText(eq(10L), eq(41), contains("12:30"), any());
        click(10, "delete_reminder:32");

        // Сохранённое изменение видно и в SQLite, и в наборе доступных действий на последнем экране.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_reminder WHERE user_id = 10", Integer.class)).isZero();
        ArgumentCaptor<InlineKeyboardMarkup> keyboard = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editText(eq(10L), eq(41), contains("Reminder deleted."), keyboard.capture());
        assertThat(callbacks(keyboard.getValue())).contains(UserKeyboardFactory.USER_MENU_ADD_REMINDER_CALLBACK).doesNotContain("delete_reminder:32");
        verify(sender, never()).sendText(eq(10L), anyString(), any(InlineKeyboardMarkup.class));
    }

    // Отказ в доставке запроса сохраняет рабочее меню. После повтора бот закрывает его, снимает клавиатуру ввода и оставляет результат.
    @Test
    void retiresMenuOnlyAfterDeliveryAndKeepsTheSavedValue() {
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups) VALUES (11, 5, 15)");
        when(sender.sendTextWithResult(eq(11L), anyString(), any(ReplyKeyboardMarkup.class)))
                .thenReturn(new SentMessageInfo(null, null), new SentMessageInfo(42, null));
        click(11, UserKeyboardFactory.USER_MENU_SET_MAX_PULL_UPS_CALLBACK);
        assertThat(conversations.find(11L)).isEmpty();
        verify(sender, never()).deleteMessage(11L, 41);

        // Удалить старое сообщение Telegram не разрешил. Достаточно убрать с него устаревшие кнопки.
        click(11, UserKeyboardFactory.USER_MENU_SET_MAX_PULL_UPS_CALLBACK);
        verify(sender).clearInlineKeyboard(11L, 41);
        click(11, UserKeyboardFactory.USER_MENU_SET_MAX_PUSH_UPS_CALLBACK);
        assertThat(conversations.find(11L).orElseThrow().getStep()).isEqualTo(ConversationStep.AWAIT_MAX_PULL_UPS);
        message(11, "\"text\": \"8\"");
        assertThat(conversations.find(11L)).isEmpty();
        verify(sender).sendText(eq(11L), contains("Сохранил максимум подтягиваний: 8"), any(ReplyKeyboardRemove.class));
        verify(sender).sendText(eq(11L), contains("Главное меню"), any(InlineKeyboardMarkup.class));
    }

    // Если права отозваны до выбора нового администратора, прежняя клавиатура закрывается без назначения.
    @Test
    void dropsOutstandingAdminSelectionWhenTheRoleChanges() {
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups, role) VALUES (12, 5, 15, 'ADMIN')");
        when(sender.sendTextWithResult(eq(12L), anyString(), any(ReplyKeyboardMarkup.class))).thenReturn(new SentMessageInfo(42, null));
        click(12, AdminKeyboardFactory.ADMIN_MENU_ADD_ADMIN_CALLBACK);
        assertThat(conversations.find(12L).orElseThrow().getStep()).isEqualTo(ConversationStep.ADD_ADMIN_AWAIT_USER);

        // Telegram всё ещё может прислать ответ от клавиатуры, которую пользователь успел открыть до потери роли.
        jdbc.update("UPDATE tg_user SET role = 'USER' WHERE tg_id = 12");
        message(12, "\"users_shared\":{\"request_id\":1001,\"users\":[{\"user_id\":13}]}");
        assertThat(conversations.find(12L)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tg_user WHERE tg_id = 13", Integer.class)).isZero();
        verify(sender).sendText(eq(12L), contains("нужны права администратора"), any(ReplyKeyboardRemove.class));
    }

    // Переход в мастер из другого сообщения закрывает редактор, его запрос и связанную с ним карточку.
    @Test
    void closesTheCatalogEditorBeforeStartingAnotherDialog() {
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups, role) VALUES (14, 5, 15, 'ADMIN')");
        jdbc.update("INSERT INTO exercise(id, name, base_reps) VALUES (11, 'Тяга', 5)");
        when(sender.editText(eq(14L), anyInt(), anyString(), any())).thenReturn(true);
        when(sender.sendTextWithResult(eq(14L), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(42, null));
        when(sender.sendTextWithResult(eq(14L), anyString(), any(ForceReply.class))).thenReturn(new SentMessageInfo(43, null));
        when(sender.sendTextWithResult(eq(14L), anyString(), any(ReplyKeyboardMarkup.class))).thenReturn(new SentMessageInfo(44, null));
        when(sender.deleteMessage(eq(14L), anyInt())).thenReturn(true);

        // Запрос комментария остаётся открытым, пока администратор нажимает кнопку в старом административном меню.
        click(14, "xca:card:11:all:0");
        click(14, "xed:open:11");
        String token = conversations.find(14L).orElseThrow().getExerciseEdit().token();
        click(14, 42, "xed:" + token + ":comment");
        click(14, 38, AdminKeyboardFactory.ADMIN_MENU_START_CHALLENGE_CALLBACK);

        assertThat(conversations.find(14L).orElseThrow().getStep()).isEqualTo(ConversationStep.CREATE_CHALLENGE_AWAIT_CHAT);
        // Кнопки старого меню и редактора, запрос ответа и карточка каталога больше не активны.
        for (int messageId : List.of(38, 41, 42, 43)) {
            verify(sender).deleteMessage(14L, messageId);
        }
    }

    // Вступление подтверждается в личке. Групповая кнопка доступна остальным, а после выхода личная кнопка «Сдаюсь» исчезает.
    @Test
    void keepsSharedJoinButtonAndUpdatesPrivateParticipationMenu() {
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups) VALUES (15, 5, 15)");
        jdbc.update("INSERT INTO chat(tg_chat_id, title) VALUES (-15, 'Группа')");
        jdbc.update("""
                INSERT INTO program(id, chat_tg_id, days_total, start_date, post_time, timezone, status)
                VALUES (20, -15, 1, '2099-01-01', '12:00', 'UTC', 'SCHEDULED')
                """);
        when(sender.editText(eq(15L), eq(41), anyString(), any())).thenReturn(true);
        String join = """
                {"update_id":3,"callback_query":{"id":"b","from":{"id":15,"first_name":"Demo"},"data":"join_challenge:20",
                "message":{"message_id":25,"date":1,"chat":{"id":-15,"type":"supergroup"}}}}
                """;

        updates.process(List.of(BotUtils.parseUpdate(join)));
        verify(sender, never()).clearInlineKeyboard(-15L, 25);
        verify(sender, never()).deleteMessage(-15L, 25);
        verify(sender, never()).editText(eq(-15L), eq(25), anyString(), any());
        ArgumentCaptor<InlineKeyboardMarkup> joined = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).sendText(eq(15L), contains("Ты участвуешь"), joined.capture());
        assertThat(callbacks(joined.getValue())).contains(UserKeyboardFactory.USER_MENU_GIVE_UP_CALLBACK);

        // В том же личном меню пользователь видит результат и только актуальные действия.
        click(15, UserKeyboardFactory.USER_MENU_GIVE_UP_CALLBACK);
        ArgumentCaptor<InlineKeyboardMarkup> ended = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editText(eq(15L), eq(41), contains("Участие завершено."), ended.capture());
        assertThat(callbacks(ended.getValue())).doesNotContain(UserKeyboardFactory.USER_MENU_GIVE_UP_CALLBACK);
        assertThat(jdbc.queryForObject("SELECT active FROM program_participant WHERE program_id = 20", Boolean.class)).isFalse();
    }

    // На время перевыкладки бот убирает кнопки. Если группа отклонила сообщение, администратор видит ошибку и может повторить попытку.
    @Test
    void restoresTheManagementMenuIfTheGroupRejectsReposting() {
        jdbc.update("INSERT INTO tg_user(tg_id, max_pull_ups, max_push_ups, role) VALUES (16, 5, 15, 'ADMIN')");
        jdbc.update("INSERT INTO chat(tg_chat_id, title) VALUES (-16, 'Группа для проверки')");
        jdbc.update("""
                INSERT INTO program(id, chat_tg_id, days_total, start_date, post_time, timezone, status, rest_day_frequency)
                VALUES (21, -16, 2, '2026-01-01', '12:00', 'UTC', 'PAUSED', 1)
                """);
        jdbc.update("INSERT INTO program_day(id,program_id,day_index,date,status) VALUES (21,21,2,'2026-01-02','published')");
        when(sender.editText(eq(16L), eq(41), anyString(), any())).thenReturn(true);
        // Перевыкладываем выходной, для которого достаточно одного сообщения без видео. Telegram не вернул идентификатор.
        when(sender.sendTextWithResult(eq(-16L), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(null, null));
        String repost = AdminKeyboardFactory.CHALLENGE_REPUBLISH_LAST_DAY_CALLBACK_PREFIX + 21;
        click(16, repost);

        InOrder sent = inOrder(sender);
        ArgumentCaptor<InlineKeyboardMarkup> buttons = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        sent.verify(sender).editText(eq(16L), eq(41), contains("Обновляю публикацию"), buttons.capture());
        assertThat(callbacks(buttons.getValue())).isEmpty();
        sent.verify(sender).sendTextWithResult(eq(-16L), anyString(), any(InlineKeyboardMarkup.class));
        sent.verify(sender).editText(eq(16L), eq(41), contains("Не удалось завершить публикацию"), buttons.capture());
        assertThat(callbacks(buttons.getValue())).contains(repost);
    }

    private List<String> callbacks(InlineKeyboardMarkup keyboard) {
        return Arrays.stream(keyboard.inlineKeyboard()).flatMap(Arrays::stream).map(button -> button.callbackData()).toList();
    }

    private void click(int user, String callback) {
        click(user, 41, callback);
    }

    private void click(int user, int messageId, String callback) {
        String json = """
                {"update_id":1,"callback_query":{"id":"a","from":{"id":%d,"first_name":"Demo"},"data":%s,
                "message":{"message_id":%d,"date":1,"chat":{"id":%d,"type":"private"}}}}
                """.formatted(user, BotUtils.toJson(callback), messageId, user);
        updates.process(List.of(BotUtils.parseUpdate(json)));
    }

    private void message(int user, String content) {
        String json = """
                {"update_id":2,"message":{"message_id":43,"date":1,"from":{"id":%d,"first_name":"Demo"},
                "chat":{"id":%d,"type":"private"},%s}}
                """.formatted(user, user, content);
        updates.process(List.of(BotUtils.parseUpdate(json)));
    }
}
