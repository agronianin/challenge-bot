package su.msk.nlx2.challengebot.service.bot.callback.admin;

import com.pengrad.telegrambot.model.request.Keyboard;
import org.springframework.beans.factory.annotation.Autowired;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;

public abstract class AdminMenuActionHandler {
    protected ConversationService conversationService;
    protected MessageSender messageSender;
    protected BotMessages botMessages;
    protected AdminKeyboardFactory adminKeyboardFactory;

    @Autowired
    protected void register(
            AdminMenuActionHandlerProvider adminMenuActionHandlerProvider,
            ConversationService conversationService,
            MessageSender messageSender,
            BotMessages botMessages,
            AdminKeyboardFactory adminKeyboardFactory
    ) {
        this.conversationService = conversationService;
        this.messageSender = messageSender;
        this.botMessages = botMessages;
        this.adminKeyboardFactory = adminKeyboardFactory;
        adminMenuActionHandlerProvider.register(this);
    }

    protected void startConversation(AdminMenuActionContext context, ConversationStep step, String textKey, Keyboard keyboard) {
        conversationService.start(context.user().getTgId(), step);
        long chatId = context.privateChatId();
        SentMessageInfo prompt = messageSender.sendTextWithResult(chatId, botMessages.text(context.getLocale(), textKey), keyboard);
        if (prompt.messageId() != null && context.messageId() != null && !messageSender.deleteMessage(chatId, context.messageId())) {
            messageSender.clearInlineKeyboard(chatId, context.messageId());
        }
    }

    public abstract String callbackData();

    public abstract void handle(AdminMenuActionContext context);
}
