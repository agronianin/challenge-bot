package su.msk.nlx2.challengebot.model.type;

import java.util.Locale;
import java.util.function.Function;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import su.msk.nlx2.challengebot.model.Exercise;

@Getter
@RequiredArgsConstructor
public enum ExerciseEditField {
    NAME("name", Exercise::getName),
    COMMENT("comment", Exercise::getComment),
    DIFFICULTY("difficulty", Exercise::getDifficulty),
    BASE(null, Exercise::getDynamicBaseReps),
    VARIANT_REPS_PERCENT("variant_reps_percent", Exercise::getVariantRepsPercent),
    FIXED(null, Exercise::getStaticRepsValue),
    MODE(null, null),
    UNIT("reps_unit", Exercise::getRepsUnit),
    ENABLED("enabled", Exercise::getEnabled),
    GROUP("selection_group", Exercise::getSelectionGroup),
    ALTERNATIVE("alternative_exercise_id", Exercise::getAlternativeExerciseId),
    TYPES(null, null),
    VIDEO(null, null),
    DELETE(null, null),
    NEW_TYPE(null, null);

    private final String column;
    private final Function<Exercise, Object> read;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Object readFrom(Exercise exercise) {
        return read.apply(exercise);
    }

    public boolean isAvailable(Exercise exercise) {
        return switch (this) {
            case BASE -> !Boolean.TRUE.equals(exercise.getStaticReps());
            case VARIANT_REPS_PERCENT -> exercise.isMainExercise();
            case FIXED -> Boolean.TRUE.equals(exercise.getStaticReps());
            case NEW_TYPE, DELETE -> false;
            default -> true;
        };
    }

    public boolean canClear() {
        return this == COMMENT || this == VIDEO || this == ALTERNATIVE;
    }
}
