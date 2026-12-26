package su.msk.nlx2.challengebot.service.bot.catalog;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.model.message.CatalogPosition;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.message.ExerciseEditState;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;

@Component
@RequiredArgsConstructor
public class CatalogScreen {
    private final MessageSender sender;
    private final ConversationService conversations;
    private final Map<Long, Screen> screens = new ConcurrentHashMap<>();

    public boolean open(long chatId, Integer messageId) {
        Screen screen = screens.computeIfAbsent(chatId, ignored -> new Screen());
        if (screen.messageId == null) {
            screen.messageId = messageId;
        }
        return Objects.equals(screen.messageId, messageId);
    }

    public void show(long chatId, String html, InlineKeyboardMarkup keyboard) {
        show(chatId, html, keyboard, List.of());
    }

    void show(long chatId, String html, InlineKeyboardMarkup keyboard, List<String> details) {
        Screen screen = screens.computeIfAbsent(chatId, ignored -> new Screen());
        Integer messageId = showMessage(chatId, screen.messageId, html, screen.temporaryKeyboard == null ? keyboard : screen.temporaryKeyboard);
        if (messageId == null) {
            return;
        }
        screen.messageId = messageId;
        screen.html = html;
        screen.keyboard = keyboard;
        showDetails(chatId, screen.catalog, details);
    }

    void showEditor(long chatId, ExerciseEditState state, String html, InlineKeyboardMarkup keyboard) {
        showEditor(chatId, state, List.of(html), keyboard);
    }

    void showEditor(long chatId, ExerciseEditState state, List<String> parts, InlineKeyboardMarkup keyboard) {
        Screen screen = screens.computeIfAbsent(chatId, ignored -> new Screen());
        synchronized (screen) {
            if (state == null || currentEditor(chatId, state)) {
                // Длинная карточка заканчивается сообщением с кнопками. Видео и пояснения каталога принадлежат другому экрану.
                renderEditor(chatId, screen, parts.getLast(), keyboard, parts.subList(0, parts.size() - 1));
            }
        }
    }

    private boolean currentEditor(long chatId, ExerciseEditState state) {
        return conversations.find(chatId)
                .map(ConversationSession::getExerciseEdit)
                .filter(active -> active.token().equals(state.token()))
                .isPresent();
    }

    void rememberSearch(long chatId) {
        Screen screen = screens.computeIfAbsent(chatId, ignored -> new Screen());
        screen.pendingSearch = conversations.find(chatId)
                .filter(session -> session.getStep() == ConversationStep.CATALOG_SEARCH)
                .map(ConversationSession::getCatalogSearchPosition)
                .orElse(null);
    }

    String showReviewVideo(long chatId, ExerciseEditState state, String unavailable) {
        Screen screen = screens.computeIfAbsent(chatId, ignored -> new Screen());
        synchronized (screen) {
            return currentEditor(chatId, state) ? showVideo(chatId, screen.review, state.exercise(), unavailable) : null;
        }
    }

    private void renderEditor(long chatId, Screen screen, String html, InlineKeyboardMarkup keyboard, List<String> details) {
        Integer previous = screen.editorMessageId;
        boolean moveAfterDetails = !details.isEmpty() && !screen.review.details.equals(details);
        showDetails(chatId, screen.review, details);
        if (screen.review.detailIds.size() != details.size()) {
            closeEditor(chatId);
            return;
        }
        Integer messageId = showMessage(chatId, moveAfterDetails ? null : previous, html, keyboard);
        if (messageId != null) {
            screen.editorMessageId = messageId;
            if (moveAfterDetails) {
                retire(chatId, previous);
            }
        } else {
            closeEditor(chatId);
        }
    }

    private void showDetails(long chatId, Attachments attachments, List<String> details) {
        if (attachments.details.equals(details) && attachments.detailIds.size() == details.size()) {
            return;
        }
        attachments.detailIds.forEach(id -> sender.deleteMessage(chatId, id));
        attachments.detailIds.clear();
        for (String detail : details) {
            Integer id = sender.sendTextWithResult(chatId, detail).messageId();
            if (id != null) {
                attachments.detailIds.add(id);
            }
        }
        attachments.details = attachments.detailIds.size() == details.size() ? details : List.of();
    }

    public boolean isEditorMessage(long chatId, Integer messageId) {
        Screen screen = screens.get(chatId);
        return screen != null && messageId != null && messageId.equals(screen.editorMessageId);
    }

    boolean hasEditor(long chatId) {
        Screen screen = screens.get(chatId);
        return screen != null && screen.editorMessageId != null;
    }

    public boolean isCatalogMessage(long chatId, Integer messageId) {
        Screen screen = screens.get(chatId);
        return screen != null && messageId != null && messageId.equals(screen.messageId);
    }

    void suspendCard(long chatId, InlineKeyboardMarkup navigation) {
        Screen screen = screens.get(chatId);
        if (screen != null && screen.editorMessageId != null && screen.messageId != null && screen.keyboard != null
                && sender.editKeyboard(chatId, screen.messageId, navigation)) {
            screen.temporaryKeyboard = navigation;
        }
    }

