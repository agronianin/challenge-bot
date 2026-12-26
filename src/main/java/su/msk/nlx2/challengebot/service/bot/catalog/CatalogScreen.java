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
import su.msk.nlx2.challengebot.model.message.ConversationSession;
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
        if (!screen.details.equals(details)) {
            screen.detailIds.forEach(id -> sender.deleteMessage(chatId, id));
            screen.detailIds.clear();
            for (String detail : details) {
                Integer id = sender.sendTextWithResult(chatId, detail).messageId();
                if (id != null) {
                    screen.detailIds.add(id);
                }
            }
            screen.details = screen.detailIds.size() == details.size() ? details : List.of();
        }
    }

    void showEditor(long chatId, String html, InlineKeyboardMarkup keyboard) {
        Screen screen = screens.computeIfAbsent(chatId, ignored -> new Screen());
        Integer messageId = showMessage(chatId, screen.editorMessageId, html, keyboard);
        if (messageId != null) {
            screen.editorMessageId = messageId;
        }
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

    public void discardReview(long chatId, int assignmentId) {
        ConversationSession session = conversations.find(chatId).orElse(null);
        if (session == null || session.getReviewEdit() == null || session.getReviewEdit().assignmentId() != assignmentId) {
            return;
        }
        if (conversations.clear(chatId, session)) {
            Integer prompt = session.getExerciseEdit().promptMessageId();
            if (prompt != null) {
                sender.deleteMessage(chatId, prompt);
            }
            closeEditor(chatId);
        }
    }

    void closeEditor(long chatId) {
        Screen screen = screens.get(chatId);
        if (screen != null) {
            Integer editorMessageId = screen.editorMessageId;
            screen.editorMessageId = null;
            retire(chatId, editorMessageId);
            if (screen.temporaryKeyboard != null) {
                screen.temporaryKeyboard = null;
                if (!sender.editKeyboard(chatId, screen.messageId, screen.keyboard)) {
                    show(chatId, screen.html, screen.keyboard, screen.details);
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
        if (screen.preview != null && screen.preview.matches(exercise)) {
            return null;
        }
        clearVideo(chatId);
        SentMessageInfo sent = sender.sendVideo(chatId, exercise, "", unavailable);
        if (sent.messageId() != null) {
            screen.preview = new Preview(exercise.getId(), exercise.getVideoPath(), exercise.getFileId(), sent.fileId(), sent.messageId());
        }
        return sent.fileId();
    }

    void clearVideo(long chatId) {
        Screen screen = screens.get(chatId);
        if (screen != null && screen.preview != null) {
            sender.deleteMessage(chatId, screen.preview.messageId());
            screen.preview = null;
        }
    }

    public void close(long chatId, Integer keepMessageId) {
        conversations.clear(chatId, ConversationStep.CATALOG_SEARCH);
        closeEditor(chatId);
        clearVideo(chatId);
        Screen screen = screens.remove(chatId);
        if (screen == null) {
            return;
        }
        screen.detailIds.forEach(id -> sender.deleteMessage(chatId, id));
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
