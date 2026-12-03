package su.msk.nlx2.challengebot.model.message;

import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import su.msk.nlx2.challengebot.model.type.ConversationStep;

@Getter
@Setter
public class ConversationSession {
    private ConversationStep step;
    private boolean trainingOnboarding;
    private ExerciseEditState exerciseEdit;
    private Long chatTgId;
    private String chatTitle;
    private LocalDate startDate;
    private Integer daysTotal;
    private String postTime;
    private String timezone;
    private Integer difficulty = 3;
    private Integer typesPerDay;
    private Integer restDayFrequency;
}
