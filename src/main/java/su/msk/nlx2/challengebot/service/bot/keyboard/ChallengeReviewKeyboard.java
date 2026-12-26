package su.msk.nlx2.challengebot.service.bot.keyboard;

import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.WorkoutReview;
import su.msk.nlx2.challengebot.service.BotMessages;

@Component
@RequiredArgsConstructor
public class ChallengeReviewKeyboard {
    public static final String PREFIX = "review:";

    private final BotMessages messages;

    public InlineKeyboardMarkup sayingActions(Locale locale, int dayId, int revision) {
        String scope = PREFIX + dayId + ":" + revision + ":";
        return new InlineKeyboardMarkup(
                new InlineKeyboardButton(messages.text(locale, "challenge.saying.next")).callbackData(scope + "saying_next"),
                new InlineKeyboardButton(messages.text(locale, "challenge.review.approve_button")).callbackData(scope + "saying_approve")
        );
    }

    public InlineKeyboardMarkup workout(Locale locale, WorkoutReview review, int revision) {
        String scope = PREFIX + review.day().getId() + ":" + revision + ":";
        InlineKeyboardMarkup buttons = new InlineKeyboardMarkup();
        if (!review.approved() && review.canApprove()) {
            buttons.addRow(new InlineKeyboardButton(messages.text(locale, "challenge.review.approve_button")).callbackData(scope + "confirm"));
        }
        int number = 1;
        for (DayExercise entry : review.assignments()) {
            String name = entry.getExercise().getName();
            if (!Boolean.TRUE.equals(entry.getExercise().getEnabled())) {
                name = messages.text(locale, "catalog.inactive_button", name);
            }
            String label = messages.text(locale, "challenge.review.edit_slot", number++, name);
            buttons.addRow(new InlineKeyboardButton(label).callbackData(scope + "edit:" + entry.getId()));
        }
        if (!review.saying().approved()) {
            buttons.addRow(new InlineKeyboardButton(messages.text(locale, "challenge.saying.next")).callbackData(scope + "next"));
        }
        return buttons;
    }
}
