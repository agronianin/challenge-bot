package su.msk.nlx2.challengebot.repository;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import su.msk.nlx2.challengebot.model.ProgramDayMessage;

@Mapper
public interface ProgramDayMessageRepository {
    List<ProgramDayMessage> findByProgramDay_IdOrderById(Integer programDayId);

    void deleteByProgramDay_Id(Integer programDayId);

    void deleteByProgramDay_Program_Id(Integer programId);

    default ProgramDayMessage save(ProgramDayMessage programDayMessage) {
        insert(programDayMessage);
        return programDayMessage;
    }

    void insert(ProgramDayMessage programDayMessage);
}
