package su.msk.nlx2.challengebot.model;

import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ProgramDay {
    private Integer id;

    private Program program;

    private Integer dayIndex;

    private LocalDate date;

    private String status = "planned";

    public boolean isRestDay() {
        return program.trainingDayIndex(dayIndex) == program.trainingDayIndex(dayIndex - 1);
    }
}
