package su.msk.nlx2.challengebot.service.bot.message.admin;

import com.pengrad.telegrambot.model.UsersShared;
import com.pengrad.telegrambot.model.request.ReplyKeyboardRemove;
import com.pengrad.telegrambot.model.shared.SharedUser;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ChallengeAdminService;
import su.msk.nlx2.challengebot.service.UserService;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;

@Component
@RequiredArgsConstructor
public class AdminAwaitChallengeAdminSelectionMessageHandler extends MessageHandler {
    private final ConversationService conversations;
    private final ChallengeAdminService challenges;
    private final UserService users;
    private final BotMessages messages;
    private final MessageSender sender;
    private final AdminKeyboardFactory keyboard;

    @Override
    public ConversationStep getStep() {
        return ConversationStep.ADD_CHALLENGE_ADMIN_AWAIT_USER;
    }

    @Override
    public void handle(MessageHandlerContext context) {
        if (context.privateChatId() != context.tgUserId()) {
            return;
        }
        Integer programId = conversations.find(context.tgUserId())
                .filter(session -> session.getStep() == getStep())
                .map(ConversationSession::getChallengeAdminProgramId)
                .orElse(null);
        TgUser actor = users.findByTgId(context.tgUserId()).orElse(null);
        if (programId == null || actor == null || !challenges.canAppointAdministrators(programId, actor)) {
            finish(context, "admin.challenge.admin_unavailable");
            return;
        }
        UsersShared selection = context.message().usersShared();
        SharedUser[] shared = selection == null ? null : selection.users();
        if (selection == null || !Objects.equals(selection.requestId(), AdminKeyboardFactory.challengeAdminRequestId(programId))
                || shared == null || shared.length != 1 || shared[0] == null || shared[0].userId() == null) {
            retry(context, programId, "admin.challenge.appoint_select");
            return;
        }
        ProgramActionResult result = challenges.appointAdministrator(programId, actor, shared[0].userId());
        switch (result) {
            case SUCCESS -> finish(context, "admin.challenge.appointed");
            case NO_CHANGES -> finish(context, "admin.challenge.already_admin");
            case NOT_FOUND -> retry(context, programId, "admin.challenge.appoint_invalid_user");
        }
    }

    private void retry(MessageHandlerContext context, int programId, String key) {
        sender.sendText(
                context.privateChatId(),
                messages.text(context.locale(), key, programId),
                keyboard.addChallengeAdminKeyboard(context.locale(), programId)
        );
    }

    private void finish(MessageHandlerContext context, String key) {
        conversations.clear(context.tgUserId(), getStep());
        sender.sendText(context.privateChatId(), messages.text(context.locale(), key), new ReplyKeyboardRemove());
    }
}
