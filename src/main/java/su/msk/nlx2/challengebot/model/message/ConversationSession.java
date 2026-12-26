package su.msk.nlx2.challengebot.model.message;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.type.ConversationStep;

@Getter
@Setter
public class ConversationSession {
    private ConversationStep step;
    private boolean trainingOnboarding;
    private ExerciseEditState exerciseEdit;
    private ReviewEdit reviewEdit;
    private CatalogPosition catalogSearchPosition;
    private Long chatTgId;
    private String chatTitle;
    private LocalDate startDate;
    private Integer daysTotal;
    private Integer challengeAdminProgramId;
    private String postTime;
    private String timezone;
    private Integer difficulty = 3;
    private Integer typesPerDay;
    private Integer restDayFrequency;
    private BigDecimal dailyGrowthPercent = Program.DEFAULT_DAILY_GROWTH_PERCENT;
    private BigDecimal restRollbackPercent = Program.DEFAULT_REST_ROLLBACK_PERCENT;
}
