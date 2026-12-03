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

    private Integer id;

    private String name;

    private Set<ExerciseType> types = new HashSet<>();

    private int difficulty = 3;

    private Integer baseReps;

    private Boolean staticReps = false;

    private Integer staticRepsValue = 0;

    private RepsUnit repsUnit = RepsUnit.REPS;

    private Boolean enabled = true;

    private String selectionGroup;

    private String comment;

    private String videoPath;

    private String fileId;

    public String normalizedSelectionGroup() {
        return selectionGroup == null || selectionGroup.isBlank() ? null : selectionGroup.trim();
    }
}
