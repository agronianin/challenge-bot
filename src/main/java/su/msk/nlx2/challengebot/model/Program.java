package su.msk.nlx2.challengebot.model;

import java.math.BigDecimal;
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
    public static final BigDecimal DEFAULT_DAILY_GROWTH_PERCENT = BigDecimal.valueOf(5);
    public static final BigDecimal DEFAULT_REST_ROLLBACK_PERCENT = BigDecimal.valueOf(50);

    private static final BigDecimal MAX_PERCENT = BigDecimal.valueOf(100);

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

    private BigDecimal dailyGrowthPercent = DEFAULT_DAILY_GROWTH_PERCENT;

    private BigDecimal restRollbackPercent = DEFAULT_REST_ROLLBACK_PERCENT;

    public void setDailyGrowthPercent(BigDecimal dailyGrowthPercent) {
        this.dailyGrowthPercent = requirePercent(dailyGrowthPercent);
    }

    public void setRestRollbackPercent(BigDecimal restRollbackPercent) {
        this.restRollbackPercent = requirePercent(restRollbackPercent);
    }

    public int trainingDayIndex(int dayIndex) {
        return restDayFrequency == null || restDayFrequency <= 0 ? dayIndex : dayIndex - (int) (dayIndex / (restDayFrequency + 1L));
    }

    private static BigDecimal requirePercent(BigDecimal percent) {
        if (percent == null || percent.signum() < 0 || percent.compareTo(MAX_PERCENT) > 0) {
            throw new IllegalArgumentException("Процент должен быть от 0 до 100.");
        }
        return percent;
    }
}
