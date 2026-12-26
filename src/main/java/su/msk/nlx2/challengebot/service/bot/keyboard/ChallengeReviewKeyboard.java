package su.msk.nlx2.challengebot.service.bot.keyboard;

import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.service.BotMessages;

@Component
@RequiredArgsConstructor
public class ChallengeReviewKeyboard {
    public static final String PREFIX = "review:";
    private static final int OPTIONS_PER_PAGE = 8;

    private final BotMessages messages;

    public InlineKeyboardMarkup sayingActions(Locale locale, int dayId, int revision) {
        String scope = PREFIX + dayId + ":" + revision + ":";
        return new InlineKeyboardMarkup(
                new InlineKeyboardButton(messages.text(locale, "challenge.saying.next")).callbackData(scope + "saying_next"),
                new InlineKeyboardButton(messages.text(locale, "challenge.review.approve_button")).callbackData(scope + "saying_approve")
        );
    }

    public InlineKeyboardMarkup actions(Locale locale, DayExercise assignment) {
        String scope = PREFIX + assignment.getId() + ":" + assignment.getReviewRevision() + ":";
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        if (!assignment.isReviewApproved() && Boolean.TRUE.equals(assignment.getExercise().getEnabled())) {
            markup.addRow(new InlineKeyboardButton(messages.text(locale, "challenge.review.approve_button")).callbackData(scope + "approve"));
        }
        return markup.addRow(
                new InlineKeyboardButton(messages.text(locale, "catalog.edit")).callbackData(scope + "edit"),
                new InlineKeyboardButton(messages.text(locale, "challenge.review.replace_button")).callbackData(scope + "options")
        );
    }

    public InlineKeyboardMarkup editing(Locale locale, int assignmentId, int revision) {
        return new InlineKeyboardMarkup(back(locale, PREFIX + assignmentId + ":" + revision + ":"));
    }

    public InlineKeyboardMarkup replacementOptions(Locale locale, int assignmentId, int revision, List<Exercise> options, int requestedPage) {
        int lastPage = (options.size() - 1) / OPTIONS_PER_PAGE;
        int page = Math.min(requestedPage, lastPage);
        int offset = page * OPTIONS_PER_PAGE;
        String scope = PREFIX + assignmentId + ":" + revision + ":";
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        for (Exercise exercise : options.subList(offset, Math.min(offset + OPTIONS_PER_PAGE, options.size()))) {
            markup.addRow(new InlineKeyboardButton(exercise.getName()).callbackData(scope + "choose:" + exercise.getId()));
        }
        if (page > 0) {
            markup.addRow(new InlineKeyboardButton(messages.text(locale, "challenge.review.previous_page"))
                    .callbackData(scope + "page:" + (page - 1)));
        }
        if (page < lastPage) {
            markup.addRow(new InlineKeyboardButton(messages.text(locale, "challenge.review.next_page")).callbackData(scope + "page:" + (page + 1)));
        }
        return markup.addRow(back(locale, scope));
    }

    private InlineKeyboardButton back(Locale locale, String scope) {
        return new InlineKeyboardButton(messages.text(locale, "challenge.review.back")).callbackData(scope + "back");
    }
}