    public void discardReview(long chatId, int messageId) {
        Screen screen = screens.get(chatId);
        if (screen == null) {
            return;
        }
        // Планировщик может опубликовать день, пока бот показывает новое поле или страницу выбора.
        synchronized (screen) {
            ConversationSession session = conversations.find(chatId).orElse(null);
            if (session == null || session.getReviewEdit() == null || session.getReviewEdit().messageId() != messageId) {
                return;
            }
            closeEditor(chatId);
        }
    }

    void clearEditorInput(long chatId) {
        ConversationSession session = conversations.find(chatId).filter(current -> current.getStep() == ConversationStep.EXERCISE_EDIT).orElse(null);
        if (session != null && conversations.clear(chatId, session) && session.getExerciseEdit() != null) {
            Integer prompt = session.getExerciseEdit().promptMessageId();
            if (prompt != null) {
                sender.deleteMessage(chatId, prompt);
            }
        }
    }

    void closeEditor(long chatId) {
        Screen screen = screens.get(chatId);
        if (screen == null) {
            clearEditorInput(chatId);
            return;
        }
        synchronized (screen) {
            clearEditorInput(chatId);
            Integer editorMessageId = screen.editorMessageId;
            screen.editorMessageId = null;
            retire(chatId, editorMessageId);
            clearAttachments(chatId, screen.review);
            if (screen.pendingSearch != null) {
                if (conversations.find(chatId).isEmpty()) {
                    conversations.start(chatId, ConversationStep.CATALOG_SEARCH).setCatalogSearchPosition(screen.pendingSearch);
                }
                screen.pendingSearch = null;
            }
            if (screen.temporaryKeyboard != null) {
                screen.temporaryKeyboard = null;
                if (!sender.editKeyboard(chatId, screen.messageId, screen.keyboard)) {
                    show(chatId, screen.html, screen.keyboard, screen.catalog.details);
                }
            }
        }
    }

    String searchQuery(long chatId) {
        Screen screen = screens.get(chatId);
        return screen == null ? null : screen.searchQuery;
    }

    void setSearchQuery(long chatId, String query) {
        screens.computeIfAbsent(chatId, ignored -> new Screen()).searchQuery = query;
    }

    String showVideo(long chatId, Exercise exercise, String unavailable) {
        Screen screen = screens.computeIfAbsent(chatId, ignored -> new Screen());
        return showVideo(chatId, screen.catalog, exercise, unavailable);
    }

    private String showVideo(long chatId, Attachments attachments, Exercise exercise, String unavailable) {
        if (attachments.preview != null && attachments.preview.matches(exercise)) {
            return null;
        }
        clearVideo(chatId, attachments);
        SentMessageInfo sent = sender.sendVideo(chatId, exercise, "", unavailable);
        if (sent.messageId() != null) {
            attachments.preview = new Preview(exercise.getId(), exercise.getVideoPath(), exercise.getFileId(), sent.fileId(), sent.messageId());
        }
        return sent.fileId();
    }

    void clearVideo(long chatId) {
        Screen screen = screens.get(chatId);
        if (screen != null) {
            clearVideo(chatId, screen.catalog);
        }
    }

    private void clearVideo(long chatId, Attachments attachments) {
        if (attachments.preview != null) {
            sender.deleteMessage(chatId, attachments.preview.messageId());
            attachments.preview = null;
        }
    }

    private void clearAttachments(long chatId, Attachments attachments) {
        clearVideo(chatId, attachments);
        attachments.detailIds.forEach(id -> sender.deleteMessage(chatId, id));
        attachments.detailIds.clear();
        attachments.details = List.of();
    }

    public void close(long chatId, Integer keepMessageId) {
        closeEditor(chatId);
        conversations.clear(chatId, ConversationStep.CATALOG_SEARCH);
        Screen screen = screens.remove(chatId);
        if (screen == null) {
            return;
        }
        clearAttachments(chatId, screen.catalog);
        if (!Objects.equals(screen.messageId, keepMessageId)) {
            retire(chatId, screen.messageId);
        }
    }

    private Integer showMessage(long chatId, Integer previousId, String html, InlineKeyboardMarkup keyboard) {
        if (previousId != null && sender.editText(chatId, previousId, html, keyboard)) {
            return previousId;
        }
        Integer messageId = sender.sendTextWithResult(chatId, html, keyboard).messageId();
        if (messageId != null) {
            retire(chatId, previousId);
        }
        return messageId;
    }

    private void retire(long chatId, Integer messageId) {
        if (messageId != null && !sender.deleteMessage(chatId, messageId)) {
            sender.clearInlineKeyboard(chatId, messageId);
        }
    }

    private static class Screen {
        private Integer messageId;
        private String html;
        private InlineKeyboardMarkup keyboard;
        private InlineKeyboardMarkup temporaryKeyboard;
        private Integer editorMessageId;
        private String searchQuery;
        private CatalogPosition pendingSearch;
        private final Attachments catalog = new Attachments();
        private final Attachments review = new Attachments();
    }

    private static class Attachments {
        private Preview preview;
        private List<String> details = List.of();
        private final List<Integer> detailIds = new ArrayList<>();
    }

    private record Preview(Integer exerciseId, String path, String requestedFileId, String sentFileId, int messageId) {
        boolean matches(Exercise exercise) {
            return exerciseId.equals(exercise.getId()) && Objects.equals(path, exercise.getVideoPath())
                    && (Objects.equals(requestedFileId, exercise.getFileId()) || Objects.equals(sentFileId, exercise.getFileId()));
        }
    }
}
