package su.msk.nlx2.challengebot.model.bot;

import java.util.List;

public record PersonalWorkout(List<AlbumVideo> videos, List<String> messages) {
    public PersonalWorkout {
        videos = List.copyOf(videos);
        messages = List.copyOf(messages);
    }
}
