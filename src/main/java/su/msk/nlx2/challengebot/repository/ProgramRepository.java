package su.msk.nlx2.challengebot.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import su.msk.nlx2.challengebot.model.Program;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;

@Mapper
public interface ProgramRepository {
    Optional<Program> findById(Integer id);

    boolean existsById(Integer id);

    List<Program> findByStatusIn(@Param("statuses") Collection<ProgramStatus> statuses);

    List<Program> findByStatusInOrderByStartDateDescIdDesc(@Param("statuses") Collection<ProgramStatus> statuses);

    boolean existsByChat_TgChatIdAndStatusIn(@Param("tgChatId") Long tgChatId, @Param("statuses") Collection<ProgramStatus> statuses);

    int activateIfScheduled(Integer programId);

    void delete(Program program);

    default Program save(Program program) {
        if (program.getId() == null) {
            insert(program);
        } else {
            update(program);
        }
        return program;
    }

    void insert(Program program);

    void update(Program program);
}
