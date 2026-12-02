package su.msk.nlx2.challengebot.model;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ProgramParticipant {
    private Integer id;

    private Program program;

    private TgUser user;

    private LocalDateTime joinedAt;

    private Boolean active = true;
}
