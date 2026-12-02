package su.msk.nlx2.challengebot.repository;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import su.msk.nlx2.challengebot.model.UserReminder;

@Mapper
public interface UserReminderRepository {
    Optional<UserReminder> findById(Integer id);

    List<UserReminder> findByUser_IdOrderByRemindTimeAsc(Integer userId);

    boolean existsByUser_IdAndRemindTime(@Param("userId") Integer userId, @Param("remindTime") LocalTime remindTime);

    void delete(UserReminder userReminder);

    default UserReminder save(UserReminder userReminder) {
        insert(userReminder);
        return userReminder;
    }

    void insert(UserReminder userReminder);
}
