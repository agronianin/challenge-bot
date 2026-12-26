package su.msk.nlx2.challengebot.service.bot.conversation;

import com.pengrad.telegrambot.model.request.ReplyKeyboardMarkup;
import com.pengrad.telegrambot.model.request.ReplyKeyboardRemove;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.UserKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;

@Component
@RequiredArgsConstructor
public class MenuDialog {
    private final ConversationService conversations;
    private final MessageSender sender;
    private final BotMessages messages;
    private final UserKeyboardFactory userKeyboards;
    private final AdminKeyboardFactory adminKeyboards;

    public Optional<ConversationSession> begin(
            long chatId,
            Integer menuId,
            Locale locale,
            ConversationStep step,
            String prompt,
            ReplyKeyboardMarkup keyboard
    ) {
        if (menuId == null) {
            sender.sendText(chatId, prompt, keyboard);
        } else {
            // Смена inline-меню на клавиатуру ввода требует нового сообщения. Сначала дожидаемся его доставки.
            SentMessageInfo sent = sender.sendTextWithResult(chatId, prompt, keyboard);
            if (sent.messageId() == null) {
                sender.sendText(chatId, messages.text(locale, "menu.prompt_failed"));
                return Optional.empty();
            }
            if (!sender.deleteMessage(chatId, menuId)) {
                sender.clearInlineKeyboard(chatId, menuId);
            }
        }
        return Optional.of(conversations.start(chatId, step));
    }

    public void finish(MessageHandlerContext context, String result) {
        sendResult(context, result);
        sender.sendText(
                context.privateChatId(),
                messages.text(context.locale(), "menu.main"),
                userKeyboards.mainMenu(context.locale(), context.admin(), context.activeParticipant())
        );
    }

    public void finishAdmin(MessageHandlerContext context, String result) {
        sendResult(context, result);
        Locale locale = context.locale();
        sender.sendText(context.privateChatId(), messages.text(locale, "menu.admin.section"), adminKeyboards.adminSectionMenu(locale));
    }

    private void sendResult(MessageHandlerContext context, String result) {
        conversations.clear(context.tgUserId());
        // Снятие клавиатуры ввода и inline-кнопки нельзя передать в одной разметке. Итог остаётся в истории при переходах по меню.
        sender.sendText(context.privateChatId(), result, new ReplyKeyboardRemove());
    }
}
