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
import su.msk.nlx2.challengebot.service.bot.conversation.MenuDialog;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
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
    private final MenuDialog dialog;
    private final AdminKeyboardFactory adminKeyboardFactory;
    private final UserAwaitMaxPushUpsMessageHandler pushUpsHandler;

    @Override
    public ConversationStep getStep() {
        return ConversationStep.AWAIT_MAX_PULL_UPS;
    }

    public void start(long chatId, Integer menuId, Locale locale, boolean trainingOnboarding) {
        dialog.begin(
                chatId,
                menuId,
                locale,
                getStep(),
                botMessages.text(locale, "user.onboarding.max_pull_ups.measure"),
                adminKeyboardFactory.cancelOnly(locale)
        ).ifPresent(session -> session.setTrainingOnboarding(trainingOnboarding));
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
        String result = botMessages.text(context.locale(), "user.onboarding.max_pull_ups.saved", maxPullUps);
        if (trainingOnboarding && user.getMaxPushUps() == null) {
            messageSender.sendText(context.privateChatId(), result);
            pushUpsHandler.start(context.privateChatId(), null, context.locale());
            return;
        }
        dialog.finish(context, result);
    }
}
