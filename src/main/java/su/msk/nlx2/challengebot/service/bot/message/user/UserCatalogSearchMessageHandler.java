package su.msk.nlx2.challengebot.service.bot.message.user;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.message.CatalogPosition;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogBrowser;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;

@Component
@RequiredArgsConstructor
public class UserCatalogSearchMessageHandler extends MessageHandler {
    private final ConversationService conversations;
    private final ExerciseCatalogBrowser browser;
    private final MessageSender sender;

    @Override
    public ConversationStep getStep() {
        return ConversationStep.CATALOG_SEARCH;
    }

    @Override
    public void handle(MessageHandlerContext context) {
        long chatId = context.privateChatId();
        ConversationSession session = conversations.find(context.tgUserId()).filter(value -> value.getStep() == getStep()).orElse(null);
        if (session == null) {
            return;
        }
        CatalogPosition position = session.getCatalogSearchPosition();
        String query = context.text();
        if (query == null || query.isBlank() || query.length() > 200) {
            browser.showSearchPrompt(chatId, context.locale(), position, true);
            return;
        }
        conversations.clear(context.tgUserId(), getStep());
        browser.search(chatId, context.locale(), context.admin(), position.type(), query);
        sender.deleteMessage(chatId, context.message().messageId());
    }
}
