package su.msk.nlx2.challengebot.service.bot.catalog;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.message.CatalogPosition;
import su.msk.nlx2.challengebot.model.message.ExerciseEditState;
import su.msk.nlx2.challengebot.model.type.RepsUnit;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseCatalogKeyboardFactory;

@Service
@RequiredArgsConstructor
public class ExerciseCatalogBrowser {
    private static final String ALL_TYPES = "all";
    private static final int PAGE_SIZE = 8;
    private static final int MESSAGE_SIZE = 3900;
    private final ExerciseRepository exerciseRepository;
    private final BotMessages botMessages;
    private final CatalogScreen screen;
    private final ExerciseCatalogKeyboardFactory keyboardFactory;

    public void showTypes(long chatId, TgUser user, int requestedPage) {
        showTypes(chatId, user.getLocale(), typeNames(visibleExercises(user.isAdmin())), requestedPage);
    }

    private void showTypes(long chatId, Locale locale, List<String> names, int requestedPage) {
        int lastPage = lastPage(names.size());
        int page = page(requestedPage, lastPage);
        List<String> namesOnPage = onPage(names, page);
        List<String> ids = namesOnPage.stream().map(ExerciseCatalogBrowser::typeId).toList();
        String text = botMessages.text(locale, "catalog.choose_type", page + 1, lastPage + 1);
        screen.clearVideo(chatId);
        screen.show(chatId, text, keyboardFactory.types(locale, namesOnPage, ids, page, lastPage));
    }

    public void showList(long chatId, TgUser user, String type, int requestedPage) {
        showList(chatId, user.getLocale(), user.isAdmin(), type, requestedPage);
    }

    public void clearSearch(long chatId, TgUser user, String type) {
        screen.setSearchQuery(chatId, null);
        showList(chatId, user, type, 0);
    }

    public void showSearchPrompt(long chatId, Locale locale, CatalogPosition position, boolean invalid) {
        screen.clearVideo(chatId);
        String key = invalid ? "catalog.search_invalid" : "catalog.search_prompt";
        screen.show(chatId, botMessages.text(locale, key), keyboardFactory.search(locale, position));
    }

    public void search(long chatId, Locale locale, boolean admin, String type, String query) {
        screen.setSearchQuery(chatId, query);
        showList(chatId, locale, admin, type, 0);
    }

    private void showList(long chatId, Locale locale, boolean admin, String type, int requestedPage) {
        List<Exercise> visible = visibleExercises(admin);
        String typeName = null;
        if (!ALL_TYPES.equals(type)) {
            List<String> availableTypes = typeNames(visible);
            typeName = availableTypes.stream().filter(name -> typeId(name).equals(type)).findFirst().orElse(null);
            if (typeName == null) {
                showTypes(chatId, locale, availableTypes, 0);
                return;
            }
        }
        String selectedType = typeName;
        String query = screen.searchQuery(chatId);
        String normalizedQuery = query == null ? null : query.toLowerCase(Locale.ROOT);
        List<Exercise> filtered = visible.stream()
                .filter(exercise -> selectedType == null || exercise.getTypes().stream().anyMatch(value -> value.getName().equals(selectedType)))
                .filter(exercise -> normalizedQuery == null || exercise.getName().toLowerCase(Locale.ROOT).contains(normalizedQuery))
                .toList();
        int lastPage = lastPage(filtered.size());
        int page = page(requestedPage, lastPage);
        String title = typeName == null ? botMessages.text(locale, "catalog.all") : escape(typeName);
        String text = botMessages.text(locale, "catalog.list", title, page + 1, lastPage + 1);
        if (query != null) {
            text += "\n" + botMessages.text(locale, "catalog.search_query", escape(query));
        }
        if (filtered.isEmpty()) {
            text += "\n" + botMessages.text(locale, query == null ? "catalog.empty" : "catalog.search_empty");
        }
        screen.clearVideo(chatId);
        screen.show(chatId, text, keyboardFactory.exercises(locale, onPage(filtered, page), type, page, lastPage, query != null));
    }

    public void showCard(long chatId, TgUser user, int exerciseId) {
        showCard(chatId, user, exerciseId, ALL_TYPES, 0);
    }

    public void showCard(long chatId, TgUser user, int exerciseId, String type, int page) {
        showCard(chatId, user.getLocale(), user.isAdmin(), exerciseId, new CatalogPosition(type, page), true);
    }

    void refreshCard(long chatId, Locale locale, int exerciseId, CatalogPosition position, boolean videoChanged) {
        if (videoChanged) {
            screen.clearVideo(chatId);
        }
        showCard(chatId, locale, true, exerciseId, position, videoChanged);
    }

