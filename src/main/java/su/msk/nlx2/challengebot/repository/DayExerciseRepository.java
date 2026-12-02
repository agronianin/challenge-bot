package su.msk.nlx2.challengebot.repository;

import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.DayExercise;

@Mapper
public interface DayExerciseRepository {
    List<DayExercise> findByProgramDay_IdOrderById(Integer programDayId);

    Set<Integer> previousExerciseIds(@Param("programId") Integer programId, @Param("dayIndex") int dayIndex);

    Set<String> previousDayTypes(@Param("programId") Integer programId, @Param("dayIndex") int dayIndex);

    void deleteByProgramDay_Program_Id(Integer programId);

    default DayExercise save(DayExercise dayExercise) {
        insert(dayExercise);
        return dayExercise;
    }

    void insert(DayExercise dayExercise);

    @Transactional
    default List<DayExercise> saveAll(List<DayExercise> dayExercises) {
        dayExercises.forEach(this::save);
        return dayExercises;
    }
}
