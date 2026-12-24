package su.msk.nlx2.challengebot.repository;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.PastExercise;

@Mapper
public interface DayExerciseRepository {
    Optional<DayExercise> findById(int id);

    List<DayExercise> findByProgramDay_IdOrderById(Integer programDayId);

    int firstAssignmentId(int programDayId);

    List<PastExercise> findPriorExercises(@Param("programId") Integer programId, @Param("dayIndex") int dayIndex);

    int replaceForReview(@Param("id") int id, @Param("revision") int revision, @Param("exerciseId") int exerciseId);

    int approveForReview(@Param("id") int id, @Param("revision") int revision);

    boolean previewDelivered(@Param("dayExerciseId") int dayExerciseId, @Param("userId") int userId, @Param("revision") int revision);

    void recordPreviewDelivery(@Param("dayExerciseId") int dayExerciseId, @Param("userId") int userId, @Param("revision") int revision);

    void deleteByProgramDay_Program_Id(Integer programId);

    default DayExercise save(DayExercise dayExercise) {
        insert(dayExercise);
        dayExercise.setFirstOfDay(firstAssignmentId(dayExercise.getProgramDay().getId()) == dayExercise.getId());
        return dayExercise;
    }

    void insert(DayExercise dayExercise);

    @Transactional
    default List<DayExercise> saveAll(List<DayExercise> dayExercises) {
        dayExercises.forEach(this::save);
        return dayExercises;
    }
}
