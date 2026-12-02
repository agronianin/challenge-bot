package su.msk.nlx2.challengebot.model.message;

import java.util.List;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.type.ExerciseEditField;

public record ExerciseEditState(
        String token,
        Exercise exercise,
        CatalogPosition catalogPosition,
        ExerciseEditField field,
        List<String> typeNames,
        int typePage,
        Integer promptMessageId
) {
    public record CatalogPosition(String type, int page) {
    }
}
