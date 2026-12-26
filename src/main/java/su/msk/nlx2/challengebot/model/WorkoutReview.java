package su.msk.nlx2.challengebot.model;

import java.util.List;
import java.util.Map;
import su.msk.nlx2.challengebot.model.bot.PersonalExercise;

public record WorkoutReview(ProgramDay day, List<DayExercise> assignments, DaySaying saying) {
    public boolean approved() {
        return saying.approved() && assignments.stream().allMatch(DayExercise::isReviewApproved);
    }

    public boolean canApprove() {
        return !assignments.isEmpty() && assignments.stream().allMatch(entry -> {
            Exercise exercise = entry.getExercise();
            return Boolean.TRUE.equals(exercise.getEnabled()) && !Exercise.isBuiltInAlternativeGroup(exercise.normalizedSelectionGroup());
        });
    }

    // Проверяем всю показанную версию, включая фразу. У разных администраторов разный текст и общие решения.
    public String sourceVersion(TgUser admin, Map<Integer, PersonalExercise> personal) {
        StringBuilder version = new StringBuilder();
        version.append(admin.getLocaleCode()).append('|');
        version.append(saying.sayingId()).append(':').append(saying.revision()).append(':').append(saying.approved());
        for (DayExercise entry : assignments) {
            version.append('|').append(entry.getId()).append(':').append(entry.getExercise().getId())
                    .append(':').append(entry.getReviewRevision()).append(':').append(entry.isReviewApproved());
            PersonalExercise shown = personal.get(entry.getId());
            if (shown != null) {
                version.append(':').append(shown.exercise().getId()).append(':').append(shown.reps());
            }
        }
        return version.toString();
    }
}
