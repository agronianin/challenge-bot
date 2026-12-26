package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.DayExercisePreview;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;
import su.msk.nlx2.challengebot.model.bot.ReviewMessage;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.repository.DayExerciseRepository;
import su.msk.nlx2.challengebot.repository.ProgramAdminRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ExerciseFeedbackService;
import su.msk.nlx2.challengebot.service.bot.catalog.CatalogScreen;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeReviewKeyboard;

@Component
@RequiredArgsConstructor
@Slf4j
public class ExerciseReviewSender {
    private final ProgramAdminRepository admins;
    private final DayExerciseRepository assignments;
    private final ExerciseFeedbackService feedback;
    private final PersonalExerciseSender personal;
    private final MessageSender sender;
    private final BotMessages messages;
    private final ChallengeReviewKeyboard keyboard;
    private final CatalogScreen catalog;

    public void sendPreviews(ProgramDay day, List<DayExercise> exercises) {
        for (TgUser admin : admins.findAdministrators(day.getProgram().getId())) {
            try {
                sendPending(day, exercises, admin);
            } catch (RuntimeException e) {
                log.warn("Assignment preview delivery failed for day {}", day.getId());
            }
        }
    }

    private void sendPending(ProgramDay day, List<DayExercise> exercises, TgUser admin) {
        Map<Integer, DayExercisePreview> previous = assignments.findPreviews(day.getId(), admin.getId());
        List<DayExercise> pending = exercises.stream()
                .filter(entry -> !previous.containsKey(entry.getId()) || !previous.get(entry.getId()).matches(entry))
                .toList();
        if (pending.isEmpty()) {
            return;
        }
        Locale locale = messages.resolveLocale(admin, null);
        if (pending.stream().anyMatch(entry -> needsNewCard(entry, previous.get(entry.getId())))) {
            Program program = day.getProgram();
            String chatTitle = program.getChat().getTitle();
            String challenge = chatTitle == null ? "#" + program.getId() : BotMessages.escapeHtml(chatTitle) + " · #" + program.getId();
            sender.sendText(admin.getTgId(), messages.text(locale, "challenge.review.header", day.getDayIndex(), day.getDate(), challenge));
        }
        Map<Integer, PersonalExercise> previews = feedback.preview(exercises, admin);
        for (DayExercise entry : pending) {
            sendCard(entry, previews.get(entry.getId()), admin, locale, previous.get(entry.getId()));
        }
    }

    private boolean needsNewCard(DayExercise entry, DayExercisePreview previous) {
        return previous == null || previous.revision() != entry.getReviewRevision();
    }

    private void sendCard(DayExercise entry, PersonalExercise preview, TgUser admin, Locale locale, DayExercisePreview previous) {
        long chatId = admin.getTgId();
        String caption = caption(entry, preview, locale);
        InlineKeyboardMarkup actions = keyboard.actions(locale, entry);
        if (!needsNewCard(entry, previous)) {
            boolean edited = previous.video()
                    ? sender.editCaption(chatId, previous.messageId(), caption, actions)
                    : sender.editText(chatId, previous.messageId(), caption, actions);
            if (edited) {
                DayExercisePreview updated = new DayExercisePreview(
                        entry.getId(),
                        previous.messageId(),
                        previous.revision(),
                        entry.isReviewApproved(),
                        previous.video()
                );
                assignments.recordPreviewDelivery(admin.getId(), updated);
                return;
            }
        }

        // На новой версии меняется и само видео. Старую карточку убираем только после доставки новой.
        SentMessageInfo sent = preview == null
                ? sender.sendTextWithResult(chatId, caption, actions)
                : sender.sendVideo(chatId, preview.exercise(), caption, caption, actions);
        if (sent.messageId() == null) {
            if (previous != null) {
                sender.clearInlineKeyboard(chatId, previous.messageId());
            }
            return;
        }
        DayExercisePreview next = new DayExercisePreview(
                entry.getId(),
                sent.messageId(),
                entry.getReviewRevision(),
                entry.isReviewApproved(),
                sent.fileId() != null
        );
        if (assignments.recordPreviewDelivery(admin.getId(), next) != 1) {
            sender.clearInlineKeyboard(chatId, sent.messageId());
            return;
        }
        catalog.discardReview(chatId, entry.getId());
        if (previous != null && previous.messageId() != next.messageId() && !sender.deleteMessage(chatId, previous.messageId())) {
            sender.clearInlineKeyboard(chatId, previous.messageId());
        }
    }

    private String caption(DayExercise entry, PersonalExercise preview, Locale locale) {
        Exercise exercise = entry.getExercise();
        String text = preview == null ? personal.skippedText(exercise, locale) : personal.caption(preview, locale);
        if (preview != null && preview.replacement()) {
            text = messages.text(locale, "challenge.review.assigned", BotMessages.escapeHtml(exercise.getName())) + "\n" + text;
        }
        if (exercise.isMainExercise()) {
            text += "\n" + messages.text(locale, "catalog.variant_reps_percent", Integer.toString(exercise.getVariantRepsPercent()));
        }
        if (!Boolean.TRUE.equals(exercise.getEnabled())) {
            text += "\n\n" + messages.text(locale, "challenge.review.disabled");
        } else if (entry.isReviewApproved()) {
            text += "\n\n✅ " + messages.text(locale, "challenge.review.approved");
        }
        return text;
    }

    public void closePreviews(List<ReviewMessage> previews) {
        for (ReviewMessage preview : previews) {
            try {
                if (preview.assignmentId() != null) {
                    catalog.discardReview(preview.chatId(), preview.assignmentId());
                }
                sender.clearInlineKeyboard(preview.chatId(), preview.messageId());
            } catch (RuntimeException e) {
                log.warn("Could not close a review keyboard ({})", e.getClass().getSimpleName());
            }
        }
    }
}
