package su.msk.nlx2.challengebot.service.bot.keyboard;

import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.message.CatalogPosition;
import su.msk.nlx2.challengebot.service.BotMessages;

@Component
@RequiredArgsConstructor
public class ExerciseCatalogKeyboardFactory {
    public static final String PREFIX = "xca:";
    public static final String OPEN = PREFIX + "clear_search:all:0";
    public static final String EDIT_EXERCISE_PREFIX = "xed:open:";
    public static final String DELETE_EXERCISE_PREFIX = "xed:delete:";
    private final BotMessages botMessages;

    public InlineKeyboardMarkup exercises(Locale locale, List<Exercise> exercises, String type, int page, int lastPage, boolean searching) {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        for (Exercise exercise : exercises) {
            String name = exercise.getName();
            if (!Boolean.TRUE.equals(exercise.getEnabled())) {
                name = botMessages.text(locale, "catalog.inactive_button", name);
            }
            keyboard.addRow(new InlineKeyboardButton(name).callbackData(PREFIX + "card:" + exercise.getId() + ":" + type + ":" + page));
        }
        addPages(keyboard, locale, PREFIX + "list:" + type + ":", page, lastPage);
        keyboard.addRow(
                button(locale, "catalog.search", PREFIX + "search:" + type + ":" + page),
                button(locale, "catalog.filter", PREFIX + "types:0")
        );
        if (searching) {
            keyboard.addRow(button(locale, "catalog.clear_search", PREFIX + "clear_search:" + type + ":0"));
        }
        return keyboard.addRow(button(locale, "menu.main", UserKeyboardFactory.USER_MENU_OPEN_MAIN_CALLBACK));
    }

    public InlineKeyboardMarkup search(Locale locale, CatalogPosition position) {
        return new InlineKeyboardMarkup(button(locale, "catalog.back", PREFIX + "list:" + position.type() + ":" + position.page()));
    }

    public InlineKeyboardMarkup types(Locale locale, List<String> types, List<String> typeIds, int page, int lastPage) {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup().addRow(button(locale, "catalog.all_groups", PREFIX + "list:all:0"));
        for (int index = 0; index < types.size(); index++) {
            keyboard.addRow(new InlineKeyboardButton(types.get(index)).callbackData(PREFIX + "list:" + typeIds.get(index) + ":0"));
        }
        addPages(keyboard, locale, PREFIX + "types:", page, lastPage);
        return keyboard.addRow(button(locale, "menu.main", UserKeyboardFactory.USER_MENU_OPEN_MAIN_CALLBACK));
    }

    public InlineKeyboardMarkup card(Locale locale, boolean editable, int exerciseId, String type, int page) {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        if (editable) {
            String target = Integer.toString(exerciseId);
            if (!type.equals("all") || page != 0) {
                target += ":" + type + ":" + page;
            }
            keyboard.addRow(
                    button(locale, "catalog.edit", EDIT_EXERCISE_PREFIX + target),
                    button(locale, "catalog.delete", DELETE_EXERCISE_PREFIX + target)
            );
        }
        return keyboard.addRow(button(locale, "catalog.back", PREFIX + "list:" + type + ":" + page));
    }

    private void addPages(InlineKeyboardMarkup keyboard, Locale locale, String prefix, int page, int lastPage) {
        if (page > 0 && page < lastPage) {
            keyboard.addRow(button(locale, "catalog.previous", prefix + (page - 1)), button(locale, "catalog.next", prefix + (page + 1)));
        } else if (page > 0) {
            keyboard.addRow(button(locale, "catalog.previous", prefix + (page - 1)));
        } else if (page < lastPage) {
            keyboard.addRow(button(locale, "catalog.next", prefix + (page + 1)));
        }
    }

    private InlineKeyboardButton button(Locale locale, String key, String callback) {
        return new InlineKeyboardButton(botMessages.text(locale, key)).callbackData(callback);
    }
}
