package su.msk.nlx2.challengebot.service.bot.callback.user;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.CallbackQuery;
import com.pengrad.telegrambot.request.AnswerCallbackQuery;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ExerciseFeedbackService;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.PersonalExerciseSender;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseFeedbackKeyboard;

@Component
@RequiredArgsConstructor
public class ExerciseFeedbackActionHandler {
    private static final Map<String, BigDecimal> FACTORS = Map.of(
            "very_easy", new BigDecimal("1.25"),
            "easy", new BigDecimal("1.10"),
            "fine", BigDecimal.ONE,
            "hard", new BigDecimal("0.8"),
            "yes", new BigDecimal("0.6")
    );
    private static final String STALE = "feedback.stale";
    private static final String SAVED = "feedback.saved";

    private final TelegramBot bot;
    private final BotMessages botMessages;
    private final ExerciseFeedbackService feedback;
    private final ExerciseRepository exercises;
    private final ExerciseFeedbackKeyboard keyboard;
    private final MessageSender messageSender;
    private final PersonalExerciseSender personalExerciseSender;

    public void handle(CallbackQuery callback, TgUser user) {
        String[] parts = callback.data().split(":", -1);
        if (parts.length == 4 || (parts.length == 5 && parts[3].equals("choose"))) {
            int assignmentId = parseId(parts[1]);
            int exerciseId = parseId(parts[2]);
            if (assignmentId > 0 && exerciseId > 0) {
                handleAction(callback.id(), parts, assignmentId, exerciseId, user);
                return;
            }
        }
        answer(callback.id(), user.getLocale(), STALE);
    }

    private void handleAction(String callbackId, String[] parts, int assignmentId, int exerciseId, TgUser user) {
        String action = parts[3];
        Locale locale = user.getLocale();
        BigDecimal factor = FACTORS.get(action);
        if (factor != null) {
            answer(callbackId, locale, feedback.rate(assignmentId, exerciseId, user, factor) ? SAVED : STALE);
            return;
        }
        switch (action) {
            case "rate" -> {
                if (!feedback.isPending(assignmentId, exerciseId, user)) {
                    answer(callbackId, locale, STALE);
                    return;
                }
                Exercise exercise = exercises.findById(exerciseId).orElse(null);
                if (exercise == null) {
                    answer(callbackId, locale, STALE);
                    return;
                }
                String name = BotMessages.escapeHtml(exercise.getName());
                answer(callbackId, locale, null);
                String prompt = botMessages.text(locale, "feedback.rate_prompt", name);
                messageSender.sendText(user.getTgId(), prompt, keyboard.ratings(locale, assignmentId, exerciseId));
            }
            case "very_hard" -> {
                if (!feedback.isPending(assignmentId, exerciseId, user)) {
                    answer(callbackId, locale, STALE);
                    return;
                }
                answer(callbackId, locale, null);
                messageSender.sendText(
                        user.getTgId(),
                        botMessages.text(locale, "feedback.confirm"),
                        keyboard.confirm(locale, assignmentId, exerciseId)
                );
            }
            case "no" -> {
                if (!feedback.markUnavailable(assignmentId, exerciseId, user)) {
                    answer(callbackId, locale, STALE);
                    return;
                }
                answer(callbackId, locale, SAVED);
                Exercise alternative = feedback.alternative(assignmentId, exerciseId, user).orElse(null);
                if (alternative == null) {
                    feedback.skipAlternative(assignmentId, exerciseId, user);
                    messageSender.sendText(user.getTgId(), botMessages.text(locale, "feedback.no_alternative"));
                } else {
                    messageSender.sendText(
                            user.getTgId(),
                            botMessages.text(locale, "feedback.offer_alternative"),
                            keyboard.alternative(locale, assignmentId, exerciseId, alternative)
                    );
                }
            }
            case "choose" -> {
                int alternativeId = parts.length == 5 ? parseId(parts[4]) : -1;
                if (alternativeId <= 0) {
                    answer(callbackId, locale, STALE);
                    return;
                }
                PersonalExercise replacement = feedback.acceptAlternative(assignmentId, exerciseId, alternativeId, user);
                if (replacement == null) {
                    answer(callbackId, locale, "feedback.alternative_unavailable");
                    return;
                }
                answer(callbackId, locale, SAVED);
                personalExerciseSender.send(assignmentId, replacement, user, locale);
            }
            case "skip" -> answer(callbackId, locale, feedback.skipAlternative(assignmentId, exerciseId, user) ? "feedback.skipped" : STALE);
            default -> answer(callbackId, locale, STALE);
        }
    }

    private void answer(String callbackId, Locale locale, String key) {
        AnswerCallbackQuery answer = new AnswerCallbackQuery(callbackId);
        if (key != null) {
            answer.text(botMessages.text(locale, key));
        }
        bot.execute(answer);
    }

    private int parseId(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
