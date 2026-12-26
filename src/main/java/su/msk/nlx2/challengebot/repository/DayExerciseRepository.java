package su.msk.nlx2.challengebot.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.DayExercisePreview;
import su.msk.nlx2.challengebot.model.PastExercise;
import su.msk.nlx2.challengebot.model.ReviewSource;
import su.msk.nlx2.challengebot.model.bot.ReviewMessage;

@Mapper
public interface DayExerciseRepository {
    Optional<DayExercise> findById(int id);

    List<DayExercise> findByProgramDay_IdOrderById(Integer programDayId);

    int firstAssignmentId(int programDayId);

    List<PastExercise> findPriorExercises(@Param("programId") Integer programId, @Param("dayIndex") int dayIndex);

    int replaceForReview(@Param("id") int id, @Param("revision") int revision, @Param("exerciseId") int exerciseId);

    int approveForReview(@Param("id") int id, @Param("revision") int revision);

    @MapKey("dayExerciseId")
    Map<Integer, ReviewSource> findReviewSources();

    int renewReview(@Param("id") int id, @Param("revision") int revision);

    @MapKey("dayExerciseId")
    Map<Integer, DayExercisePreview> findPreviews(@Param("dayId") int dayId, @Param("userId") int userId);

    int recordPreviewDelivery(@Param("userId") int userId, @Param("preview") DayExercisePreview preview);

    List<ReviewMessage> findReviewMessages(@Param("programId") int programId, @Param("dayId") Integer dayId);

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
