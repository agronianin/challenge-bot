package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.model.CallbackQuery;
import com.pengrad.telegrambot.model.Message;
import com.pengrad.telegrambot.model.MessageEntity;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.DayCompletion;
import su.msk.nlx2.challengebot.model.ExerciseRating;
import su.msk.nlx2.challengebot.model.PersonalDayCard;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.repository.CompletionRepository;
import su.msk.nlx2.challengebot.repository.PersonalDayCardRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseFeedbackKeyboard;

import static su.msk.nlx2.challengebot.service.BotMessages.escapeHtml;
import static su.msk.nlx2.challengebot.service.bot.DailyAssignmentSender.visibleLength;

@Service
@RequiredArgsConstructor
public class PersonalDayCards {
    private static final int TELEGRAM_LIMIT = 4096;
    private static final int HISTORY_LIMIT = TELEGRAM_LIMIT - 200;

    private final PersonalDayCardRepository cards;
    private final CompletionRepository completions;
    private final ProgramDayRepository days;
    private final ChallengeKeyboardFactory keyboards;
    private final ExerciseFeedbackKeyboard ratings;
    private final BotMessages messages;
    private final MessageSender sender;

    public void send(ProgramDay day, TgUser user, Locale locale, String body) {
        int dayId = day.getId();
        PersonalDayCard previous = cards.find(dayId, user.getId()).orElse(null);
        View view = summary(dayId, user.getId(), locale);
        if (visibleLength(withDetails(body, view.details())) > TELEGRAM_LIMIT) {
            sender.sendText(user.getTgId(), body);
            body = messages.text(locale, "feedback.card_title", day.getDayIndex());
        }
        replace(dayId, user, previous, body, view);
    }

    public PersonalDayCard find(int dayId, TgUser user, CallbackQuery callback, boolean fromSummary) {
        PersonalDayCard card = cards.find(dayId, user.getId()).orElse(null);
        if (card == null && fromSummary && callback.maybeInaccessibleMessage() instanceof Message message && message.text() != null) {
            card = new PersonalDayCard(message.messageId(), originalBody(message));
            cards.save(dayId, user.getId(), card);
        }
        return card;
    }

    private String originalBody(Message message) {
        // В сводке до V8 названия выделялись жирным. Telegram присылает их границы в исходном тексте в единицах UTF-16.
        String text = message.text();
        if (message.entities() == null) {
            return escapeHtml(text);
        }
        StringBuilder html = new StringBuilder();
        int previous = 0;
        for (MessageEntity entity : message.entities()) {
            if (entity.type() != MessageEntity.Type.bold || entity.offset() < previous || entity.length() > text.length() - entity.offset()) {
                continue;
            }
            int end = entity.offset() + entity.length();
            html.append(escapeHtml(text.substring(previous, entity.offset())));
            html.append("<b>").append(escapeHtml(text.substring(entity.offset(), end))).append("</b>");
            previous = end;
        }
        return html.append(escapeHtml(text.substring(previous))).toString();
    }

    public boolean refresh(int dayId, TgUser user, PersonalDayCard card) {
        return refresh(dayId, user, card, null);
    }

    public boolean refresh(int dayId, TgUser user, PersonalDayCard card, String receipt) {
        View view = summary(dayId, user.getId(), user.getLocale());
        boolean updated = card != null && display(dayId, user, card, view);
        if (receipt != null && (!updated || view.historyOverflow())) {
            sender.sendText(user.getTgId(), receipt);
        }
        return updated;
    }

    public void refreshButtons(int dayId, TgUser user, int messageId) {
        sender.editKeyboard(user.getTgId(), messageId, summary(dayId, user.getId(), user.getLocale()).actions());
    }

    public boolean ask(int dayId, TgUser user, PersonalDayCard card, String question, InlineKeyboardMarkup choices) {
        return display(dayId, user, card, new View(question, choices, false));
    }

    public String result(Locale locale, String name, String choice) {
        String label = switch (choice) {
            case "yes", "no", "skip", "choose" -> messages.text(locale, "feedback.result." + choice);
            default -> messages.text(locale, "feedback." + choice);
        };
        return messages.text(locale, "feedback.result", escapeHtml(name), label);
    }

    public void recordReplacement(int assignmentId, int exerciseId, TgUser user, Integer messageId) {
        if (messageId != null) {
            cards.recordReplacement(assignmentId, exerciseId, user.getId(), messageId);
        }
    }

