package su.msk.nlx2.challengebot.service.bot.keyboard;

import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.model.message.CatalogPosition;
import su.msk.nlx2.challengebot.model.message.ExerciseEditState;
import su.msk.nlx2.challengebot.model.type.ExerciseEditField;
import su.msk.nlx2.challengebot.model.type.ExerciseGroupOption;
import su.msk.nlx2.challengebot.service.BotMessages;

@Component
@RequiredArgsConstructor
public class ExerciseEditorKeyboard {
    public static final int TYPE_PAGE_SIZE = 8;
    private static final int OPTIONS_PER_PAGE = 8;

    private final BotMessages messages;

    public InlineKeyboardMarkup menu(Locale locale, ExerciseEditState state, boolean review) {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        if (review) {
            String label = messages.text(locale, "challenge.review.replace_button");
            keyboard.addRow(new InlineKeyboardButton(label).callbackData(callback(state, "replace")));
        }
        for (ExerciseEditField field : ExerciseEditField.values()) {
            if (field.isAvailable(state.exercise())) {
                keyboard.addRow(new InlineKeyboardButton(fieldLabel(locale, field)).callbackData(callback(state, field.key())));
            }
        }
        return keyboard.addRow(button(locale, state, review ? "summary" : "card", "card"));
    }

    public InlineKeyboardMarkup replacementOptions(Locale locale, ExerciseEditState state, List<Exercise> options, int requestedPage) {
        int lastPage = Math.max(0, (options.size() - 1) / OPTIONS_PER_PAGE);
        int page = Math.clamp(requestedPage, 0, lastPage);
        int offset = page * OPTIONS_PER_PAGE;
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        for (Exercise exercise : options.subList(offset, Math.min(offset + OPTIONS_PER_PAGE, options.size()))) {
            keyboard.addRow(new InlineKeyboardButton(exercise.getName()).callbackData(callback(state, "choose-" + exercise.getId())));
        }
        if (page > 0) {
            keyboard.addRow(button(locale, state, "previous", "page-" + (page - 1)));
        }
        if (page < lastPage) {
            keyboard.addRow(button(locale, state, "next", "page-" + (page + 1)));
        }
        return keyboard.addRow(button(locale, state, "card", "cancel"));
    }

    public InlineKeyboardMarkup backToList(Locale locale, CatalogPosition position) {
        String callback = ExerciseCatalogKeyboardFactory.PREFIX + "list:" + position.type() + ":" + position.page();
        return new InlineKeyboardMarkup(new InlineKeyboardButton(messages.text(locale, "catalog.back")).callbackData(callback));
    }

    public String fieldLabel(Locale locale, ExerciseEditField field) {
        return messages.text(locale, "editor.field." + field.key());
    }

    public InlineKeyboardMarkup field(Locale locale, ExerciseEditState state) {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        switch (state.field()) {
            case MODE -> keyboard.addRow(button(locale, state, "calculated", "false"), button(locale, state, "fixed", "true"));
            case ENABLED -> keyboard.addRow(button(locale, state, "on", "true"), button(locale, state, "off", "false"));
            case DIFFICULTY -> keyboard.addRow(IntStream.rangeClosed(1, 5)
                    .mapToObj(Integer::toString)
                    .map(value -> new InlineKeyboardButton(value).callbackData(callback(state, value)))
                    .toArray(InlineKeyboardButton[]::new));
            case UNIT -> keyboard.addRow(button(locale, state, "reps", "REPS"), button(locale, state, "seconds", "SEC"));
            case DELETE -> keyboard.addRow(button(locale, state, "delete.confirm", "confirm"));
            case GROUP -> {
                for (ExerciseGroupOption option : ExerciseGroupOption.values()) {
                    keyboard.addRow(button(locale, state, "group." + option.key() + ".name", "info-" + option.key()));
                }
            }
            default -> {
                if (state.field().canClear()) {
                    keyboard.addRow(button(locale, state, "clear", "clear"));
                }
            }
        }
        return keyboard.addRow(button(locale, state, "cancel", "cancel"));
    }

    public InlineKeyboardMarkup groupOption(Locale locale, ExerciseEditState state, ExerciseGroupOption option) {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        if (option.canAssignTo(state.exercise())) {
            keyboard.addRow(button(locale, state, "group.select", "set-" + option.key()));
        }
        return keyboard.addRow(button(locale, state, "group.back", "group-back"));
    }

    public InlineKeyboardMarkup types(Locale locale, ExerciseEditState state) {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        Set<String> selected = state.exercise().getTypes().stream().map(ExerciseType::getName).collect(Collectors.toSet());
        int start = state.typePage() * TYPE_PAGE_SIZE;
        int end = Math.min(start + TYPE_PAGE_SIZE, state.typeNames().size());
        for (int i = start; i < end; i++) {
            String name = state.typeNames().get(i);
            String label = messages.text(locale, selected.contains(name) ? "editor.type.remove" : "editor.type.add", name);
            keyboard.addRow(new InlineKeyboardButton(label).callbackData(callback(state, "type-" + i)));
        }
        if (start > 0) {
            keyboard.addRow(button(locale, state, "previous", "previous"));
        }
        if (end < state.typeNames().size()) {
            keyboard.addRow(button(locale, state, "next", "next"));
        }
        return keyboard.addRow(button(locale, state, "new_type", "new_type"))
                .addRow(button(locale, state, "back", "cancel"), button(locale, state, "done", "done"));
    }

    private InlineKeyboardButton button(Locale locale, ExerciseEditState state, String key, String action) {
        return new InlineKeyboardButton(messages.text(locale, "editor." + key)).callbackData(callback(state, action));
    }

    private String callback(ExerciseEditState state, String action) {
        return "xed:" + state.token() + ":" + action;
    }
}
