package su.msk.nlx2.challengebot.service.bot.message.user;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.TgUser;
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
public class UserAwaitMaxPushUpsMessageHandler extends MessageHandler {
    private final MessageSender messageSender;
    private final BotMessages botMessages;
    private final UserService userService;
    private final ConversationService conversationService;
    private final UserKeyboardFactory userKeyboardFactory;
    private final AdminKeyboardFactory adminKeyboardFactory;

    @Override
    public ConversationStep getStep() {
        return ConversationStep.AWAIT_MAX_PUSH_UPS;
    }

    public void start(long chatId, long tgUserId, Locale locale) {
        conversationService.start(tgUserId, getStep());
        messageSender.sendText(
                chatId,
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
        TgUser user = userService.setMaxPushUps(context.tgUserId(), maxPushUps);
        conversationService.clear(context.tgUserId(), getStep());
        messageSender.sendText(
                context.privateChatId(),
                botMessages.text(context.locale(), "user.onboarding.max_push_ups.saved", maxPushUps),
                adminKeyboardFactory.homeKeyboard(context.locale())
        );
        messageSender.sendText(
                context.privateChatId(),
                botMessages.text(context.locale(), "menu.main"),
                userKeyboardFactory.mainMenu(context.locale(), user.isAdmin(), context.activeParticipant())
        );
    }
}
