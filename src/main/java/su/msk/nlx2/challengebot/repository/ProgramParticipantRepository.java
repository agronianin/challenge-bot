package su.msk.nlx2.challengebot.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.ProgramParticipant;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.type.ProgramStatus;

@Mapper
public interface ProgramParticipantRepository {
    List<TgUser> findActiveUsers(Integer programId);

    List<ProgramParticipant> findByUser_TgIdAndActiveTrueAndProgram_StatusIn(
            @Param("tgUserId") Long tgUserId,
            @Param("statuses") Collection<ProgramStatus> statuses
    );

    Optional<ProgramParticipant> findByProgram_IdAndUser_Id(@Param("programId") Integer programId, @Param("userId") Integer userId);

    boolean existsByUser_TgIdAndActiveTrueAndProgram_StatusIn(
            @Param("tgUserId") Long tgUserId,
            @Param("statuses") Collection<ProgramStatus> statuses
    );

    void deleteByProgram_Id(Integer programId);

    default ProgramParticipant save(ProgramParticipant programParticipant) {
        if (programParticipant.getId() == null) {
            insert(programParticipant);
        } else {
            update(programParticipant);
        }
        return programParticipant;
    }

    void insert(ProgramParticipant programParticipant);

    void update(ProgramParticipant programParticipant);

    @Transactional
    default List<ProgramParticipant> saveAll(List<ProgramParticipant> programParticipants) {
        programParticipants.forEach(this::save);
        return programParticipants;
    }
}
