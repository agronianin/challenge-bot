package su.msk.nlx2.challengebot.service.bot.callback.user;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.CallbackQuery;
import com.pengrad.telegrambot.request.AnswerCallbackQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.PersonalDayCard;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.repository.CompletionRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.PersonalDayCards;

@Component
@RequiredArgsConstructor
public class DayCompletionActionHandler {
    private final TelegramBot bot;
    private final BotMessages messages;
    private final MessageSender sender;
    private final CompletionRepository completions;
    private final PersonalDayCards cards;

    public void handle(CallbackQuery callback, TgUser user, boolean undo) {
        String[] parts = callback.data().split(":", -1);
        if (parts.length != 3 && (undo || parts.length != 2)) {
            answer(callback, user, "challenge.complete.unavailable");
            return;
        }
        int dayId;
        int revision;
        try {
            dayId = Integer.parseInt(parts[1]);
            // Первоначальная кнопка, в том числе из V7, не содержит номера версии.
            revision = parts.length == 2 ? 0 : Integer.parseInt(parts[2]);
        } catch (NumberFormatException e) {
            answer(callback, user, "challenge.complete.unavailable");
            return;
        }
        int messageId = callback.maybeInaccessibleMessage().messageId();
        if (dayId <= 0 || revision < 0 || completions.status(dayId, user.getId()).isEmpty()) {
            answer(callback, user, "challenge.complete.unavailable");
            sender.clearInlineKeyboard(user.getTgId(), messageId);
            return;
        }
        PersonalDayCard card = cards.find(dayId, user, callback, true);
        if (card != null && card.messageId() != messageId) {
            answer(callback, user, "feedback.stale");
            sender.clearInlineKeyboard(user.getTgId(), messageId);
            return;
        }
        int changed = undo ? completions.undoCompleted(dayId, user.getId(), revision) : completions.complete(dayId, user.getId(), revision);
        String key = undo ? "challenge.complete.undone" : "challenge.complete.saved";
        if (changed == 0) {
            key = completions.existsCompleted(dayId, user.getId()) ? "challenge.complete.already" : "challenge.complete.pending";
        }
        answer(callback, user, key);
        if (!cards.refresh(dayId, user, card)) {
            cards.refreshButtons(dayId, user, messageId);
        }
    }

    private void answer(CallbackQuery callback, TgUser user, String key) {
        bot.execute(new AnswerCallbackQuery(callback.id()).text(messages.text(user.getLocale(), key)));
    }
}
