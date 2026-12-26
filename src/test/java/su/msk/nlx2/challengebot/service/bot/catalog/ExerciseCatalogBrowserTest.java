package su.msk.nlx2.challengebot.service.bot.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.model.request.ForceReply;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.transaction.support.TransactionTemplate;
import su.msk.nlx2.challengebot.config.LocalizationProperties;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.model.message.CatalogPosition;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.model.type.RepsUnit;
import su.msk.nlx2.challengebot.model.type.UserRole;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ExerciseTypeRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ChallengeReviewService;
import su.msk.nlx2.challengebot.service.DailyRunner;
import su.msk.nlx2.challengebot.service.ExerciseAlternativeService;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.callback.user.ExerciseCatalogActionHandler;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseCatalogKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseEditorKeyboard;
import su.msk.nlx2.challengebot.service.bot.keyboard.UserKeyboardFactory;

// Проверяем каталог в личке через кнопки меню, фильтра, страниц и карточки.
class ExerciseCatalogBrowserTest {
    private static final long CHAT_ID = 101L;
    private static final int MENU_ID = 15;
    private static final int EDITOR_ID = 16;
    private static final int SUMMARY_ID = 17;
    private static final String TYPE = "Balance: равновесие & координация (длинное название для проверки лимита Telegram)";
    private final ExerciseRepository repository = mock(ExerciseRepository.class);
    private final MessageSender sender = mock(MessageSender.class);
    private final BotMessages messages = messages();
    private final ExerciseCatalogKeyboardFactory keyboards = new ExerciseCatalogKeyboardFactory(messages);
    private final ConversationService conversations = new ConversationService();
    private final CatalogScreen screen = new CatalogScreen(sender, conversations);
    private final ExerciseCatalogBrowser browser = new ExerciseCatalogBrowser(repository, messages, screen, keyboards);
    private final ChallengeReviewService reviews = mock(ChallengeReviewService.class);
    private final DailyRunner dailyRunner = mock(DailyRunner.class);
    private final ExerciseCatalogEditor editor = new ExerciseCatalogEditor(
            repository,
            mock(ExerciseTypeRepository.class),
            mock(TransactionTemplate.class),
            conversations,
            sender,
            messages,
            new ExerciseEditorKeyboard(messages),
            browser,
            new ExerciseAlternativeService(repository),
            screen,
            reviews,
            dailyRunner
    );
    private final ExerciseCatalogActionHandler handler = new ExerciseCatalogActionHandler(browser, editor, conversations);

