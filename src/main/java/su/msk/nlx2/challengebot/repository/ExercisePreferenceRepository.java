package su.msk.nlx2.challengebot.repository;

import java.math.BigDecimal;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import su.msk.nlx2.challengebot.model.ExercisePreference;

@Mapper
public interface ExercisePreferenceRepository {
    Optional<ExercisePreference> find(@Param("userId") int userId, @Param("exerciseId") int exerciseId);

    Optional<Integer> activeDay(@Param("userId") int userId, @Param("assignmentId") int assignmentId);

    boolean canIssue(@Param("userId") int userId, @Param("exerciseId") int exerciseId, @Param("assignmentId") int assignmentId);

    int issue(@Param("userId") int userId, @Param("exerciseId") int exerciseId, @Param("assignmentId") int assignmentId);

    void retirePreviousAssignment(
            @Param("userId") int userId,
            @Param("exerciseId") int exerciseId,
            @Param("currentAssignmentId") int currentAssignmentId
    );

    int rate(
            @Param("userId") int userId,
            @Param("exerciseId") int exerciseId,
            @Param("assignmentId") int assignmentId,
            @Param("factor") BigDecimal factor
    );

    int markUnavailable(@Param("userId") int userId, @Param("exerciseId") int exerciseId, @Param("assignmentId") int assignmentId);

    int chooseReplacement(
            @Param("userId") int userId,
            @Param("exerciseId") int exerciseId,
            @Param("assignmentId") int assignmentId,
            @Param("replacementId") Integer replacementId
    );
}
