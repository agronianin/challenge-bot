package su.msk.nlx2.challengebot.service.bot.callback.user;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.CallbackQuery;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.request.AnswerCallbackQuery;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.PersonalDayCard;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ExerciseFeedbackService;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.PersonalDayCards;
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
    private final PersonalDayCards cards;

    public void handle(CallbackQuery callback, TgUser user) {
        String[] parts = callback.data().split(":", -1);
        if (parts.length == 4 || (parts.length == 5 && parts[3].equals("choose"))) {
            int assignmentId = parseId(parts[1]);
            int exerciseId = parseId(parts[2]);
            if (assignmentId > 0 && exerciseId > 0) {
                handleAction(callback, parts, assignmentId, exerciseId, user);
                return;
            }
        }
        answer(callback.id(), user.getLocale(), STALE);
    }

    private void handleAction(CallbackQuery callback, String[] parts, int assignmentId, int exerciseId, TgUser user) {
        String action = parts[3];
        Locale locale = user.getLocale();
        int sourceId = callback.maybeInaccessibleMessage().messageId();
        Integer dayId = feedback.activeDay(assignmentId, user).orElse(null);
        if (dayId == null) {
            answer(callback.id(), locale, STALE);
            messageSender.clearInlineKeyboard(user.getTgId(), sourceId);
            return;
        }
        boolean opensSummary = action.equals("rate") || action.equals("offer");
        PersonalDayCard card = cards.find(dayId, user, callback, opensSummary);
        if (card != null && card.messageId() != sourceId && !cards.isReplacement(assignmentId, exerciseId, user, sourceId)) {
            answer(callback.id(), locale, STALE);
            messageSender.clearInlineKeyboard(user.getTgId(), sourceId);
            return;
        }
        Exercise exercise = exercises.findById(exerciseId).orElse(null);
        if (exercise == null) {
            answer(callback.id(), locale, STALE);
            cards.refresh(dayId, user, card);
            return;
        }
        RatingAction current = new RatingAction(callback.id(), sourceId, dayId, assignmentId, exercise, user, card);
        switch (action) {
            case "rate", "ratings", "very_hard" -> askRating(current, action.equals("very_hard"));
            case "back" -> {
                answer(callback.id(), locale, null);
                if (!cards.refresh(dayId, user, card)) {
                    cards.refreshButtons(dayId, user, sourceId);
                }
            }
            case "no" -> {
                if (feedback.markUnavailable(assignmentId, exerciseId, user)) {
                    offerAlternative(current);
                } else {
                    stale(current);
                }
            }
            case "offer" -> offerAlternative(current);
            case "choose" -> chooseAlternative(current, parts.length == 5 ? parseId(parts[4]) : -1);
            case "skip" -> skipAlternative(current, "feedback.skipped");
            default -> {
                BigDecimal factor = FACTORS.get(action);
                if (factor != null && feedback.rate(assignmentId, exerciseId, user, action, factor)) {
                    finish(current, action, SAVED);
                } else {
                    stale(current);
                }
            }
        }
    }

    private void askRating(RatingAction current, boolean confirm) {
        int assignmentId = current.assignmentId();
        int exerciseId = current.exercise().getId();
        Locale locale = current.user().getLocale();
        if (!feedback.isPending(assignmentId, exerciseId, current.user())) {
            stale(current);
            return;
        }
        String name = BotMessages.escapeHtml(current.exercise().getName());
        String question = confirm
                ? name + "\n" + botMessages.text(locale, "feedback.confirm")
                : botMessages.text(locale, "feedback.rate_prompt", name);
        InlineKeyboardMarkup choices = confirm
                ? keyboard.confirm(locale, assignmentId, exerciseId, current.inSummary())
                : keyboard.ratings(locale, assignmentId, exerciseId);
        if (current.inSummary()) {
            choices.addRow(keyboard.back(locale, assignmentId, exerciseId));
        }
        answer(current.callbackId(), locale, confirm && !current.inSummary() ? "feedback.confirm" : null);
        ask(current, question, choices);
    }

    private void offerAlternative(RatingAction current) {
        TgUser user = current.user();
        Locale locale = user.getLocale();
        int exerciseId = current.exercise().getId();
        if (!feedback.canChooseAlternative(current.assignmentId(), exerciseId, user)) {
            stale(current);
            return;
        }
        Exercise alternative = feedback.alternative(current.assignmentId(), exerciseId, user).orElse(null);
        if (alternative == null) {
            skipAlternative(current, "feedback.no_alternative");
            return;
        }
        answer(current.callbackId(), locale, "feedback.offer_alternative");
        String prompt = cards.result(locale, current.exercise().getName(), "no") + "\n" + botMessages.text(locale, "feedback.offer_alternative");
        ask(current, prompt, keyboard.alternative(locale, current.assignmentId(), exerciseId, alternative));
    }

    private void ask(RatingAction current, String message, InlineKeyboardMarkup actions) {
        if (current.inSummary() && cards.ask(current.dayId(), current.user(), current.card(), message, actions)) {
            return;
        }
        // У отдельного видео и его текстовой замены должны сохраниться описание и выданное количество.
        if (!messageSender.editKeyboard(current.user().getTgId(), current.sourceId(), actions) && !current.inSummary() && current.card() != null) {
            cards.ask(current.dayId(), current.user(), current.card(), message, actions);
        }
    }

    private void chooseAlternative(RatingAction current, int alternativeId) {
        TgUser user = current.user();
        if (alternativeId <= 0) {
            answer(current.callbackId(), user.getLocale(), STALE);
            return;
        }
        int exerciseId = current.exercise().getId();
        PersonalExercise replacement = feedback.acceptAlternative(current.assignmentId(), exerciseId, alternativeId, user);
        if (replacement == null) {
            // За время выбора администратор мог поменять доступную замену. Показываем её заново.
            offerAlternative(current);
            return;
        }
        finish(current, "choose", SAVED);
        SentMessageInfo sent = personalExerciseSender.send(current.assignmentId(), replacement, user, user.getLocale());
        cards.recordReplacement(current.assignmentId(), exerciseId, user, sent.messageId());
    }

    private void skipAlternative(RatingAction current, String key) {
        if (feedback.skipAlternative(current.assignmentId(), current.exercise().getId(), current.user())) {
            finish(current, "skip", key);
        } else {
            stale(current);
        }
    }

    private void stale(RatingAction current) {
        answer(current.callbackId(), current.user().getLocale(), STALE);
        if (!current.inSummary()) {
            messageSender.clearInlineKeyboard(current.user().getTgId(), current.sourceId());
        }
        cards.refresh(current.dayId(), current.user(), current.card());
    }

    private void finish(RatingAction current, String choice, String key) {
        TgUser user = current.user();
        answer(current.callbackId(), user.getLocale(), key);
        if (!current.inSummary()) {
            messageSender.clearInlineKeyboard(user.getTgId(), current.sourceId());
        }
        cards.closeReplacement(current.assignmentId(), current.exercise().getId(), user, current.sourceId());
        String receipt = cards.result(user.getLocale(), current.exercise().getName(), choice);
        if (!cards.refresh(current.dayId(), user, current.card(), receipt) && current.inSummary()) {
            cards.refreshButtons(current.dayId(), user, current.sourceId());
        }
    }

    private record RatingAction(String callbackId, int sourceId, int dayId, int assignmentId, Exercise exercise, TgUser user, PersonalDayCard card) {
        boolean inSummary() {
            return card != null && card.messageId() == sourceId;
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
