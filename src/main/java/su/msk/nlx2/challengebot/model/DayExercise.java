package su.msk.nlx2.challengebot.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class DayExercise {
    private Integer id;

    private ProgramDay programDay;

    private Exercise exercise;

    private boolean firstOfDay;

    private int reviewRevision;

    private boolean reviewApproved;
}
