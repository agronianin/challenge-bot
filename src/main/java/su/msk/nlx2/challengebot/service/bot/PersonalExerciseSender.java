package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ExerciseFeedbackService;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseFeedbackKeyboard;

import static su.msk.nlx2.challengebot.service.BotMessages.escapeHtml;

@Component
@RequiredArgsConstructor
@Slf4j
public class PersonalExerciseSender {
    private final BotMessages botMessages;
    private final MessageSender messageSender;
    private final ExerciseFeedbackService feedback;
    private final ExerciseFeedbackKeyboard keyboard;

    public void send(int assignmentId, PersonalExercise personalExercise, TgUser user, Locale locale) {
        Exercise exercise = personalExercise.exercise();
        InlineKeyboardMarkup ratings = feedback.isPending(assignmentId, exercise.getId(), user)
                ? keyboard.ratings(locale, assignmentId, exercise.getId())
                : null;
        sendExercise(personalExercise, user, locale, ratings);
    }

    public boolean sendPreview(Exercise assigned, PersonalExercise preview, TgUser user, Locale locale, InlineKeyboardMarkup actions) {
        if (preview == null) {
            return messageSender.sendTextWithResult(user.getTgId(), skippedText(assigned, locale), actions).messageId() != null;
        }
        return sendExercise(preview, user, locale, actions).messageId() != null;
    }

    private SentMessageInfo sendExercise(PersonalExercise personalExercise, TgUser user, Locale locale, InlineKeyboardMarkup actions) {
        String caption = caption(personalExercise, locale);
        return messageSender.sendVideo(user.getTgId(), personalExercise.exercise(), caption, caption, actions);
    }

    String caption(PersonalExercise exercise, Locale locale) {
        String caption = exerciseCaption(exercise.exercise(), exercise.reps(), locale);
        return exercise.replacement() ? botMessages.text(locale, "feedback.replacement") + "\n" + caption : caption;
    }

    String skippedText(Exercise exercise, Locale locale) {
        return botMessages.text(locale, "feedback.exercise_skipped", escapeHtml(exercise.getName()));
    }

    private String exerciseCaption(Exercise exercise, int amount, Locale locale) {
        String name = escapeHtml(exercise.getName());
        String description = exercise.getComment();
        String descriptionLine = description == null || description.isBlank() ? "" : "\n" + description;
        try {
            String personalDescription = ExerciseDescription.render(descriptionLine, amount);
            if (!personalDescription.equals(descriptionLine)) {
                return "<b>" + name + "</b>" + escapeHtml(personalDescription);
            }
        } catch (IllegalArgumentException | ArithmeticException e) {
            log.warn("Invalid load formula in exercise {}", exercise.getId());
            descriptionLine = "";
        }
        String unit = botMessages.text(locale, "challenge.daily.reps_unit." + exercise.getRepsUnit().name());
        return botMessages.text(locale, "challenge.daily.private.exercise_caption", name, amount, unit, escapeHtml(descriptionLine));
    }
}
