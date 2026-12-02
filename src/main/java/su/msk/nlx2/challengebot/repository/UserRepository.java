package su.msk.nlx2.challengebot.repository;

import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import su.msk.nlx2.challengebot.model.TgUser;

@Mapper
public interface UserRepository {
    Optional<TgUser> findById(Integer id);

    Optional<TgUser> findByTgId(Long tgId);

    default TgUser save(TgUser tgUser) {
        if (tgUser.getId() == null) {
            insert(tgUser);
        } else {
            update(tgUser);
        }
        return tgUser;
    }

    void insert(TgUser tgUser);

    void update(TgUser tgUser);
}
