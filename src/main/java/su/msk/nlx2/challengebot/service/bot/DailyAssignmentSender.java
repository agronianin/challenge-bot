package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.ProgramDayMessage;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.AlbumVideo;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;
import su.msk.nlx2.challengebot.model.bot.SentAlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayMessageRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.DaySayingService;
import su.msk.nlx2.challengebot.service.ExerciseFeedbackService;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseFeedbackKeyboard;

@Service
@Slf4j
@RequiredArgsConstructor
public class DailyAssignmentSender {
    private static final int ALBUM_SIZE = 10;
    private static final int CAPTION_LIMIT = 1024;
    private static final int TEXT_LIMIT = 4096;

    private final DaySayingService sayings;
    private final ExerciseFeedbackService feedback;
    private final PersonalExerciseSender personal;
    private final BotMessages messages;
    private final MessageSender sender;
    private final ChallengeKeyboardFactory keyboards;
    private final ExerciseFeedbackKeyboard ratings;
    private final ExerciseRepository catalog;
    private final ProgramDayMessageRepository groupMessages;

    public void sendGroupDay(ProgramDay day, List<DayExercise> assignments) {
        Locale locale = messages.defaultLocale();
        long chatId = day.getProgram().getChat().getTgChatId();
        List<String> sections = new ArrayList<>();
        sections.add(header(day, locale, "challenge.daily.group.header"));
        if (day.isRestDay()) {
            sections.add(messages.text(locale, "challenge.daily.group.rest_day"));
        } else {
            List<AlbumVideo> videos = new ArrayList<>();
            for (DayExercise entry : assignments) {
                Exercise exercise = entry.getExercise();
                String title = title(exercise);
                videos.add(new AlbumVideo(exercise, title));
                sections.add(title);
            }
            sendVideos(chatId, videos, day);
            sections.add(messages.text(locale, "challenge.daily.group.join_hint"));
        }
        InlineKeyboardMarkup join = keyboards.joinChallengeKeyboard(locale, day.getProgram().getId());
        sendSummary(chatId, sections, join, day);
    }

    public void sendPersonalDay(ProgramDay day, List<DayExercise> assignments, TgUser user, Locale locale) {
        long chatId = user.getTgId();
        String header = header(day, locale, "challenge.daily.private.header");
        if (day.isRestDay()) {
            sender.sendText(chatId, header + "\n\n" + messages.text(locale, "challenge.daily.private.rest_day"));
            return;
        }
        List<AlbumVideo> videos = new ArrayList<>();
        List<String> sections = new ArrayList<>();
        sections.add(header);
        InlineKeyboardMarkup actions = keyboards.completeDayKeyboard(locale, day.getId());
        for (DayExercise assignment : assignments) {
            PersonalExercise issued = feedback.issue(assignment, user);
            if (issued == null) {
                sections.add(personal.skippedText(assignment.getExercise(), locale));
                continue;
            }
            String caption = personal.caption(issued, locale);
            sections.add(caption);
            videos.add(new AlbumVideo(issued.exercise(), visibleLength(caption) <= CAPTION_LIMIT ? caption : title(issued.exercise())));
            if (feedback.isPending(assignment.getId(), issued.exercise().getId(), user)) {
                actions.addRow(ratings.rateButton(locale, assignment.getId(), issued.exercise()));
            }
        }
        try {
            sendVideos(chatId, videos, null);
        } catch (RuntimeException e) {
            // Участник всё равно получит полное текстовое задание и сможет оценить упражнения.
            log.warn("Personal album delivery failed for day {}", day.getId());
        }
        sendSummary(chatId, sections, actions, null);
    }

    private String header(ProgramDay day, Locale locale, String key) {
        return sayings.publishedText(day.getId(), locale) + messages.text(locale, key, day.getDayIndex());
    }

    private String title(Exercise exercise) {
        return "<b>" + BotMessages.escapeHtml(exercise.getName()) + "</b>";
    }

    private void sendVideos(long chatId, List<AlbumVideo> videos, ProgramDay groupDay) {
        for (int start = 0; start < videos.size(); start += ALBUM_SIZE) {
            List<SentAlbumVideo> album = sender.sendAlbum(chatId, videos.subList(start, Math.min(start + ALBUM_SIZE, videos.size())));
            if (groupDay != null) {
                album.forEach(video -> saveGroupMessage(groupDay, video.message()));
            }
            album.forEach(video -> catalog.cacheVideoFileId(video.exercise(), video.message().fileId()));
        }
    }

    private void sendSummary(long chatId, List<String> sections, InlineKeyboardMarkup actions, ProgramDay groupDay) {
        // При длинных описаниях переносим целые упражнения, чтобы не разрывать разметку и HTML-сущности.
        StringBuilder text = new StringBuilder();
        int length = 0;
        for (String section : sections) {
            int sectionLength = visibleLength(section);
            if (!text.isEmpty() && length + 2 + sectionLength > TEXT_LIMIT) {
                if (groupDay != null) {
                    saveGroupMessage(groupDay, sender.sendTextWithResult(chatId, text.toString()));
                } else {
                    sender.sendText(chatId, text.toString());
                }
                text.setLength(0);
                length = 0;
            }
            if (!text.isEmpty()) {
                text.append("\n\n");
                length += 2;
            }
            text.append(section);
            length += sectionLength;
        }
        if (groupDay != null) {
            saveGroupMessage(groupDay, sender.sendTextWithResult(chatId, text.toString(), actions));
        } else {
            sender.sendText(chatId, text.toString(), actions);
        }
    }

    private int visibleLength(String html) {
        return html.replace("<b>", "").replace("</b>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").length();
    }

    private void saveGroupMessage(ProgramDay day, SentMessageInfo sent) {
        if (sent.messageId() == null) {
            throw new IllegalStateException("Telegram did not confirm group publication for day " + day.getId());
        }
        ProgramDayMessage message = new ProgramDayMessage();
        message.setProgramDay(day);
        message.setTgChatId(day.getProgram().getChat().getTgChatId());
        message.setMessageId(sent.messageId());
        message.setCreatedAt(LocalDateTime.now());
        groupMessages.save(message);
    }
}
