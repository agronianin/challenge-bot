package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ExerciseFeedbackService;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseFeedbackKeyboard;

@Component
@RequiredArgsConstructor
public class PersonalExerciseSender {
    private final BotMessages botMessages;
    private final MessageSender messageSender;
    private final ExerciseFeedbackService feedback;
    private final ExerciseFeedbackKeyboard keyboard;

    public void send(int assignmentId, PersonalExercise personalExercise, TgUser user, Locale locale) {
        Exercise exercise = personalExercise.exercise();
        String unit = botMessages.text(locale, "challenge.daily.reps_unit." + exercise.getRepsUnit().name());
        String comment = exercise.getComment() == null || exercise.getComment().isBlank() ? "" : "\n" + escapeHtml(exercise.getComment());
        String caption = botMessages.text(
                locale,
                "challenge.daily.private.exercise_caption",
                escapeHtml(exercise.getName()),
                personalExercise.reps(),
                unit,
                comment
        );
        if (personalExercise.replacement()) {
            caption = botMessages.text(locale, "feedback.replacement") + "\n" + caption;
        }
        InlineKeyboardMarkup ratings = feedback.isPending(assignmentId, exercise.getId(), user)
                ? keyboard.ratings(locale, assignmentId, exercise.getId())
                : null;
        messageSender.sendVideo(user.getTgId(), exercise, caption, caption, ratings);
    }

    public void sendSkipped(Exercise exercise, TgUser user, Locale locale) {
        messageSender.sendText(user.getTgId(), botMessages.text(locale, "feedback.exercise_skipped", escapeHtml(exercise.getName())));
    }

    private String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
