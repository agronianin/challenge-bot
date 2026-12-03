package su.msk.nlx2.challengebot.service.bot.message.admin;

import su.msk.nlx2.challengebot.service.bot.message.MessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;
import su.msk.nlx2.challengebot.service.bot.message.MessageParsingUtils;

import lombok.RequiredArgsConstructor;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.service.BotMessages;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AdminAwaitDifficultyMessageHandler extends MessageHandler {
    private final MessageSender messageSender;
    private final BotMessages botMessages;
    private final ConversationService conversationService;
    private final AdminKeyboardFactory adminKeyboardFactory;

    @Override
    public ConversationStep getStep() {
        return ConversationStep.CREATE_CHALLENGE_AWAIT_DIFFICULTY;
    }

    @Override
    public void handle(MessageHandlerContext context) {
        Integer value = MessageParsingUtils.parsePositiveInteger(context.text());
        if (value == null || value > 5) {
            messageSender.sendText(
                    context.privateChatId(),
                    botMessages.text(context.locale(), "challenge.create.invalid_difficulty"),
                    adminKeyboardFactory.difficultyKeyboard(context.locale())
            );
            return;
        }
        ConversationSession session = conversationService.find(context.tgUserId()).orElseThrow();
        session.setDifficulty(value);
        session.setStep(ConversationStep.CREATE_CHALLENGE_AWAIT_TYPES_PER_DAY);
        messageSender.sendText(
                context.privateChatId(),
                botMessages.text(context.locale(), "challenge.create.ask_types_per_day"),
                adminKeyboardFactory.cancelOnly(context.locale())
        );
    }
}
