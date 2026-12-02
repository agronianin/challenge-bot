package su.msk.nlx2.challengebot.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class Chat {
    private Long tgChatId;

    private String title;
}
