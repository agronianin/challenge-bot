package su.msk.nlx2.challengebot.service.bot.update;

import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.ResourceBundleMessageSource;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ChallengeAdminService;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.UserKeyboardFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// Проверяем замену административных экранов и возврат из пустого списка.
@ExtendWith(MockitoExtension.class)
class AdminMenuNavigationTest {
    @Mock
    private MessageSender sender;
    @Mock
    private ChallengeAdminService challenges;
    @Spy
    private BotMessages messages = new BotMessages(testMessageSource(), null);
    @Spy
    private AdminKeyboardFactory keyboards = new AdminKeyboardFactory(messages);
    @InjectMocks
    private PrivateChatUpdateHandler privateChat;

    // Пустой список заменяет открытое меню. Подпись и действие кнопки возврата указывают на раздел администратора.
    @Test
    void updatesExistingMenuWithBackButtonWhenNoChallenges() {
        TgUser admin = new TgUser();
        admin.setLocale(Locale.forLanguageTag("ru"));
        when(challenges.findManageablePrograms(admin)).thenReturn(List.of());
        String text = "📋 Список челленджей\n\nПока нет челленджей для управления.";
        when(sender.editText(eq(12L), eq(34), eq(text), any())).thenReturn(true);

        privateChat.showManageChallenges(12L, 34, admin);

        ArgumentCaptor<InlineKeyboardMarkup> keyboard = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editText(eq(12L), eq(34), eq(text), keyboard.capture());
        InlineKeyboardButton back = keyboard.getValue().inlineKeyboard()[0][0];
        assertEquals("⚙️ Администрирование", back.text());
        assertEquals(UserKeyboardFactory.USER_MENU_OPEN_ADMIN_SECTION_CALLBACK, back.callbackData());
        verifyNoMoreInteractions(sender);
    }

    // Если исходное сообщение нельзя изменить, подтверждение приходит один раз отдельным сообщением.
    @Test
    void sendsOneConfirmationWhenMessageCannotBeEdited() {
        String text = "🗑️ Delete challenge #5?";
        when(sender.sendTextWithResult(eq(12L), eq(text), any())).thenReturn(new SentMessageInfo(35, null));
        when(sender.deleteMessage(12L, 34)).thenReturn(true);

        privateChat.showDeleteChallengeConfirmation(12L, 34, Locale.ENGLISH, 5);

        verify(sender).editText(eq(12L), eq(34), eq(text), any());
        ArgumentCaptor<InlineKeyboardMarkup> keyboard = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).sendTextWithResult(eq(12L), eq(text), keyboard.capture());
        assertEquals("🗑️ Delete", keyboard.getValue().inlineKeyboard()[0][0].text());
        assertEquals("Cancel", keyboard.getValue().inlineKeyboard()[0][1].text());
        verify(sender).deleteMessage(12L, 34);
        verifyNoMoreInteractions(sender);
    }

    private static ResourceBundleMessageSource testMessageSource() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages/messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        return source;
    }
}
