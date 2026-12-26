package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ProgramDay;
import su.msk.nlx2.challengebot.model.ProgramDayMessage;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.WorkoutReview;
import su.msk.nlx2.challengebot.model.bot.AlbumVideo;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;
import su.msk.nlx2.challengebot.model.bot.PersonalWorkout;
import su.msk.nlx2.challengebot.model.bot.SentAlbumVideo;
import su.msk.nlx2.challengebot.model.bot.SentMessageInfo;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ProgramDayMessageRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.DaySayingService;
import su.msk.nlx2.challengebot.service.ExerciseFeedbackService;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeKeyboardFactory;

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
    private final PersonalDayCards cards;
    private final ExerciseRepository catalog;
    private final ProgramDayMessageRepository groupMessages;

    public void sendGroupDay(ProgramDay day, List<DayExercise> assignments) {
        Locale locale = messages.defaultLocale();
        long chatId = day.getProgram().getChat().getTgChatId();
        List<String> sections = new ArrayList<>();
        sections.add(sayings.publishedText(day.getId(), locale) + messages.text(locale, "challenge.daily.group.header", day.getDayIndex()));
        if (day.isRestDay()) {
            sections.add(messages.text(locale, "challenge.daily.group.rest_day"));
        } else {
            List<AlbumVideo> videos = new ArrayList<>();
            for (DayExercise entry : assignments) {
                Exercise exercise = entry.getExercise();
                videos.add(new AlbumVideo(exercise, videoTitle(exercise)));
                sections.add("<b>" + BotMessages.escapeHtml(exercise.getName()) + "</b>");
            }
            sendVideos(chatId, videos, video -> saveGroupMessage(day, video.message()));
            sections.add(messages.text(locale, "challenge.daily.group.join_hint"));
        }
        InlineKeyboardMarkup join = keyboards.joinChallengeKeyboard(locale, day.getProgram().getId());
        List<String> parts = splitSummary(sections);
        for (String part : parts.subList(0, parts.size() - 1)) {
            saveGroupMessage(day, sender.sendTextWithResult(chatId, part));
        }
        saveGroupMessage(day, sender.sendTextWithResult(chatId, parts.getLast(), join));
    }

    public void sendPersonalDay(ProgramDay day, List<DayExercise> assignments, TgUser user, Locale locale) {
        long chatId = user.getTgId();
        Map<Integer, PersonalExercise> issued = new HashMap<>();
        if (!day.isRestDay()) {
            for (DayExercise assignment : assignments) {
                issued.put(assignment.getId(), feedback.issue(assignment, user));
            }
        }
        PersonalWorkout workout = renderWorkout(day, assignments, issued, locale, sayings.publishedText(day.getId(), locale));
        try {
            sendVideos(chatId, workout.videos(), null);
        } catch (RuntimeException e) {
            // Участник всё равно получит полное текстовое задание и сможет оценить упражнения.
            log.warn("Personal album delivery failed for day {}", day.getId());
        }
        List<String> parts = workout.messages();
        for (String part : parts.subList(0, parts.size() - 1)) {
            sender.sendText(chatId, part);
        }
        if (day.isRestDay()) {
            sender.sendText(chatId, parts.getLast());
        } else {
            cards.send(day, user, locale, parts.getLast());
        }
    }

    PersonalWorkout preview(WorkoutReview review, Map<Integer, PersonalExercise> previews, Locale locale) {
        return renderWorkout(review.day(), review.assignments(), previews, locale, sayings.text(review.saying(), locale));
    }

    private PersonalWorkout renderWorkout(
            ProgramDay day,
            List<DayExercise> assignments,
            Map<Integer, PersonalExercise> exercises,
            Locale locale,
            String saying
    ) {
        List<AlbumVideo> videos = new ArrayList<>();
        List<String> sections = new ArrayList<>();
        sections.add(saying + messages.text(locale, "challenge.daily.private.header", day.getDayIndex()));
        if (day.isRestDay()) {
            sections.add(messages.text(locale, "challenge.daily.private.rest_day"));
            return new PersonalWorkout(List.of(), splitSummary(sections));
        }
        for (DayExercise assignment : assignments) {
            PersonalExercise movement = exercises.get(assignment.getId());
            if (movement == null) {
                sections.add(personal.skippedText(assignment.getExercise(), locale));
                continue;
            }
            String caption = personal.caption(movement, locale);
            sections.add(caption);
            videos.add(new AlbumVideo(movement.exercise(), visibleLength(caption) <= CAPTION_LIMIT ? caption : videoTitle(movement.exercise())));
        }
        return new PersonalWorkout(videos, splitSummary(sections));
    }

    List<SentAlbumVideo> sendPreviewVideos(long chatId, List<AlbumVideo> videos) {
        List<SentAlbumVideo> sent = new ArrayList<>();
        try {
            sendVideos(chatId, videos, sent::add);
            return sent;
        } catch (RuntimeException failure) {
            // При повторной попытке администратор должен получить один полный комплект альбомов.
            for (SentAlbumVideo video : sent) {
                try {
                    if (!sender.deleteMessage(chatId, video.message().messageId())) {
                        log.warn("Could not remove a partial preview album item");
                    }
                } catch (RuntimeException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    private String videoTitle(Exercise exercise) {
        String name = exercise.getName();
        if (name.length() > CAPTION_LIMIT) {
            name = name.substring(0, safeEnd(name, CAPTION_LIMIT - 1)) + "…";
        }
        return "<b>" + BotMessages.escapeHtml(name) + "</b>";
    }

    private void sendVideos(long chatId, List<AlbumVideo> videos, Consumer<SentAlbumVideo> onDelivery) {
        for (int start = 0; start < videos.size(); start += ALBUM_SIZE) {
            List<SentAlbumVideo> album = sender.sendAlbum(chatId, videos.subList(start, Math.min(start + ALBUM_SIZE, videos.size())));
            if (onDelivery != null) {
                album.forEach(onDelivery);
            }
            album.forEach(video -> catalog.cacheVideoFileId(video.exercise(), video.message().fileId()));
        }
    }

    private List<String> splitSummary(List<String> sections) {
        // При длинных описаниях переносим целые упражнения, чтобы не разрывать разметку и HTML-сущности.
        List<String> parts = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int length = 0;
        for (String section : sections) {
            int sectionLength = visibleLength(section);
            if (!text.isEmpty() && length + 2 + sectionLength > TEXT_LIMIT) {
                parts.add(text.toString());
                text.setLength(0);
                length = 0;
            }
            if (sectionLength > TEXT_LIMIT) {
                // В старом CSV одно описание может быть длиннее сообщения. Экранируем уже разделённый текст.
                String plain = visibleText(section);
                int start = 0;
                while (start < plain.length()) {
                    int end = safeEnd(plain, Math.min(start + TEXT_LIMIT, plain.length()));
                    parts.add(BotMessages.escapeHtml(plain.substring(start, end)));
                    start = end;
                }
                continue;
            }
            if (!text.isEmpty()) {
                text.append("\n\n");
                length += 2;
            }
            text.append(section);
            length += sectionLength;
        }
        if (!text.isEmpty()) {
            parts.add(text.toString());
        }
        return parts;
    }

    private int safeEnd(String text, int end) {
        return end < text.length() && Character.isHighSurrogate(text.charAt(end - 1)) ? end - 1 : end;
    }

    static int visibleLength(String html) {
        return visibleText(html).length();
    }

    private static String visibleText(String html) {
        return html.replace("<b>", "").replace("</b>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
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
