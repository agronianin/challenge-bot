package su.msk.nlx2.challengebot.repository;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import su.msk.nlx2.challengebot.model.ExerciseRating;
import su.msk.nlx2.challengebot.model.PersonalDayCard;

@Mapper
public interface PersonalDayCardRepository {
    Optional<PersonalDayCard> find(@Param("dayId") int dayId, @Param("userId") int userId);

    void save(@Param("dayId") int dayId, @Param("userId") int userId, @Param("card") PersonalDayCard card);

    List<ExerciseRating> ratings(@Param("dayId") int dayId, @Param("userId") int userId);

    void recordRating(
            @Param("assignmentId") int assignmentId,
            @Param("exerciseId") int exerciseId,
            @Param("userId") int userId,
            @Param("choice") String choice
    );

    void recordReplacement(
            @Param("assignmentId") int assignmentId,
            @Param("exerciseId") int exerciseId,
            @Param("userId") int userId,
            @Param("messageId") int messageId
    );

    Optional<Integer> replacementMessage(@Param("assignmentId") int assignmentId, @Param("exerciseId") int exerciseId, @Param("userId") int userId);
}
