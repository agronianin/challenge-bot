package su.msk.nlx2.challengebot.service.bot.message.admin;

import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;
import su.msk.nlx2.challengebot.service.bot.message.MessageParsingUtils;

@Component
@RequiredArgsConstructor
public class AdminAwaitDailyGrowthMessageHandler extends MessageHandler {
    private final MessageSender messageSender;
    private final BotMessages botMessages;
    private final ConversationService conversationService;
    private final AdminKeyboardFactory adminKeyboardFactory;

    @Override
    public ConversationStep getStep() {
        return ConversationStep.CREATE_CHALLENGE_AWAIT_DAILY_GROWTH;
    }

    @Override
    public void handle(MessageHandlerContext context) {
        ConversationSession session = conversationService.find(context.tgUserId()).orElseThrow();
        BigDecimal value = MessageParsingUtils.parsePercent(context.text());
        if (value == null) {
            messageSender.sendText(
                    context.privateChatId(),
                    botMessages.text(context.locale(), "challenge.create.invalid_percent"),
                    adminKeyboardFactory.percentKeyboard(context.locale(), session.getDailyGrowthPercent())
            );
            return;
        }
        session.setDailyGrowthPercent(value);
        session.setStep(ConversationStep.CREATE_CHALLENGE_AWAIT_REST_ROLLBACK);
        messageSender.sendText(
                context.privateChatId(),
                botMessages.text(context.locale(), "challenge.create.ask_rest_rollback"),
                adminKeyboardFactory.percentKeyboard(context.locale(), session.getRestRollbackPercent())
        );
    }
}
