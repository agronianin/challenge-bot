package su.msk.nlx2.challengebot.model;

import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;

@Getter
@Setter
@NoArgsConstructor
public class Program {
    public static final int DEFAULT_EXERCISES_PER_DAY = 3;

    private Integer id;

    private Chat chat;

    private Integer daysTotal;

    private LocalDate startDate;

    private String postTime;

    private String timezone;

    private ProgramStatus status = ProgramStatus.ACTIVE;

    private Integer exercisesPerDay = DEFAULT_EXERCISES_PER_DAY;

    private Integer difficulty = 3;

    private Integer typesPerDay = 2;

    private Integer restDayFrequency = 0;

    public int trainingDayIndex(int dayIndex) {
        return restDayFrequency == null || restDayFrequency <= 0 ? dayIndex : dayIndex - (int) (dayIndex / (restDayFrequency + 1L));
    }
}
