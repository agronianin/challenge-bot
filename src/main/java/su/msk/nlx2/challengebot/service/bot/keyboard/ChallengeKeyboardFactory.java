package su.msk.nlx2.challengebot.service.bot.keyboard;

import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.DayCompletion;
import su.msk.nlx2.challengebot.service.BotMessages;

@Component
@RequiredArgsConstructor
public class ChallengeKeyboardFactory {
    public static final String JOIN_CHALLENGE_CALLBACK_PREFIX = "join_challenge:";

    public static final String COMPLETE_DAY_CALLBACK_PREFIX = "complete_day:";
    public static final String UNDO_DAY_CALLBACK_PREFIX = "undo_day:";

    private final BotMessages botMessages;

    public InlineKeyboardMarkup joinChallengeKeyboard(Locale locale, Integer programId) {
        return new InlineKeyboardMarkup(
                new InlineKeyboardButton(botMessages.text(locale, "challenge.join.button"))
                        .callbackData(JOIN_CHALLENGE_CALLBACK_PREFIX + programId)
        );
    }

    public InlineKeyboardMarkup completeDayKeyboard(Locale locale, int dayId, DayCompletion status) {
        String label = botMessages.text(locale, status.completed() ? "challenge.complete.undo_button" : "challenge.complete.button");
        String prefix = status.completed() ? UNDO_DAY_CALLBACK_PREFIX : COMPLETE_DAY_CALLBACK_PREFIX;
        String revision = status.revision() == 0 && !status.completed() ? "" : ":" + status.revision();
        return new InlineKeyboardMarkup(new InlineKeyboardButton(label).callbackData(prefix + dayId + revision));
    }
}
