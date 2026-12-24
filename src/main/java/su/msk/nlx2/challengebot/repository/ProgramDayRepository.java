package su.msk.nlx2.challengebot.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.ProgramDay;

@Mapper
public interface ProgramDayRepository {
    Optional<ProgramDay> findById(Integer id);

    Optional<ProgramDay> findByProgram_IdAndDate(@Param("programId") Integer programId, @Param("date") LocalDate date);

    Optional<ProgramDay> findByProgram_IdAndDateAndStatus(
            @Param("programId") Integer programId,
            @Param("date") LocalDate date,
            @Param("status") String status
    );

    Optional<ProgramDay> findFirstByProgram_IdAndStatusOrderByDayIndexDesc(@Param("programId") Integer programId, @Param("status") String status);

    void requireReviewFrom(@Param("programId") int programId, @Param("fromDate") LocalDate fromDate);

    List<ProgramDay> findPlannedReviewsThrough(@Param("programId") int programId, @Param("throughDate") LocalDate throughDate);

    void deleteByProgram_Id(Integer programId);

    default ProgramDay save(ProgramDay programDay) {
        if (programDay.getId() == null) {
            insert(programDay);
        } else {
            update(programDay);
        }
        return programDay;
    }

    void insert(ProgramDay programDay);

    void update(ProgramDay programDay);

    @Transactional
    default List<ProgramDay> saveAll(List<ProgramDay> programDays) {
        programDays.forEach(this::save);
        return programDays;
    }
}
