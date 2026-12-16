package su.msk.nlx2.challengebot.service.bot.callback.user;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.message.CatalogPosition;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogBrowser;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogEditor;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;

@Component
@RequiredArgsConstructor
public class ExerciseCatalogActionHandler {
    private final ExerciseCatalogBrowser browser;
    private final ExerciseCatalogEditor editor;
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
                    closeDialogs(chatId);
                    browser.showTypes(chatId, user, page);
                }
            }
            case "list" -> {
                if (parts.length == 4 && validType(parts[2])) {
                    closeDialogs(chatId);
                    browser.showList(chatId, user, parts[2], page);
                }
            }
            case "clear_search" -> {
                if (parts.length == 4 && validType(parts[2]) && page == 0) {
                    closeDialogs(chatId);
                    browser.clearSearch(chatId, user, parts[2]);
                }
            }
            case "search" -> {
                if (parts.length == 4 && validType(parts[2])) {
                    closeDialogs(chatId);
                    CatalogPosition position = new CatalogPosition(parts[2], page);
                    conversations.start(chatId, ConversationStep.CATALOG_SEARCH).setCatalogSearchPosition(position);
                    browser.showSearchPrompt(chatId, user.getLocale(), position, false);
                }
            }
            case "card" -> {
                int exerciseId = parseNumber(parts[2]);
                if (parts.length == 5 && exerciseId > 0 && validType(parts[3])) {
                    closeDialogs(chatId);
                    browser.showCard(chatId, user, exerciseId, parts[3], page);
                }
            }
            default -> {
            }
        }
    }

    private void closeDialogs(long chatId) {
        editor.close(chatId);
        conversations.clear(chatId, ConversationStep.CATALOG_SEARCH);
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
