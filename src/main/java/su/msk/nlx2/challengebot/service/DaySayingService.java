package su.msk.nlx2.challengebot.service;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.DaySaying;
import su.msk.nlx2.challengebot.model.DaySayingPreview;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;
import su.msk.nlx2.challengebot.repository.DaySayingRepository;
import su.msk.nlx2.challengebot.repository.ProgramAdminRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayRepository;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeReviewKeyboard;

@Slf4j
@Service
@RequiredArgsConstructor
public class DaySayingService {
    private final DaySayingRepository sayings;
    private final ProgramAdminRepository admins;
    private final ProgramDayRepository days;
    private final BotMessages messages;
    private final MessageSender sender;
    private final ChallengeReviewKeyboard keyboard;

    @Transactional
    public DaySaying prepare(ProgramDay day) {
        return sayings.find(day.getId()).orElseGet(() -> {
            sayings.choose(day);
            return sayings.find(day.getId()).orElseThrow();
        });
    }

    public String publishedText(int dayId, Locale locale) {
        return sayings.find(dayId).filter(DaySaying::approved).map(saying -> text(saying, locale)).orElse("");
    }

    public String text(DaySaying saying, Locale locale) {
        return BotMessages.escapeHtml(saying.text(locale)) + "\n\n";
    }

    @Transactional
    public ProgramActionResult review(int dayId, int revision, boolean approve, TgUser user) {
        ProgramDay day = days.findById(dayId).orElse(null);
        if (day == null || !day.isRestDay() || !day.isReviewRequired() || !"planned".equals(day.getStatus())
                || day.getProgram().getStatus() == ProgramStatus.PAUSED
                || !user.isAdmin() || user.getId() == null || !admins.isAdministrator(day.getProgram().getId(), user.getId())) {
            return ProgramActionResult.NOT_FOUND;
        }
        DaySaying choice = sayings.find(dayId).orElse(null);
        if (choice == null || choice.revision() != revision) {
            return ProgramActionResult.NOT_FOUND;
        }
        if (choice.approved()) {
            return ProgramActionResult.NO_CHANGES;
        }
        int changed = approve ? sayings.approve(dayId, revision) : sayings.replace(day, revision);
        return changed == 1 ? ProgramActionResult.SUCCESS : ProgramActionResult.NOT_FOUND;
    }

    public boolean isLegacyPreview(int dayId, int messageId, TgUser user) {
        return days.findById(dayId).filter(day -> !day.isRestDay() || !"planned".equals(day.getStatus())).isPresent()
                && sayings.findPreview(dayId, user.getId()).filter(previous -> previous.messageId() == messageId).isPresent();
    }

    public void sendPreviews(ProgramDay day, DaySaying choice) {
        for (TgUser admin : admins.findAdministrators(day.getProgram().getId())) {
            try {
                sendPreview(day, choice, admin);
            } catch (RuntimeException e) {
                log.warn("Saying preview delivery failed for day {}", day.getId());
            }
        }
    }

    private void sendPreview(ProgramDay day, DaySaying choice, TgUser admin) {
        DaySayingPreview previous = sayings.findPreview(day.getId(), admin.getId()).orElse(null);
        if (previous != null && previous.revision() == choice.revision() && previous.approved() == choice.approved()) {
            return;
        }
        Locale locale = messages.resolveLocale(admin, null);
        String header = messages.text(locale, "challenge.saying.header", day.getDayIndex(), day.getDate(), day.getProgram().getId().toString());
        String text = header + "\n\n" + BotMessages.escapeHtml(choice.text(locale));
        if (choice.approved()) {
            text += "\n\n" + messages.text(locale, "challenge.saying.approved");
        }
        InlineKeyboardMarkup actions = choice.approved()
                ? new InlineKeyboardMarkup()
                : keyboard.sayingActions(locale, day.getId(), choice.revision());
        Integer messageId;
        if (previous != null && sender.editText(admin.getTgId(), previous.messageId(), text, actions)) {
            messageId = previous.messageId();
        } else {
            messageId = sender.sendTextWithResult(admin.getTgId(), text, actions).messageId();
        }
        if (messageId != null) {
            sayings.recordPreview(day.getId(), admin.getId(), new DaySayingPreview(messageId, choice.revision(), choice.approved()));
            if (previous != null && previous.messageId() != messageId && !sender.deleteMessage(admin.getTgId(), previous.messageId())) {
                sender.clearInlineKeyboard(admin.getTgId(), previous.messageId());
            }
        }
    }
}
