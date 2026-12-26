package su.msk.nlx2.challengebot.service.bot.message.user;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.UserService;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.conversation.MenuDialog;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;
import su.msk.nlx2.challengebot.service.bot.message.MessageParsingUtils;

@Component
@RequiredArgsConstructor
public class UserAwaitMaxPushUpsMessageHandler extends MessageHandler {
    private final MessageSender messageSender;
    private final BotMessages botMessages;
    private final UserService userService;
    private final MenuDialog dialog;
    private final AdminKeyboardFactory adminKeyboardFactory;

    @Override
    public ConversationStep getStep() {
        return ConversationStep.AWAIT_MAX_PUSH_UPS;
    }

    public void start(long chatId, Integer menuId, Locale locale) {
        dialog.begin(
                chatId,
                menuId,
                locale,
                getStep(),
                botMessages.text(locale, "user.onboarding.max_push_ups.measure"),
                adminKeyboardFactory.cancelOnly(locale)
        );
    }

    @Override
    public void handle(MessageHandlerContext context) {
        Integer maxPushUps = MessageParsingUtils.parseNonNegativeInteger(context.text());
        if (maxPushUps == null) {
            messageSender.sendText(
                    context.privateChatId(),
                    botMessages.text(context.locale(), "user.onboarding.max_push_ups.invalid"),
                    adminKeyboardFactory.cancelOnly(context.locale())
            );
            return;
        }
        userService.setMaxPushUps(context.tgUserId(), maxPushUps);
        dialog.finish(context, botMessages.text(context.locale(), "user.onboarding.max_push_ups.saved", maxPushUps));
    }
}
