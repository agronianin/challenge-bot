package su.msk.nlx2.challengebot.service.bot.callback.admin;

import com.pengrad.telegrambot.model.request.ReplyKeyboardMarkup;
import org.springframework.beans.factory.annotation.Autowired;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.bot.conversation.MenuDialog;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;

public abstract class AdminMenuActionHandler {
    private MenuDialog dialog;
    private BotMessages botMessages;
    protected AdminKeyboardFactory adminKeyboardFactory;

    @Autowired
    protected void register(
            AdminMenuActionHandlerProvider provider,
            MenuDialog dialog,
            BotMessages botMessages,
            AdminKeyboardFactory adminKeyboardFactory
    ) {
        this.dialog = dialog;
        this.botMessages = botMessages;
        this.adminKeyboardFactory = adminKeyboardFactory;
        provider.register(this);
    }

    protected void startConversation(AdminMenuActionContext context, ConversationStep step, String textKey, ReplyKeyboardMarkup keyboard) {
        String prompt = botMessages.text(context.getLocale(), textKey);
        dialog.begin(context.privateChatId(), context.messageId(), context.getLocale(), step, prompt, keyboard);
    }

    public abstract String callbackData();

    public abstract void handle(AdminMenuActionContext context);
}
