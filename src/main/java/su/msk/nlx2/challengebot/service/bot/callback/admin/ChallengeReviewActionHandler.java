package su.msk.nlx2.challengebot.service.bot.callback.admin;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.CallbackQuery;
import com.pengrad.telegrambot.request.AnswerCallbackQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ChallengeReviewService;
import su.msk.nlx2.challengebot.service.DailyRunner;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogEditor;

@Component
@RequiredArgsConstructor
public class ChallengeReviewActionHandler {
    private static final String UNAVAILABLE = "challenge.review.unavailable";

    private final TelegramBot bot;
    private final BotMessages messages;
    private final ChallengeReviewService reviews;
    private final DailyRunner dailyRunner;
    private final MessageSender sender;
    private final ExerciseCatalogEditor editor;

    public void handle(CallbackQuery callback, TgUser user) {
        String[] parts = callback.data().split(":", -1);
        if (parts.length < 4 || parts.length > 5) {
            answer(callback, user, UNAVAILABLE);
            return;
        }
        int dayId = parseNumber(parts[1]);
        int revision = parseNumber(parts[2]);
        int messageId = callback.maybeInaccessibleMessage().messageId();
        String action = parts[3];
        if (dayId <= 0 || revision < 0) {
            answer(callback, user, UNAVAILABLE);
            return;
        }
        if (parts.length == 5 && action.equals("edit")) {
            DayExercise entry = reviews.findCard(dayId, revision, messageId, parseNumber(parts[4]), user).orElse(null);
            if (entry == null) {
                staleWorkout(callback, user, dayId, messageId);
                return;
            }
            answer(callback, user, null);
            editor.openForReview(user, entry, messageId);
            return;
        }
        if (parts.length == 4 && (action.equals("confirm") || action.equals("next"))) {
            boolean approve = action.equals("confirm");
            ProgramActionResult result = dailyRunner.reviewWorkout(dayId, revision, messageId, user, approve);
            if (result == ProgramActionResult.NOT_FOUND) {
                staleWorkout(callback, user, dayId, messageId);
                return;
            }
            String key = result == ProgramActionResult.NO_CHANGES ? "challenge.review.already_approved" : "challenge.review.approved";
            answer(callback, user, approve ? key : null);
            dailyRunner.refreshExercisePreviews(dayId);
            return;
        }
        if (parts.length == 4 && (action.equals("saying_next") || action.equals("saying_approve"))) {
            boolean approve = action.equals("saying_approve");
            ProgramActionResult result = dailyRunner.reviewSaying(dayId, revision, approve, user);
            String key = switch (result) {
                case SUCCESS -> approve ? "challenge.saying.approved" : null;
                case NO_CHANGES -> "challenge.saying.approved";
                case NOT_FOUND -> "challenge.saying.stale";
            };
            answer(callback, user, key);
            if (result != ProgramActionResult.NOT_FOUND) {
                dailyRunner.refreshSayingPreviews(dayId);
            } else if (dailyRunner.isLegacySayingPreview(dayId, messageId, user)) {
                sender.clearInlineKeyboard(user.getTgId(), messageId);
            }
            return;
        }
        // Кнопки отдельных упражнений до V9 содержали ID назначения вместо ID дня.
        answer(callback, user, UNAVAILABLE);
        sender.clearInlineKeyboard(user.getTgId(), messageId);
    }

    private void staleWorkout(CallbackQuery callback, TgUser user, int dayId, int messageId) {
        answer(callback, user, UNAVAILABLE);
        // Запоздалое нажатие может относиться к тому же сообщению с уже обновлёнными кнопками.
        if (reviews.canRefresh(dayId, messageId, user)) {
            dailyRunner.refreshExercisePreviews(dayId);
        } else {
            sender.clearInlineKeyboard(user.getTgId(), messageId);
        }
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
