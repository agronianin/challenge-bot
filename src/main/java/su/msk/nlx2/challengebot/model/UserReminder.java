package su.msk.nlx2.challengebot.model;

import java.time.LocalTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class UserReminder {
    private Integer id;

    private TgUser user;

    private Boolean enabled = true;

    private LocalTime remindTime;
}
