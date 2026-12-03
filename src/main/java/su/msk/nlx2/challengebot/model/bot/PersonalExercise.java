package su.msk.nlx2.challengebot.model.bot;

import su.msk.nlx2.challengebot.model.Exercise;

public record PersonalExercise(Exercise exercise, int reps, boolean replacement) {
}
