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
    private Integer id;

    private String name;

    private Set<ExerciseType> types = new HashSet<>();

    private Integer baseReps;

    private Boolean staticReps = false;

    private Integer staticRepsValue = 0;

    private RepsUnit repsUnit = RepsUnit.REPS;

    private Boolean enabled = true;

    private String selectionGroup;

    private String comment;

    private String videoPath;

    private String fileId;
}
