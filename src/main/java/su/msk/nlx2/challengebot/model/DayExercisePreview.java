package su.msk.nlx2.challengebot.model;

public record DayExercisePreview(int dayExerciseId, int messageId, int revision, boolean approved, boolean video) {
    public boolean matches(DayExercise assignment) {
        return revision == assignment.getReviewRevision() && approved == assignment.isReviewApproved();
    }
}
