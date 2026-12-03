package su.msk.nlx2.challengebot.service.bot.message.user;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.UserService;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.UserKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;
import su.msk.nlx2.challengebot.service.bot.message.MessageParsingUtils;

@Component
@RequiredArgsConstructor
public class UserAwaitMaxPullUpsMessageHandler extends MessageHandler {
    private final MessageSender messageSender;
    private final BotMessages botMessages;
    private final UserService userService;
    private final ConversationService conversationService;
    private final UserKeyboardFactory userKeyboardFactory;
    private final AdminKeyboardFactory adminKeyboardFactory;
    private final UserAwaitMaxPushUpsMessageHandler pushUpsHandler;

    @Override
    public ConversationStep getStep() {
        return ConversationStep.AWAIT_MAX_PULL_UPS;
    }

    public void start(long chatId, long tgUserId, Locale locale, boolean trainingOnboarding) {
        conversationService.start(tgUserId, getStep()).setTrainingOnboarding(trainingOnboarding);
        messageSender.sendText(
                chatId,
                botMessages.text(locale, "user.onboarding.max_pull_ups.measure"),
                adminKeyboardFactory.cancelOnly(locale)
        );
    }

    @Override
    public void handle(MessageHandlerContext context) {
        Integer maxPullUps = MessageParsingUtils.parseNonNegativeInteger(context.text());
        if (maxPullUps == null) {
            messageSender.sendText(
                    context.privateChatId(),
                    botMessages.text(context.locale(), "user.onboarding.max_pull_ups.invalid"),
                    adminKeyboardFactory.cancelOnly(context.locale())
            );
            return;
        }
        boolean trainingOnboarding = conversationService.find(context.tgUserId()).map(ConversationSession::isTrainingOnboarding).orElse(false);
        TgUser user = userService.setMaxPullUps(context.tgUserId(), maxPullUps);
        conversationService.clear(context.tgUserId(), getStep());
        if (trainingOnboarding && user.getMaxPushUps() == null) {
            messageSender.sendText(context.privateChatId(), botMessages.text(context.locale(), "user.onboarding.max_pull_ups.saved", maxPullUps));
            pushUpsHandler.start(context.privateChatId(), context.tgUserId(), context.locale());
            return;
        }
        messageSender.sendText(
                context.privateChatId(),
                botMessages.text(context.locale(), "user.onboarding.max_pull_ups.saved", maxPullUps),
                adminKeyboardFactory.homeKeyboard(context.locale())
        );
        messageSender.sendText(
                context.privateChatId(),
                botMessages.text(context.locale(), "menu.main"),
                userKeyboardFactory.mainMenu(context.locale(), user.isAdmin(), context.activeParticipant())
        );
    }
}
