package su.msk.nlx2.challengebot.service.bot.callback.user;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogBrowser;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;

@Component
@RequiredArgsConstructor
public class ExerciseCatalogActionHandler {
    private final ExerciseCatalogBrowser browser;
    private final ConversationService conversations;

    public void handle(long chatId, TgUser user, String data) {
        String[] parts = data.split(":", -1);
        int page = parseNumber(parts[parts.length - 1]);
        if (parts.length < 3 || page < 0) {
            return;
        }
        switch (parts[1]) {
            case "types" -> {
                if (parts.length == 3) {
                    conversations.clear(chatId, ConversationStep.EXERCISE_EDIT);
                    browser.showTypes(chatId, user, page);
                }
            }
            case "list" -> {
                if (parts.length == 4 && validType(parts[2])) {
                    conversations.clear(chatId, ConversationStep.EXERCISE_EDIT);
                    browser.showList(chatId, user, parts[2], page);
                }
            }
            case "card" -> {
                int exerciseId = parseNumber(parts[2]);
                if (parts.length == 5 && exerciseId > 0 && validType(parts[3])) {
                    conversations.clear(chatId, ConversationStep.EXERCISE_EDIT);
                    browser.showCard(chatId, user, exerciseId, parts[3], page);
                }
            }
            default -> {
            }
        }
    }

    private boolean validType(String value) {
        return value.equals("all") || value.matches("[0-9a-f]{32}");
    }

    private int parseNumber(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
