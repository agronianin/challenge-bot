package su.msk.nlx2.challengebot.model.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import su.msk.nlx2.challengebot.model.Exercise;

@Getter
@RequiredArgsConstructor
public enum ExerciseGroupOption {
    PULL_UPS(Exercise.PULL_UPS_GROUP),
    PUSH_UPS(Exercise.PUSH_UPS_GROUP),
    UNGROUPED(null),
    PULL_UPS_ALTERNATIVE(Exercise.PULL_UPS_ALTERNATIVE_GROUP),
    PUSH_UPS_ALTERNATIVE(Exercise.PUSH_UPS_ALTERNATIVE_GROUP);

    private final String value;

    public String key() {
        return value == null ? "none" : value;
    }

    public boolean canAssignTo(Exercise exercise) {
        return !Exercise.isBuiltInAlternativeGroup(value) && !Exercise.isBuiltInAlternativeGroup(exercise.normalizedSelectionGroup());
    }
}
