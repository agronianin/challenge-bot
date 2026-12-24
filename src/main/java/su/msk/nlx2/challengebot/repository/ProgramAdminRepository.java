package su.msk.nlx2.challengebot.repository;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import su.msk.nlx2.challengebot.model.TgUser;

@Mapper
public interface ProgramAdminRepository {
    boolean hasAdministrators(@Param("programId") int programId);

    boolean isAdministrator(@Param("programId") int programId, @Param("userId") int userId);

    boolean isOwner(@Param("programId") int programId, @Param("userId") int userId);

    int add(@Param("programId") int programId, @Param("userId") int userId, @Param("owner") boolean owner);

    List<TgUser> findAdministrators(@Param("programId") int programId);
}
