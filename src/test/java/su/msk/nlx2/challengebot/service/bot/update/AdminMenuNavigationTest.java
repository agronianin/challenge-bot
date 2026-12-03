package su.msk.nlx2.challengebot.service.bot.update;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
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
    private BotMessages messages;
    @Mock
    private ChallengeAdminService challenges;
    @Spy
    private AdminKeyboardFactory keyboards = new AdminKeyboardFactory(new BotMessages(testMessageSource(), null));
    @InjectMocks
    private PrivateChatUpdateHandler privateChat;

    // Пустой список заменяет открытое меню и сохраняет кнопку возврата в раздел администратора.
    @Test
    void updatesExistingMenuWithBackButtonWhenNoChallenges() {
        when(challenges.findManageablePrograms()).thenReturn(List.of());
        when(messages.text(Locale.ROOT, "admin.challenge.list.empty")).thenReturn("Список пуст");
        when(sender.editText(eq(12L), eq(34), eq("Список пуст"), any())).thenReturn(true);

        privateChat.showManageChallenges(12L, 34, Locale.ROOT);

        ArgumentCaptor<InlineKeyboardMarkup> keyboard = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(sender).editText(eq(12L), eq(34), eq("Список пуст"), keyboard.capture());
        assertEquals(UserKeyboardFactory.USER_MENU_OPEN_ADMIN_SECTION_CALLBACK, keyboard.getValue().inlineKeyboard()[0][0].callbackData());
        verifyNoMoreInteractions(sender);
    }

    // Если исходное сообщение нельзя изменить, подтверждение приходит один раз отдельным сообщением.
    @Test
    void sendsOneConfirmationWhenMessageCannotBeEdited() {
        when(messages.text(Locale.ROOT, "admin.challenge.delete.confirm", 5)).thenReturn("Удалить челлендж?");
        when(sender.sendTextWithResult(eq(12L), eq("Удалить челлендж?"), any())).thenReturn(new SentMessageInfo(35, null));
        when(sender.deleteMessage(12L, 34)).thenReturn(true);

        privateChat.showDeleteChallengeConfirmation(12L, 34, Locale.ROOT, 5);

        verify(sender).editText(eq(12L), eq(34), eq("Удалить челлендж?"), any());
        verify(sender).sendTextWithResult(eq(12L), eq("Удалить челлендж?"), any());
        verify(sender).deleteMessage(12L, 34);
        verifyNoMoreInteractions(sender);
    }

    private static StaticMessageSource testMessageSource() {
        StaticMessageSource source = new StaticMessageSource();
        source.setUseCodeAsDefaultMessage(true);
        return source;
    }
}
