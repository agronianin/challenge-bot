package su.msk.nlx2.challengebot.repository;

import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import su.msk.nlx2.challengebot.model.DaySaying;
import su.msk.nlx2.challengebot.model.DaySayingPreview;
import su.msk.nlx2.challengebot.model.ProgramDay;

@Mapper
public interface DaySayingRepository {
    Optional<DaySaying> find(int dayId);

    int choose(@Param("day") ProgramDay day);

    int replace(@Param("day") ProgramDay day, @Param("revision") int revision);

    int approve(@Param("dayId") int dayId, @Param("revision") int revision);

    Optional<DaySayingPreview> findPreview(@Param("dayId") int dayId, @Param("userId") int userId);

    void recordPreview(@Param("dayId") int dayId, @Param("userId") int userId, @Param("preview") DaySayingPreview preview);
}
