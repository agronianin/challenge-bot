package su.msk.nlx2.challengebot.model;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ProgramDayMessage {
    private Integer id;

    private ProgramDay programDay;

    private Long tgChatId;

    private Integer messageId;

    private LocalDateTime createdAt;
}
