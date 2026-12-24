package su.msk.nlx2.challengebot.service.bot.keyboard;

import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.service.BotMessages;

@Component
@RequiredArgsConstructor
public class ExerciseFeedbackKeyboard {
    public static final String PREFIX = "ef:";

    private final BotMessages botMessages;

    public InlineKeyboardButton rateButton(Locale locale, int assignmentId, Exercise exercise) {
        String label = botMessages.text(locale, "feedback.rate_button", exercise.getName());
        return new InlineKeyboardButton(label).callbackData(PREFIX + assignmentId + ":" + exercise.getId() + ":rate");
    }

    public InlineKeyboardMarkup ratings(Locale locale, int assignmentId, int exerciseId) {
        return new InlineKeyboardMarkup()
                .addRow(button(locale, "very_easy", assignmentId, exerciseId), button(locale, "easy", assignmentId, exerciseId))
                .addRow(button(locale, "fine", assignmentId, exerciseId))
                .addRow(button(locale, "hard", assignmentId, exerciseId), button(locale, "very_hard", assignmentId, exerciseId));
    }

    public InlineKeyboardMarkup confirm(Locale locale, int assignmentId, int exerciseId) {
        return new InlineKeyboardMarkup(button(locale, "yes", assignmentId, exerciseId), button(locale, "no", assignmentId, exerciseId));
    }

    public InlineKeyboardMarkup alternative(Locale locale, int assignmentId, int exerciseId, Exercise alternative) {
        return new InlineKeyboardMarkup(new InlineKeyboardButton(botMessages.text(locale, "feedback.choose", alternative.getName()))
                .callbackData(PREFIX + assignmentId + ":" + exerciseId + ":choose:" + alternative.getId()))
                .addRow(button(locale, "skip", assignmentId, exerciseId));
    }

    private InlineKeyboardButton button(Locale locale, String action, int assignmentId, int exerciseId) {
        return new InlineKeyboardButton(botMessages.text(locale, "feedback." + action))
                .callbackData(PREFIX + assignmentId + ":" + exerciseId + ":" + action);
    }
}