    @BeforeEach
    void openMenu() {
        screen.open(CHAT_ID, MENU_ID);
        when(sender.editText(eq(CHAT_ID), eq(MENU_ID), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(true);
    }

    // Администратор открывает вторую страницу по типу и возвращается на неё через редактор и карточку.
    @Test
    void returnsToTheSameFilteredPage() {
        TgUser user = user(UserRole.ADMIN);
        List<Exercise> exercises = new ArrayList<>();
        for (int id = 1; id <= 9; id++) {
            exercises.add(exercise(id, "Balance 0" + id, TYPE, true));
        }
        Exercise last = exercises.getLast();
        last.setFileId("balance-video");
        when(sender.sendVideo(CHAT_ID, last, "", "Video is unavailable.")).thenReturn(new SentMessageInfo(25, "balance-video"));
        exercises.add(exercise(10, "Other type", "Mobility", true));
        exercises.add(exercise(11, "Disabled", "Mobility", false));
        when(repository.findAll()).thenReturn(exercises);
        when(repository.findById(last.getId())).thenReturn(Optional.of(last));
        stubEditor();
        InOrder sent = inOrder(sender);

        InlineKeyboardMarkup mainMenu = new UserKeyboardFactory(messages).mainMenu(user.getLocale(), user.isAdmin(), false);
        handler.handle(CHAT_ID, user, callback(mainMenu, "📚 Exercise catalog"));
        InlineKeyboardMarkup all = nextKeyboard(sent, "📚 All exercises · page 1 of 2");
        handler.handle(CHAT_ID, user, callback(all, "🏷️ By muscle group"));
        InlineKeyboardMarkup types = nextKeyboard(sent, "🏷️ By muscle group · page 1 of 1\nChoose a muscle group or exercise type.");
        handler.handle(CHAT_ID, user, callback(types, TYPE));

        String title = "📚 " + TYPE.replace("&", "&amp;");
        InlineKeyboardMarkup first = nextKeyboard(sent, title + " · page 1 of 2");
        handler.handle(CHAT_ID, user, callback(first, "Next ›"));
        InlineKeyboardMarkup second = nextKeyboard(sent, title + " · page 2 of 2");
        assertThat(buttonLabels(second)).contains("Balance 09").doesNotContain("Disabled", "Other type");
        handler.handle(CHAT_ID, user, callback(second, "Balance 09"));
        InlineKeyboardMarkup card = nextKeyboard(sent, null);
        editor.handle(CHAT_ID, user, callback(card, "✏️ Edit"));
        InlineKeyboardMarkup edit = openedEditor(sent);
        editor.handle(CHAT_ID, user, callback(edit, "⚙️ Calculation mode"));
        InlineKeyboardMarkup mode = editedKeyboard(sent, EDITOR_ID, "⚙️ Calculation mode\nCurrent value: Dynamic");
        editor.handle(CHAT_ID, user, callback(mode, "Cancel"));
        InlineKeyboardMarkup returned = editedKeyboard(sent, EDITOR_ID, null);
        editor.handle(CHAT_ID, user, callback(returned, "← Back to exercise"));
        verify(sender).deleteMessage(CHAT_ID, EDITOR_ID);
        verify(sender, never()).deleteMessage(CHAT_ID, 25);
        handler.handle(CHAT_ID, user, callback(card, "← Back to list"));
        assertThat(buttonLabels(nextKeyboard(sent, title + " · page 2 of 2"))).isEqualTo(buttonLabels(second));
        verify(sender).sendVideo(CHAT_ID, last, "", "Video is unavailable.");
        verify(sender).deleteMessage(CHAT_ID, 25);
        verify(sender).sendTextWithResult(eq(CHAT_ID), anyString(), any(InlineKeyboardMarkup.class));
    }

    // Старый фильтр по удалённому типу возвращает к выбору актуальных типов.
    @Test
    void offersTypesAgainWhenTheSelectedTypeDisappears() {
        Exercise removed = exercise(13, "One", TYPE, true);
        Exercise available = exercise(14, "Two", "Mobility", true);
        when(repository.findAll()).thenReturn(List.of(removed, available), List.of(available));
        InOrder sent = inOrder(sender);
        TgUser user = user(UserRole.USER);

        handler.handle(CHAT_ID, user, "xca:types:0");
        InlineKeyboardMarkup original = nextKeyboard(sent, "🏷️ By muscle group · page 1 of 1\nChoose a muscle group or exercise type.");
        handler.handle(CHAT_ID, user, callback(original, TYPE));
        InlineKeyboardMarkup current = nextKeyboard(sent, "🏷️ By muscle group · page 1 of 1\nChoose a muscle group or exercise type.");
        assertThat(buttonLabels(current)).contains("All groups", "Mobility").doesNotContain(TYPE);
    }

    // Карточка и редактор показывают нагрузку выбранного режима, технические сведения доступны администратору.
    @Test
    void videoDetailsAndEditingAreRestrictedToAdmins() {
        Exercise exercise = exercise(13, "One < two", "Mobility", true);
        exercise.setComment("Keep your hands & feet steady.");
        exercise.setSelectionGroup("2");
        exercise.setAlternativeExerciseId(8);
        exercise.setBaseReps(10);
        exercise.setDifficulty(4);
        exercise.setStaticReps(true);
        exercise.setStaticRepsValue(15);
        exercise.setRepsUnit(RepsUnit.SEC);
        exercise.setVideoPath("./videos/example.mp4");
        exercise.setFileId("fixture-file-id");
        when(sender.sendVideo(CHAT_ID, exercise, "", "Video is unavailable.")).thenReturn(new SentMessageInfo(25, "fixture-file-id"));
        when(repository.findById(13)).thenReturn(Optional.of(exercise));
        stubEditor();
        InOrder sent = inOrder(sender);

        browser.showCard(CHAT_ID, user(UserRole.USER), 13);
        sent.verify(sender).sendVideo(CHAT_ID, exercise, "", "Video is unavailable.");
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<InlineKeyboardMarkup> keys = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        sent.verify(sender).editText(eq(CHAT_ID), eq(MENU_ID), text.capture(), keys.capture());
        assertThat(text.getValue()).startsWith("📄 One &lt; two")
                .contains(
                        "Types: Mobility",
                        "Calculation mode: Fixed",
                        "Fixed standard load: 15",
                        "Load unit: Seconds",
                        "Enabled: Yes",
                        "Main exercise group: 2",
                        "Difficulty: 4/5",
                        "Keep your hands &amp; feet steady."
                )
                .doesNotContain("Base load:", "./videos/example.mp4", "fixture-file-id", "Configured alternative ID:");
        assertThat(buttonLabels(keys.getValue())).containsExactly("← Back to list");

        TgUser admin = user(UserRole.ADMIN);
        editor.handle(CHAT_ID, admin, "xed:open:13");
        assertThat(buttonLabels(openedEditor(sent))).contains("📌 Fixed standard load").doesNotContain("🏋️ Base amount");
        editor.close(CHAT_ID);

        // Старая динамическая запись хранит базу 10 и добавку 15, которые должны отображаться одним числом.
        exercise.setStaticReps(false);
        browser.showCard(CHAT_ID, admin, 13);
        sent.verify(sender).editText(eq(CHAT_ID), eq(MENU_ID), text.capture(), keys.capture());
        assertThat(text.getValue()).contains(
                "Calculation mode: Dynamic",
                "Base load: 25",
                "Exercise ID: 13",
                "Video path: ./videos/example.mp4",
                "Telegram file_id: fixture-file-id",
                "Configured alternative ID: 8"
        ).doesNotContain("Constant amount", "Fixed standard load:");
        assertThat(callback(keys.getValue(), "✏️ Edit")).isEqualTo("xed:open:13");

        editor.handle(CHAT_ID, admin, callback(keys.getValue(), "✏️ Edit"));
        InlineKeyboardMarkup edit = openedEditor(sent);
        assertThat(buttonLabels(edit)).contains("🏋️ Base amount")
                .doesNotContain("Constant amount added to base load", "📌 Fixed standard load");
        when(sender.sendTextWithResult(eq(CHAT_ID), anyString(), any(ForceReply.class))).thenReturn(new SentMessageInfo(26, null));
        editor.handle(CHAT_ID, admin, callback(edit, "🏋️ Base amount"));
        editedKeyboard(sent, EDITOR_ID, "🏋️ Base amount\nCurrent value: 25");
    }

    // Выключенное упражнение скрыто даже по прямой кнопке, а у администратора отмечено в списке.
    @Test
    void onlyAdminsCanOpenDisabledExercises() {
        Exercise exercise = exercise(7, "Low squat", "Mobility", false);
        when(repository.findAll()).thenReturn(List.of(exercise));
        when(repository.findById(7)).thenReturn(Optional.of(exercise));
        InOrder sent = inOrder(sender);

        browser.showCard(CHAT_ID, user(UserRole.USER), 7);
        InlineKeyboardMarkup unavailable = nextKeyboard(sent, "📄 This exercise is unavailable.");
        assertThat(buttonLabels(unavailable)).containsExactly("← Back to list");

        conversations.start(CHAT_ID, ConversationStep.EXERCISE_EDIT);
        handler.handle(CHAT_ID, user(UserRole.ADMIN), ExerciseCatalogKeyboardFactory.OPEN);
        assertThat(conversations.find(CHAT_ID)).isEmpty();
        InlineKeyboardMarkup list = nextKeyboard(sent, "📚 All exercises · page 1 of 1");
        assertThat(buttonLabels(list)).contains("Low squat (disabled)");
        handler.handle(CHAT_ID, user(UserRole.ADMIN), callback(list, "Low squat (disabled)"));
        assertThat(callback(nextKeyboard(sent, null), "✏️ Edit")).isEqualTo("xed:open:7");
    }

    // Если Telegram отклоняет правку, каталог заменяет экран и снимает кнопки с недоступного для удаления сообщения.
    @Test
    void replacesAnUneditableScreenOnlyOnce() {
        int replacementId = 16;
        TgUser user = user(UserRole.ADMIN);
        when(sender.editText(eq(CHAT_ID), eq(MENU_ID), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(false);
        when(sender.sendTextWithResult(eq(CHAT_ID), anyString(), any(InlineKeyboardMarkup.class)))
                .thenReturn(new SentMessageInfo(replacementId, null));
        when(sender.editText(eq(CHAT_ID), eq(replacementId), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(true);

        handler.handle(CHAT_ID, user, ExerciseCatalogKeyboardFactory.OPEN);
        handler.handle(CHAT_ID, user, "xca:types:0");

        verify(sender).sendTextWithResult(eq(CHAT_ID), anyString(), any(InlineKeyboardMarkup.class));
        verify(sender).clearInlineKeyboard(CHAT_ID, MENU_ID);
        verify(sender).editText(
                eq(CHAT_ID),
                eq(replacementId),
                eq("🏷️ By muscle group · page 1 of 1\nChoose a muscle group or exercise type."),
                any(InlineKeyboardMarkup.class)
        );
    }

    // Временная карточка из сводки показывает данные каталога и исходную формулу. При закрытии убирается только её видео.
    @Test
    void showsTheFullReviewCardWithoutReplacingTheOpenCatalog() {
        TgUser admin = user(UserRole.ADMIN);
        Exercise previous = exercise(13, "Regular exercise", "Legs", true);
        previous.setFileId("catalog-video");
        when(repository.findById(13)).thenReturn(Optional.of(previous));
        when(sender.sendVideo(CHAT_ID, previous, "", "Video is unavailable.")).thenReturn(new SentMessageInfo(25, "catalog-video"));
        browser.showCard(CHAT_ID, admin, 13);

        Exercise selected = exercise(14, "A < B", "Arms", true);
        selected.setSelectionGroup("1");
        selected.setVariantRepsPercent(65);
        selected.setComment("Do # reps & hold [2*#] seconds.");
        selected.setFileId("review-video");
        when(sender.sendVideo(CHAT_ID, selected, "", "Video is unavailable.")).thenReturn(new SentMessageInfo(26, "review-video"));
        stubEditor();
        editor.openForReview(admin, reviewAssignment(selected), SUMMARY_ID);
        ArgumentCaptor<InlineKeyboardMarkup> buttons = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(sender).sendTextWithResult(eq(CHAT_ID), text.capture(), buttons.capture());
        assertThat(text.getValue()).contains(
                "📄 A &lt; B",
                "Types: Arms",
                "Calculation mode: Dynamic",
                "Difficulty: 4/5",
                "Do # reps &amp; hold [2*#] seconds.",
                "Rep adjustment: 65%",
                "Exercise ID: 14"
        );
        assertThat(buttonLabels(buttons.getValue())).contains("Replace exercise", "Rep adjustment (%)", "📝 Description", "← Back to day summary");

        // После просмотра вариантов без замены нужно вернуться к той же карточке без повторной отправки ролика.
        InOrder sent = inOrder(sender);
        editor.handle(CHAT_ID, admin, callback(buttons.getValue(), "Replace exercise"));
        InlineKeyboardMarkup empty = editedKeyboard(sent, EDITOR_ID, null);
        editor.handle(CHAT_ID, admin, callback(empty, "← Back to exercise"));
        InlineKeyboardMarkup card = editedKeyboard(sent, EDITOR_ID, null);
        editor.handle(CHAT_ID, admin, callback(card, "← Back to day summary"));
        verify(sender).sendVideo(CHAT_ID, selected, "", "Video is unavailable.");
        verify(sender).deleteMessage(CHAT_ID, EDITOR_ID);
        verify(sender).deleteMessage(CHAT_ID, 26);
        verify(sender, never()).deleteMessage(CHAT_ID, 25);
        verify(sender, never()).deleteMessage(CHAT_ID, MENU_ID);
        verify(sender, never()).editKeyboard(eq(CHAT_ID), eq(SUMMARY_ID), any());
        assertThat(screen.isCatalogMessage(CHAT_ID, MENU_ID)).isTrue();
    }

    // Из списка замен принимается только актуальная страница. Успешная замена закрывает карточку и обновляет сводку этого дня.
    @Test
    void rejectsDelayedReplacementAndRefreshesTheDayAfterSelection() {
        TgUser admin = user(UserRole.ADMIN);
        List<Exercise> choices = new ArrayList<>();
        for (int id = 1; id <= 9; id++) {
            choices.add(exercise(id, "Choice " + id, "Back", true));
        }
        when(reviews.replacementOptions(18, 3, admin)).thenReturn(choices);
        when(dailyRunner.replaceReview(18, 3, 9, admin)).thenReturn(ProgramActionResult.SUCCESS);
        stubEditor();
        InOrder sent = inOrder(sender);
        editor.openForReview(admin, reviewAssignment(exercise(14, "Original", "Back", true)), SUMMARY_ID);
        editor.handle(CHAT_ID, admin, callback(openedEditor(sent), "Replace exercise"));
        InlineKeyboardMarkup first = editedKeyboard(sent, EDITOR_ID, null);
        editor.handle(CHAT_ID, admin, callback(first, "Next →"));
        InlineKeyboardMarkup last = editedKeyboard(sent, EDITOR_ID, null);

        // Старая кнопка могла прийти из очереди Telegram уже после перелистывания.
        editor.handle(CHAT_ID, admin, callback(first, "Choice 1"));
        verify(dailyRunner, never()).replaceReview(anyInt(), anyInt(), anyInt(), any());
        assertThat(buttonLabels(last)).contains("Choice 9", "← Previous").doesNotContain("Choice 1");
        editor.handle(CHAT_ID, admin, callback(last, "Choice 9"));
        verify(dailyRunner).refreshExercisePreviews(19);
        verify(sender).deleteMessage(CHAT_ID, EDITOR_ID);
        assertThat(conversations.find(CHAT_ID)).isEmpty();
    }

    // Публикация сводки закрывает именно её открытый редактор со всеми частями длинной карточки и запросом ответа.
    @Test
    void discardsOnlyTheEditedSummaryAndRestoresCatalogSearch() {
        TgUser admin = user(UserRole.ADMIN);
        CatalogPosition position = new CatalogPosition("all", 2);
        conversations.start(CHAT_ID, ConversationStep.CATALOG_SEARCH).setCatalogSearchPosition(position);
        Exercise selected = exercise(14, "Long description", "Arms", true);
        selected.setComment("🧗".repeat(2200));
        selected.setFileId("review-video");
        when(sender.sendVideo(CHAT_ID, selected, "", "Video is unavailable.")).thenReturn(new SentMessageInfo(25, "review-video"));
        when(sender.sendTextWithResult(eq(CHAT_ID), anyString())).thenReturn(new SentMessageInfo(26, null));
        when(sender.sendTextWithResult(eq(CHAT_ID), anyString(), any(ForceReply.class))).thenReturn(new SentMessageInfo(27, null));
        stubEditor();
        InOrder sent = inOrder(sender);
        editor.openForReview(admin, reviewAssignment(selected), SUMMARY_ID);
        sent.verify(sender).sendTextWithResult(eq(CHAT_ID), anyString());
        editor.handle(CHAT_ID, admin, callback(openedEditor(sent), "📝 Description"));

        // Публикация другой сводки не должна закрыть текущий запрос, а повторное закрытие не удаляет сообщения дважды.
        screen.discardReview(CHAT_ID, SUMMARY_ID + 1);
        assertThat(screen.hasEditor(CHAT_ID)).isTrue();
        screen.discardReview(CHAT_ID, SUMMARY_ID);
        screen.discardReview(CHAT_ID, SUMMARY_ID);
        for (int id : List.of(25, 26, 27, EDITOR_ID)) {
            verify(sender).deleteMessage(CHAT_ID, id);
        }
        assertThat(screen.hasEditor(CHAT_ID)).isFalse();
        assertThat(conversations.find(CHAT_ID).orElseThrow().getCatalogSearchPosition()).isEqualTo(position);
    }

    // При отказе Telegram показать кнопки бот убирает уже отправленное видео и оставляет доступной исходную сводку.
    @Test
    void removesTemporaryVideoIfTheReviewCardCannotBeDelivered() {
        Exercise selected = exercise(14, "Original", "Back", true);
        selected.setFileId("review-video");
        when(sender.sendVideo(CHAT_ID, selected, "", "Video is unavailable.")).thenReturn(new SentMessageInfo(25, "review-video"));
        when(sender.sendTextWithResult(eq(CHAT_ID), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(null, null));

        editor.openForReview(user(UserRole.ADMIN), reviewAssignment(selected), SUMMARY_ID);

        // Недоставленная карточка не должна перехватывать сообщения пользователя.
        assertThat(conversations.find(CHAT_ID)).isEmpty();
        verify(sender).deleteMessage(CHAT_ID, 25);
        verify(sender, never()).clearInlineKeyboard(CHAT_ID, SUMMARY_ID);
        verify(sender, never()).deleteMessage(CHAT_ID, SUMMARY_ID);
    }

    private DayExercise reviewAssignment(Exercise exercise) {
        ProgramDay day = new ProgramDay();
        day.setId(19);
        DayExercise assignment = new DayExercise();
        assignment.setId(18);
        assignment.setReviewRevision(3);
        assignment.setExercise(exercise);
        assignment.setProgramDay(day);
        when(reviews.currentEdit(any())).thenReturn(Optional.of(assignment));
        return assignment;
    }

    private void stubEditor() {
        when(sender.sendTextWithResult(eq(CHAT_ID), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(new SentMessageInfo(EDITOR_ID, null));
        when(sender.editText(eq(CHAT_ID), eq(EDITOR_ID), anyString(), any(InlineKeyboardMarkup.class))).thenReturn(true);
    }

    private InlineKeyboardMarkup openedEditor(InOrder sent) {
        ArgumentCaptor<InlineKeyboardMarkup> keys = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        sent.verify(sender).sendTextWithResult(eq(CHAT_ID), anyString(), keys.capture());
        return keys.getValue();
    }

    private InlineKeyboardMarkup nextKeyboard(InOrder sent, String expectedText) {
        return editedKeyboard(sent, MENU_ID, expectedText);
    }

    private InlineKeyboardMarkup editedKeyboard(InOrder sent, int messageId, String expectedText) {
        ArgumentCaptor<InlineKeyboardMarkup> keys = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        sent.verify(sender).editText(eq(CHAT_ID), eq(messageId), expectedText == null ? anyString() : eq(expectedText), keys.capture());
        return keys.getValue();
    }

    private List<String> buttonLabels(InlineKeyboardMarkup keyboard) {
        return Arrays.stream(keyboard.inlineKeyboard()).flatMap(Arrays::stream).map(InlineKeyboardButton::text).toList();
    }

    private String callback(InlineKeyboardMarkup keyboard, String text) {
        String data = Arrays.stream(keyboard.inlineKeyboard())
                .flatMap(Arrays::stream)
                .filter(button -> text.equals(button.text()))
                .map(InlineKeyboardButton::callbackData)
                .findFirst()
                .orElseThrow();
        assertThat(data.getBytes(StandardCharsets.UTF_8)).hasSizeBetween(1, 64);
        return data;
    }

    private TgUser user(UserRole role) {
        TgUser user = new TgUser();
        user.setId(1);
        user.setRole(role);
        user.setLocale(Locale.ENGLISH);
        user.setTgId(CHAT_ID);
        return user;
    }

    private Exercise exercise(int id, String name, String typeName, boolean enabled) {
        ExerciseType type = new ExerciseType();
        type.setName(typeName);
        Exercise exercise = new Exercise();
        exercise.setId(id);
        exercise.setName(name);
        exercise.setBaseReps(10);
        exercise.setDifficulty(4);
        exercise.setEnabled(enabled);
        exercise.getTypes().add(type);
        return exercise;
    }

    private BotMessages messages() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages/messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        return new BotMessages(source, new LocalizationProperties());
    }
}
