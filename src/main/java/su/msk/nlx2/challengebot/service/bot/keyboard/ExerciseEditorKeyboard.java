package su.msk.nlx2.challengebot.service.bot.keyboard;

import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.model.message.ExerciseEditState;
import su.msk.nlx2.challengebot.model.message.ExerciseEditState.CatalogPosition;
import su.msk.nlx2.challengebot.model.type.ExerciseEditField;
import su.msk.nlx2.challengebot.service.BotMessages;

@Component
@RequiredArgsConstructor
public class ExerciseEditorKeyboard {
    public static final int TYPE_PAGE_SIZE = 8;

    private final BotMessages messages;

    public InlineKeyboardMarkup menu(Locale locale, ExerciseEditState state) {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        for (ExerciseEditField field : ExerciseEditField.values()) {
            if (field != ExerciseEditField.NEW_TYPE
                    && !(field == ExerciseEditField.GROUP && Exercise.isBuiltInAlternativeGroup(state.exercise().normalizedSelectionGroup()))) {
                keyboard.addRow(new InlineKeyboardButton(fieldLabel(locale, state.exercise(), field)).callbackData(callback(state, field.key())));
            }
        }
        return keyboard.addRow(button(locale, state, "card", "card"));
    }

    public InlineKeyboardMarkup backToList(Locale locale, CatalogPosition position) {
        String callback = ExerciseCatalogKeyboardFactory.PREFIX + "list:" + position.type() + ":" + position.page();
        return new InlineKeyboardMarkup(new InlineKeyboardButton(messages.text(locale, "catalog.back")).callbackData(callback));
    }

    public String fieldLabel(Locale locale, Exercise exercise, ExerciseEditField field) {
        if (field == ExerciseEditField.FIXED) {
            return messages.text(locale, Boolean.TRUE.equals(exercise.getStaticReps()) ? "catalog.fixed_value" : "catalog.constant_addition");
        }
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
            default -> {
                if (state.field().canClear()) {
                    keyboard.addRow(button(locale, state, "clear", "clear"));
                }
            }
        }
        return keyboard.addRow(button(locale, state, "cancel", "cancel"));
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
                .addRow(button(locale, state, "back", "cancel"));
    }

    private InlineKeyboardButton button(Locale locale, ExerciseEditState state, String key, String action) {
        return new InlineKeyboardButton(messages.text(locale, "editor." + key)).callbackData(callback(state, action));
    }

    private String callback(ExerciseEditState state, String action) {
        return "xed:" + state.token() + ":" + action;
    }
}