    public void closeReplacement(int assignmentId, int exerciseId, TgUser user, int sourceId) {
        cards.replacementMessage(assignmentId, exerciseId, user.getId())
                .filter(id -> id != sourceId)
                .ifPresent(id -> sender.clearInlineKeyboard(user.getTgId(), id));
    }

    public boolean isReplacement(int assignmentId, int exerciseId, TgUser user, int sourceId) {
        return cards.replacementMessage(assignmentId, exerciseId, user.getId()).filter(id -> id == sourceId).isPresent();
    }

    private View summary(int dayId, int userId, Locale locale) {
        DayCompletion completion = completions.status(dayId, userId).orElse(null);
        if (completion == null) {
            return new View(messages.text(locale, "challenge.complete.unavailable"), new InlineKeyboardMarkup(), false);
        }
        InlineKeyboardMarkup actions = keyboards.completeDayKeyboard(locale, dayId, completion);
        List<ExerciseRating> rows = cards.ratings(dayId, userId);
        StringBuilder history = new StringBuilder();
        int historyLength = 0;
        int omitted = 0;
        // В строке возможны два названия. Оставляем место для самих оценок и статуса дня.
        int nameLimit = Math.max(12, 1500 / Math.max(1, rows.size()));
        for (ExerciseRating row : rows) {
            if (row.choice() == null || "offer".equals(row.choice())) {
                actions.addRow(ratings.action(locale, row));
                continue;
            }
            if (history.isEmpty()) {
                history.append(messages.text(locale, "feedback.history"));
                historyLength = visibleLength(history.toString());
            }
            String line = result(locale, shortName(row.exerciseName(), nameLimit), row.choice());
            if (row.replacementName() != null) {
                line += " → " + escapeHtml(shortName(row.replacementName(), nameLimit));
            }
            int lineLength = 1 + visibleLength(line);
            if (historyLength + lineLength <= HISTORY_LIMIT) {
                history.append('\n').append(line);
                historyLength += lineLength;
            } else {
                omitted++;
            }
        }
        if (omitted > 0) {
            // У длинных старых программ подтверждаем каждую следующую оценку отдельным сообщением.
            history.append('\n').append(messages.text(locale, "feedback.history_more", omitted));
        }
        String status = "";
        if (completion.completed() || completion.revision() > 0) {
            status = messages.text(locale, completion.completed() ? "challenge.complete.done" : "challenge.complete.undone");
        }
        return new View(withDetails(status, history.toString()), actions, omitted > 0);
    }

    private String shortName(String name, int limit) {
        if (name.length() <= limit) {
            return name;
        }
        int end = Character.isHighSurrogate(name.charAt(limit - 2)) ? limit - 2 : limit - 1;
        return name.substring(0, end) + "…";
    }

    private boolean display(int dayId, TgUser user, PersonalDayCard card, View view) {
        String body = card.bodyHtml();
        String html = withDetails(body, view.details());
        if (visibleLength(html) > TELEGRAM_LIMIT) {
            // Оставляем длинное задание в исходном сообщении, а действия и историю переносим под него.
            ProgramDay day = days.findById(dayId).orElseThrow();
            body = messages.text(user.getLocale(), "feedback.card_title", day.getDayIndex());
        } else if (sender.editText(user.getTgId(), card.messageId(), html, view.actions())) {
            return true;
        }
        return replace(dayId, user, card, body, view);
    }

    private boolean replace(int dayId, TgUser user, PersonalDayCard previous, String body, View view) {
        long chatId = user.getTgId();
        SentMessageInfo sent = sender.sendTextWithResult(chatId, withDetails(body, view.details()), view.actions());
        if (sent.messageId() == null) {
            return false;
        }
        cards.save(dayId, user.getId(), new PersonalDayCard(sent.messageId(), body));
        if (previous != null && previous.messageId() != sent.messageId()) {
            sender.clearInlineKeyboard(chatId, previous.messageId());
        }
        return true;
    }

    private String withDetails(String body, String details) {
        if (body.isEmpty()) {
            return details;
        }
        return details.isEmpty() ? body : body + "\n\n" + details;
    }

    private record View(String details, InlineKeyboardMarkup actions, boolean historyOverflow) {
    }
}
