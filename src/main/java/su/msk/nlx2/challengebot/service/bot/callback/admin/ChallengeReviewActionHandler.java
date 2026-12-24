package su.msk.nlx2.challengebot.service.bot.callback.admin;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.CallbackQuery;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.request.AnswerCallbackQuery;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ChallengeReviewService;
import su.msk.nlx2.challengebot.service.DailyRunner;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeReviewKeyboard;

@Component
@RequiredArgsConstructor
public class ChallengeReviewActionHandler {
    private static final String UNAVAILABLE = "challenge.review.unavailable";

    private final TelegramBot bot;
    private final BotMessages messages;
    private final ChallengeReviewService reviews;
    private final DailyRunner dailyRunner;
    private final MessageSender sender;
    private final ChallengeReviewKeyboard keyboard;

    public void handle(CallbackQuery callback, TgUser user) {
        String[] parts = callback.data().split(":", -1);
        if (parts.length < 4 || parts.length > 5) {
            answer(callback, user, UNAVAILABLE);
            return;
        }
        int targetId = parseNumber(parts[1]);
        int revision = parseNumber(parts[2]);
        if (targetId <= 0 || revision < 0) {
            answer(callback, user, UNAVAILABLE);
            return;
        }
        if (parts.length == 4 && (parts[3].equals("saying_next") || parts[3].equals("saying_approve"))) {
            boolean approve = parts[3].equals("saying_approve");
            ProgramActionResult result = dailyRunner.reviewSaying(targetId, revision, approve, user);
            String key = switch (result) {
                case SUCCESS -> approve ? "challenge.saying.approved" : null;
                case NO_CHANGES -> "challenge.saying.approved";
                case NOT_FOUND -> "challenge.saying.stale";
            };
            answer(callback, user, key);
            if (result == ProgramActionResult.SUCCESS) {
                dailyRunner.refreshSayingPreviews(targetId);
            }
            return;
        }
        handleExercise(callback, user, parts, targetId, revision);
    }

    private void handleExercise(CallbackQuery callback, TgUser user, String[] parts, int assignmentId, int revision) {
        if (parts.length == 4 && parts[3].equals("approve")) {
            ProgramActionResult result = dailyRunner.approveReview(assignmentId, revision, user);
            String key = switch (result) {
                case SUCCESS -> "challenge.review.approved";
                case NO_CHANGES -> "challenge.review.already_approved";
                case NOT_FOUND -> UNAVAILABLE;
            };
            answer(callback, user, key);
            return;
        }
        if (parts.length == 4 && parts[3].equals("options")) {
            showOptions(callback, user, assignmentId, revision, null);
            return;
        }
        int option = parts.length == 5 ? parseNumber(parts[4]) : -1;
        if (parts[3].equals("page") && option >= 0) {
            showOptions(callback, user, assignmentId, revision, option);
        } else if (parts[3].equals("choose") && option > 0) {
            ProgramActionResult result = dailyRunner.replaceReview(assignmentId, revision, option, user);
            answer(callback, user, result == ProgramActionResult.SUCCESS ? "challenge.review.replaced" : UNAVAILABLE);
            if (result == ProgramActionResult.SUCCESS) {
                sender.clearInlineKeyboard(user.getTgId(), callback.maybeInaccessibleMessage().messageId());
            }
        } else {
            answer(callback, user, UNAVAILABLE);
        }
    }

    private void showOptions(CallbackQuery callback, TgUser user, int assignmentId, int revision, Integer page) {
        List<Exercise> options = reviews.replacementOptions(assignmentId, revision, user);
        if (options.isEmpty()) {
            answer(callback, user, "challenge.review.no_replacements");
            return;
        }
        answer(callback, user, null);
        String text = messages.text(user.getLocale(), "challenge.review.choose_replacement");
        InlineKeyboardMarkup markup = keyboard.replacementOptions(user.getLocale(), assignmentId, revision, options, page == null ? 0 : page);
        if (page != null && sender.editText(user.getTgId(), callback.maybeInaccessibleMessage().messageId(), text, markup)) {
            return;
        }
        sender.sendText(user.getTgId(), text, markup);
    }

    private void answer(CallbackQuery callback, TgUser user, String key) {
        AnswerCallbackQuery response = new AnswerCallbackQuery(callback.id());
        if (key != null) {
            response.text(messages.text(user.getLocale(), key));
        }
        bot.execute(response);
    }

    private int parseNumber(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            return -1;
        }
    }
}
