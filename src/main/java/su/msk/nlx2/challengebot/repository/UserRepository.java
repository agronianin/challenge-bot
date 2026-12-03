package su.msk.nlx2.challengebot.repository;

import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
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

    @Update("UPDATE tg_user SET name = #{name} WHERE id = #{id}")
    void updateName(TgUser tgUser);

    @Update("UPDATE tg_user SET locale = #{localeCode} WHERE id = #{id}")
    void updateLocale(TgUser tgUser);

    @Update("UPDATE tg_user SET max_pull_ups = #{maxPullUps} WHERE id = #{id}")
    void updateMaxPullUps(TgUser tgUser);

    @Update("UPDATE tg_user SET max_push_ups = #{maxPushUps} WHERE id = #{id}")
    void updateMaxPushUps(TgUser tgUser);

    @Update("""
            UPDATE tg_user SET role = 'ADMIN'
            WHERE tg_id = #{tgId} AND NOT EXISTS (SELECT 1 FROM tg_user WHERE role = 'ADMIN')
            """)
    int promoteFirstAdmin(@Param("tgId") long tgId);
}
