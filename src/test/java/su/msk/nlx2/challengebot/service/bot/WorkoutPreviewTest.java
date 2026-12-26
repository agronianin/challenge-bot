package su.msk.nlx2.challengebot.service.bot;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import su.msk.nlx2.challengebot.config.LocalizationConfig;
import su.msk.nlx2.challengebot.config.LocalizationProperties;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.DaySaying;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.ProgramDay;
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
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseFeedbackKeyboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Проверяет пределы сообщений Telegram и удаление неполного комплекта видео предпросмотра.
class WorkoutPreviewTest {
    private final MessageSender sender = mock(MessageSender.class);
    private final DaySayingService sayings = mock(DaySayingService.class);
    private final ExerciseFeedbackService feedback = mock(ExerciseFeedbackService.class);
    private final PersonalDayCards cards = mock(PersonalDayCards.class);
    private final BotMessages messages = new BotMessages(new LocalizationConfig().messageSource(), new LocalizationProperties());
    private final DailyAssignmentSender daily = new DailyAssignmentSender(
            sayings,
            feedback,
            new PersonalExerciseSender(messages, sender, feedback, new ExerciseFeedbackKeyboard(messages)),
            messages,
            sender,
            new ChallengeKeyboardFactory(messages),
            cards,
            mock(ExerciseRepository.class),
            mock(ProgramDayMessageRepository.class)
    );

    // У старого упражнения из CSV описание само длиннее сообщения. Под видео остаётся название,
    // а в сводке сохраняются все символы, включая эмодзи на границе частей и экранированный HTML.
    @Test
    void splitsAnOversizedDescriptionWithoutSplittingUnicodeOrHtmlEntities() {
        Locale locale = Locale.forLanguageTag("ru");
        ProgramDay day = new ProgramDay();
        day.setProgram(new Program());
        day.setDayIndex(1);
        DaySaying saying = new DaySaying(1, 0, false, "Начинаем!", "Start!");
        when(sayings.text(saying, locale)).thenReturn("Начинаем!\n\n");
        Exercise exercise = new Exercise();
        exercise.setName("Турник & кольца");
        String firstLine = exercise.getName() + "\n12 раз\n";
        // Первая половина суррогатной пары приходится на последний допустимый символ Telegram.
        String filler = "Я".repeat(4095 - firstLine.length());
        exercise.setComment("# раз\n" + filler + "💪 < 20 & 30");
        DayExercise assignment = new DayExercise();
        assignment.setId(17);
        assignment.setExercise(exercise);
        WorkoutReview review = new WorkoutReview(day, List.of(assignment), saying);
        PersonalWorkout workout = daily.preview(review, Map.of(17, new PersonalExercise(exercise, 12, false)), locale);

        assertThat(workout.videos()).containsExactly(new AlbumVideo(exercise, "<b>Турник &amp; кольца</b>"));
        assertThat(workout.messages()).hasSize(3);
        assertThat(workout.messages().getFirst()).startsWith("Начинаем!\n\nДень 1");
        assertThat(workout.messages().get(1)).isEqualTo(BotMessages.escapeHtml(firstLine + filler));
        assertThat(workout.messages().getLast()).isEqualTo("💪 &lt; 20 &amp; 30");
        verify(feedback, never()).issue(any(), any());
        verifyNoInteractions(sender, cards);
    }

    // Telegram отказал при отправке второго альбома. Бот пытается убрать все сообщения первого,
    // даже если одно из удалений завершилось ошибкой, и сообщает о первоначальном сбое.
    @Test
    void removesPreviouslySentVideosWhenTheSecondBatchFails() {
        List<AlbumVideo> videos = IntStream.range(0, 12).mapToObj(index -> new AlbumVideo(new Exercise(), "Движение " + index)).toList();
        List<SentAlbumVideo> first = IntStream.range(0, 10)
                .mapToObj(index -> new SentAlbumVideo(videos.get(index).exercise(), new SentMessageInfo(100 + index, "file-" + index)))
                .toList();
        IllegalStateException rejected = new IllegalStateException("Album rejected");
        IllegalStateException failedCleanup = new IllegalStateException("Delete failed");
        when(sender.sendAlbum(42L, videos.subList(0, 10))).thenReturn(first);
        when(sender.sendAlbum(42L, videos.subList(10, 12))).thenThrow(rejected);
        when(sender.deleteMessage(eq(42L), anyInt())).thenReturn(true);
        when(sender.deleteMessage(42L, 101)).thenThrow(failedCleanup);

        assertThatThrownBy(() -> daily.sendPreviewVideos(42L, videos)).isSameAs(rejected);
        assertThat(rejected.getSuppressed()).containsExactly(failedCleanup);
        for (SentAlbumVideo video : first) {
            verify(sender).deleteMessage(42L, video.message().messageId());
        }
    }
}