    private void showCard(long chatId, Locale locale, boolean admin, int exerciseId, CatalogPosition position, boolean showVideo) {
        Exercise exercise = exerciseRepository.findById(exerciseId).filter(value -> isVisible(value, admin)).orElse(null);
        if (exercise == null) {
            screen.clearVideo(chatId);
            screen.show(
                    chatId,
                    botMessages.text(locale, "catalog.not_found"),
                    keyboardFactory.card(locale, false, exerciseId, position.type(), position.page())
            );
            return;
        }
        boolean hasVideo = hasVideo(exercise);
        String unavailable = botMessages.text(locale, "catalog.video_unavailable");
        if (!hasVideo) {
            screen.clearVideo(chatId);
        } else if (showVideo) {
            exerciseRepository.cacheVideoFileId(exercise, screen.showVideo(chatId, exercise, unavailable));
        }
        String text = cardText(exercise, locale, admin);
        if (!hasVideo) {
            text += "\n" + unavailable;
        }
        List<String> parts = cardParts(text);
        InlineKeyboardMarkup keyboard = keyboardFactory.card(locale, admin, exerciseId, position.type(), position.page());
        screen.show(chatId, parts.getFirst(), keyboard, parts.subList(1, parts.size()));
    }

    void showReviewCard(long chatId, Locale locale, ExerciseEditState state, String note, InlineKeyboardMarkup keyboard) {
        Exercise exercise = state.exercise();
        String unavailable = botMessages.text(locale, "catalog.video_unavailable");
        boolean video = hasVideo(exercise);
        if (video) {
            exerciseRepository.cacheVideoFileId(exercise, screen.showReviewVideo(chatId, state, unavailable));
        }
        String text = cardText(exercise, locale, true);
        if (!video) {
            text += "\n" + unavailable;
        }
        screen.showEditor(chatId, state, cardParts(text + "\n\n" + note), keyboard);
    }

    private boolean hasVideo(Exercise exercise) {
        return hasText(exercise.getFileId()) || hasText(exercise.getVideoPath());
    }

    private String cardText(Exercise exercise, Locale locale, boolean admin) {
        String unit = botMessages.text(locale, exercise.getRepsUnit() == RepsUnit.SEC ? "catalog.seconds" : "catalog.repetitions");
        boolean fixed = Boolean.TRUE.equals(exercise.getStaticReps());
        String mode = botMessages.text(locale, fixed ? "editor.fixed" : "editor.calculated");
        String amountLabel = botMessages.text(locale, fixed ? "catalog.fixed_value" : "catalog.base_value");
        String text = botMessages.text(
                locale,
                "catalog.exercise_card",
                exercise.getName(),
                valueOrDash(String.join(", ", typeNames(List.of(exercise)))),
                mode,
                amountLabel,
                fixed ? exercise.getStaticRepsValue() : exercise.getDynamicBaseReps(),
                unit,
                yesNo(locale, exercise.getEnabled()),
                valueOrDash(exercise.getSelectionGroup()),
                valueOrDash(exercise.getComment()),
                exercise.getDifficulty()
        );
        if (exercise.isMainExercise()) {
            text += "\n" + botMessages.text(locale, "catalog.variant_reps_percent", Integer.toString(exercise.getVariantRepsPercent()));
        }
        if (admin) {
            text += "\n" + botMessages.text(
                    locale,
                    "catalog.admin_details",
                    exercise.getId().toString(),
                    valueOrDash(exercise.getVideoPath()),
                    valueOrDash(exercise.getFileId()),
                    valueOrDash(Objects.toString(exercise.getAlternativeExerciseId(), null))
            );
        }
        return text;
    }

    private List<String> cardParts(String text) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        while (text.length() - start > MESSAGE_SIZE) {
            int end = start + MESSAGE_SIZE;
            if (Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            parts.add(escape(text.substring(start, end)));
            start = end;
        }
        parts.add(escape(text.substring(start)));
        return parts;
    }

    private List<Exercise> visibleExercises(boolean admin) {
        return exerciseRepository.findAll().stream()
                .filter(exercise -> isVisible(exercise, admin))
                .sorted(Comparator.comparing(Exercise::getName, String.CASE_INSENSITIVE_ORDER).thenComparing(Exercise::getId))
                .toList();
    }

    private boolean isVisible(Exercise exercise, boolean admin) {
        return admin || Boolean.TRUE.equals(exercise.getEnabled());
    }

    private List<String> typeNames(List<Exercise> exercises) {
        return exercises.stream()
                .flatMap(exercise -> exercise.getTypes().stream())
                .map(ExerciseType::getName)
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()))
                .toList();
    }

    private static String typeId(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
    }

    private int lastPage(int size) {
        return Math.max(0, (size - 1) / PAGE_SIZE);
    }

    private int page(int requestedPage, int lastPage) {
        return Math.clamp(requestedPage, 0, lastPage);
    }

    private <T> List<T> onPage(List<T> values, int page) {
        return values.subList(page * PAGE_SIZE, Math.min(values.size(), (page + 1) * PAGE_SIZE));
    }

    private String yesNo(Locale locale, Boolean value) {
        return botMessages.text(locale, Boolean.TRUE.equals(value) ? "catalog.yes" : "catalog.no");
    }

    private String valueOrDash(String value) {
        return hasText(value) ? value : "—";
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
