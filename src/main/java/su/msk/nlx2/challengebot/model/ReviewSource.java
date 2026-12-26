package su.msk.nlx2.challengebot.model;

// Данные назначения и возможных облегчённых вариантов для сравнения до и после одной правки.
public record ReviewSource(int dayExerciseId, int programDayId, int revision, String content) {
}
