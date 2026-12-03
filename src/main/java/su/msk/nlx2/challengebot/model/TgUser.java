package su.msk.nlx2.challengebot.model;

import java.util.Locale;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import su.msk.nlx2.challengebot.model.type.UserRole;

@Getter
@Setter
@NoArgsConstructor
public class TgUser {
    private Integer id;

    private Long tgId;

    private String name;

    private String localeCode;

    private Integer maxPullUps;

    private Integer maxPushUps;

    private UserRole role = UserRole.USER;

    private Locale locale;

    private boolean activeParticipant;

    public boolean hasTrainingMaxima() {
        return maxPullUps != null && maxPushUps != null;
    }

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }
}
