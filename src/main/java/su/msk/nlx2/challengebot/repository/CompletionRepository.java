package su.msk.nlx2.challengebot.repository;

import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import su.msk.nlx2.challengebot.model.DayCompletion;

@Mapper
public interface CompletionRepository {
    Optional<DayCompletion> status(@Param("dayId") int dayId, @Param("userId") int userId);

    default int markCompleted(Integer dayId, Integer userId) {
        return status(dayId, userId).map(state -> complete(dayId, userId, state.revision())).orElse(0);
    }

    int complete(@Param("dayId") int dayId, @Param("userId") int userId, @Param("revision") int revision);

    int undoCompleted(@Param("dayId") int dayId, @Param("userId") int userId, @Param("revision") int revision);

    boolean existsCompleted(@Param("dayId") Integer dayId, @Param("userId") Integer userId);

    void deleteByProgramDay_Program_Id(Integer programId);
}
