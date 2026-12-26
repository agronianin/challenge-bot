package su.msk.nlx2.challengebot.service.bot.callback.admin;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.CallbackQuery;
import com.pengrad.telegrambot.request.AnswerCallbackQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ChallengeAdminService;
import su.msk.nlx2.challengebot.service.DailyRunner;
import su.msk.nlx2.challengebot.service.bot.conversation.MenuDialog;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.update.PrivateChatUpdateHandler;

@Component
@RequiredArgsConstructor
public class ChallengeAdministrationActionHandler {
    private static final String UNAVAILABLE = "admin.challenge.admin_unavailable";

    private final TelegramBot bot;
    private final BotMessages messages;
    private final ChallengeAdminService challenges;
    private final DailyRunner dailyRunner;
    private final MenuDialog dialog;
    private final AdminKeyboardFactory keyboard;
    private final PrivateChatUpdateHandler privateChat;

    public void handle(CallbackQuery callback, TgUser user) {
        String[] parts = callback.data().split(":", -1);
        int programId = parts.length == 3 ? parseId(parts[2]) : -1;
        if (programId <= 0) {
            showResult(callback, user, UNAVAILABLE);
            return;
        }
        switch (parts[1]) {
            case "adopt" -> {
                ProgramActionResult result = dailyRunner.adoptProgram(programId, user);
                showResult(callback, user, result == ProgramActionResult.SUCCESS ? "admin.challenge.adopted" : UNAVAILABLE);
            }
            case "appoint" -> {
                if (!challenges.canAppointAdministrators(programId, user)) {
                    showResult(callback, user, UNAVAILABLE);
                    return;
                }
                bot.execute(new AnswerCallbackQuery(callback.id()));
                dialog.begin(
                        user.getTgId(),
                        callback.maybeInaccessibleMessage().messageId(),
                        user.getLocale(),
                        ConversationStep.ADD_CHALLENGE_ADMIN_AWAIT_USER,
                        messages.text(user.getLocale(), "admin.challenge.appoint_select", programId),
                        keyboard.addChallengeAdminKeyboard(user.getLocale(), programId)
                ).ifPresent(session -> session.setChallengeAdminProgramId(programId));
            }
            default -> showResult(callback, user, UNAVAILABLE);
        }
    }

    private void showResult(CallbackQuery callback, TgUser user, String key) {
        String text = messages.text(user.getLocale(), key);
        bot.execute(new AnswerCallbackQuery(callback.id()).text(text));
        privateChat.showManageChallenges(user.getTgId(), callback.maybeInaccessibleMessage().messageId(), user, text);
    }

    private int parseId(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException exception) {
            return -1;
        }
    }
}
