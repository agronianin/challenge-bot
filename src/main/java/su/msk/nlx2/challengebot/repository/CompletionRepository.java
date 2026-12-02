package su.msk.nlx2.challengebot.repository;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CompletionRepository {
    int markCompleted(@Param("dayId") Integer dayId, @Param("userId") Integer userId);

    boolean existsCompleted(@Param("dayId") Integer dayId, @Param("userId") Integer userId);

    void deleteByProgramDay_Program_Id(Integer programId);
}
