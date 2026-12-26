package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.WorkoutPreview;
import su.msk.nlx2.challengebot.model.WorkoutPreviewPart;
import su.msk.nlx2.challengebot.model.WorkoutReview;
import su.msk.nlx2.challengebot.model.bot.AlbumVideo;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;
import su.msk.nlx2.challengebot.model.bot.PersonalWorkout;
import su.msk.nlx2.challengebot.model.bot.ReviewMessage;
import su.msk.nlx2.challengebot.model.bot.SentAlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.repository.ProgramAdminRepository;
import su.msk.nlx2.challengebot.repository.WorkoutPreviewRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ExerciseFeedbackService;
import su.msk.nlx2.challengebot.service.bot.catalog.CatalogScreen;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeReviewKeyboard;

@Component
@RequiredArgsConstructor
@Slf4j
public class ExerciseReviewSender {
    private final ProgramAdminRepository admins;
    private final WorkoutPreviewRepository previews;
    private final DailyAssignmentSender assignments;
    private final ExerciseFeedbackService feedback;
    private final MessageSender sender;
    private final BotMessages messages;
    private final ChallengeReviewKeyboard keyboard;
    private final CatalogScreen catalog;

    public void sendPreviews(WorkoutReview review) {
        for (TgUser admin : admins.findAdministrators(review.day().getProgram().getId())) {
            try {
                show(review, admin);
                cleanPreviousMessages(review.day().getId(), admin);
            } catch (RuntimeException e) {
                log.warn("Workout preview delivery failed for day {} ({})", review.day().getId(), e.getClass().getSimpleName());
            }
        }
    }

    private void show(WorkoutReview review, TgUser admin) {
        int dayId = review.day().getId();
        int userId = admin.getId();
        long chatId = admin.getTgId();
        Locale locale = messages.resolveLocale(admin, null);
        Map<Integer, PersonalExercise> personal = feedback.preview(review.assignments(), admin);
        PersonalWorkout workout = assignments.preview(review, personal, locale);
        WorkoutPreview previous = previews.find(dayId, userId).orElse(null);
        List<WorkoutPreviewPart> oldParts = previous == null ? List.of() : previews.parts(dayId, userId);
        List<WorkoutPreviewPart> parts = partsForEdit(workout, oldParts);
        String body = workout.messages().getLast();
        String version = review.sourceVersion(admin, personal);
        if (previous != null && previous.sourceVersion().equals(version) && body.equals(previous.bodyHtml()) && oldParts.equals(parts)) {
            return;
        }
        int revision = previous == null ? 0 : previous.revision() + 1;
        InlineKeyboardMarkup actions = keyboard.workout(locale, review, revision);
        if (previous != null) {
            catalog.discardReview(chatId, previous.messageId());
            WorkoutPreview updated = new WorkoutPreview(previous.messageId(), revision, version, body);
            if (parts != null && updateExisting(dayId, admin, updated, actions, oldParts, parts)) {
                return;
            }
        }

        // Сначала доставляем новый альбом со сводкой, затем снимаем старые сообщения.
        List<Integer> obsolete = new ArrayList<>();
        if (previous == null) {
            obsolete.addAll(previews.legacyMessages(dayId, userId));
        } else {
            obsolete.add(previous.messageId());
            oldParts.stream().map(WorkoutPreviewPart::messageId).filter(Objects::nonNull).forEach(obsolete::add);
        }
        sendNew(dayId, admin, workout, actions, revision, version, obsolete);
    }

    private void sendNew(
            int dayId,
            TgUser admin,
            PersonalWorkout workout,
            InlineKeyboardMarkup actions,
            int revision,
            String version,
            List<Integer> obsolete
    ) {
        long chatId = admin.getTgId();
        List<Integer> delivered = new ArrayList<>();
        try {
            Map<Integer, Integer> videos = new HashMap<>();
            for (SentAlbumVideo video : assignments.sendPreviewVideos(chatId, workout.videos())) {
                int messageId = video.message().messageId();
                videos.put(video.exercise().getId(), messageId);
                delivered.add(messageId);
            }
            List<WorkoutPreviewPart> parts = videoParts(workout, videos);
            List<String> texts = workout.messages();
            for (String part : texts.subList(0, texts.size() - 1)) {
                int messageId = track(sender.sendTextWithResult(chatId, part), delivered);
                parts.add(new WorkoutPreviewPart(messageId, null, null, part));
            }
            String body = texts.getLast();
            int messageId = track(sender.sendTextWithResult(chatId, body, actions), delivered);
            WorkoutPreview preview = new WorkoutPreview(messageId, revision, version, body);
            previews.save(dayId, admin.getId(), preview, parts, obsolete);
        } catch (RuntimeException failure) {
            delivered.forEach(id -> retire(chatId, id));
            throw failure;
        }
    }

    private int track(SentMessageInfo sent, List<Integer> delivered) {
        if (sent.messageId() == null) {
            throw new IllegalStateException("Telegram did not confirm the preview message");
        }
        delivered.add(sent.messageId());
        return sent.messageId();
    }

