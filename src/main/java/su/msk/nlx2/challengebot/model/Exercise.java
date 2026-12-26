package su.msk.nlx2.challengebot.model;

import java.util.HashSet;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import su.msk.nlx2.challengebot.model.type.RepsUnit;

@Getter
@Setter
@NoArgsConstructor
public class Exercise {
    public static final String PULL_UPS_GROUP = "1";
    public static final String PUSH_UPS_GROUP = "2";
    public static final String PULL_UPS_ALTERNATIVE_GROUP = "feedback_pull_up";
    public static final String PUSH_UPS_ALTERNATIVE_GROUP = "feedback_push_up";

    private Integer id;

    private String name;

    private Set<ExerciseType> types = new HashSet<>();

    private int difficulty = 3;

    private Integer baseReps;

    private int variantRepsPercent = 100;

    private Boolean staticReps = false;

    private Integer staticRepsValue = 0;

    private RepsUnit repsUnit = RepsUnit.REPS;

    private Boolean enabled = true;

    private String selectionGroup;

    private Integer alternativeExerciseId;

    private String comment;

    private String videoPath;

    private String fileId;

    public int getDynamicBaseReps() {
        return (int) Math.min(Integer.MAX_VALUE, (long) baseReps + staticRepsValue);
    }

    public String normalizedSelectionGroup() {
        return selectionGroup == null || selectionGroup.isBlank() ? null : selectionGroup.trim();
    }

    public boolean isMainExercise() {
        String group = normalizedSelectionGroup();
        return PULL_UPS_GROUP.equals(group) || PUSH_UPS_GROUP.equals(group);
    }

    public static boolean isBuiltInAlternativeGroup(String group) {
        return PULL_UPS_ALTERNATIVE_GROUP.equals(group) || PUSH_UPS_ALTERNATIVE_GROUP.equals(group);
    }
}
