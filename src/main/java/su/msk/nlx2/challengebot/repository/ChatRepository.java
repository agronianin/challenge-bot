package su.msk.nlx2.challengebot.repository;

import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import su.msk.nlx2.challengebot.model.Chat;

@Mapper
public interface ChatRepository {
    Optional<Chat> findByTgChatId(Long tgChatId);

    default Chat save(Chat chat) {
        upsert(chat);
        return chat;
    }

    void upsert(Chat chat);
}