    private List<WorkoutPreviewPart> videoParts(PersonalWorkout workout, Map<Integer, Integer> videos) {
        List<WorkoutPreviewPart> parts = new ArrayList<>();
        for (AlbumVideo video : workout.videos()) {
            Exercise exercise = video.exercise();
            String fileId = exercise.getFileId();
            String path = exercise.getVideoPath();
            boolean localFile = MessageSender.existingVideo(path).isPresent();
            if (localFile || fileId != null && !fileId.isBlank()) {
                String source = localFile ? "local:" + path : "telegram:" + fileId;
                parts.add(new WorkoutPreviewPart(videos.get(exercise.getId()), exercise.getId(), source, video.caption()));
            }
        }
        return parts;
    }

    private List<WorkoutPreviewPart> partsForEdit(PersonalWorkout workout, List<WorkoutPreviewPart> previous) {
        List<WorkoutPreviewPart> desired = videoParts(workout, Map.of());
        List<String> texts = workout.messages();
        for (String text : texts.subList(0, texts.size() - 1)) {
            desired.add(new WorkoutPreviewPart(null, null, null, text));
        }
        if (previous.size() != desired.size()) {
            return null;
        }
        for (int i = 0; i < desired.size(); i++) {
            WorkoutPreviewPart old = previous.get(i);
            WorkoutPreviewPart part = desired.get(i);
            if (!Objects.equals(old.exerciseId(), part.exerciseId()) || !Objects.equals(old.videoSource(), part.videoSource())) {
                return null;
            }
            desired.set(i, new WorkoutPreviewPart(old.messageId(), part.exerciseId(), part.videoSource(), part.bodyHtml()));
        }
        return desired;
    }

    private boolean updateExisting(
            int dayId,
            TgUser admin,
            WorkoutPreview updated,
            InlineKeyboardMarkup actions,
            List<WorkoutPreviewPart> previous,
            List<WorkoutPreviewPart> desired
    ) {
        long chatId = admin.getTgId();
        List<WorkoutPreviewPart> changed = new ArrayList<>();
        boolean saved = false;
        try {
            for (int i = 0; i < desired.size(); i++) {
                WorkoutPreviewPart part = desired.get(i);
                if (part.messageId() == null || previous.get(i).bodyHtml().equals(part.bodyHtml())) {
                    continue;
                }
                if (!editPart(chatId, part)) {
                    return false;
                }
                changed.add(previous.get(i));
            }
            if (sender.editText(chatId, updated.messageId(), updated.bodyHtml(), actions)) {
                previews.save(dayId, admin.getId(), updated, desired, List.of());
            } else {
                // Альбом уже актуален. Заменяем только недоступное для правки сообщение с кнопками.
                SentMessageInfo sent = sender.sendTextWithResult(chatId, updated.bodyHtml(), actions);
                if (sent.messageId() == null) {
                    throw new IllegalStateException("Telegram did not accept the revised workout");
                }
                WorkoutPreview next = new WorkoutPreview(sent.messageId(), updated.revision(), updated.sourceVersion(), updated.bodyHtml());
                try {
                    previews.save(dayId, admin.getId(), next, desired, List.of(updated.messageId()));
                } catch (RuntimeException failure) {
                    retire(chatId, sent.messageId());
                    throw failure;
                }
            }
            saved = true;
            return true;
        } finally {
            // Если сводка не дошла, возвращаем прежние подписи до следующей попытки планировщика.
            if (!saved) {
                for (WorkoutPreviewPart old : changed) {
                    editPart(chatId, old);
                }
            }
        }
    }

    private boolean editPart(long chatId, WorkoutPreviewPart part) {
        return part.exerciseId() == null
                ? sender.editText(chatId, part.messageId(), part.bodyHtml(), null)
                : sender.editCaption(chatId, part.messageId(), part.bodyHtml(), null);
    }

    private void cleanPreviousMessages(int dayId, TgUser admin) {
        for (int messageId : previews.pendingCleanup(dayId, admin.getId())) {
            if (retire(admin.getTgId(), messageId)) {
                previews.cleaned(dayId, admin.getId(), messageId);
            }
        }
    }

    private boolean retire(long chatId, int messageId) {
        try {
            return sender.deleteMessage(chatId, messageId) || sender.clearInlineKeyboard(chatId, messageId);
        } catch (RuntimeException e) {
            log.warn("Could not remove a previous workout preview ({})", e.getClass().getSimpleName());
            return false;
        }
    }

    public void closePreviews(List<ReviewMessage> messages) {
        for (ReviewMessage message : messages) {
            try {
                catalog.discardReview(message.chatId(), message.messageId());
                sender.clearInlineKeyboard(message.chatId(), message.messageId());
            } catch (RuntimeException e) {
                log.warn("Could not close a review keyboard ({})", e.getClass().getSimpleName());
            }
        }
    }
}
