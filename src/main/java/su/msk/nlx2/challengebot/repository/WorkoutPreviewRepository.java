package su.msk.nlx2.challengebot.repository;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.WorkoutPreview;
import su.msk.nlx2.challengebot.model.WorkoutPreviewPart;

@Mapper
public interface WorkoutPreviewRepository {
    Optional<WorkoutPreview> find(@Param("dayId") int dayId, @Param("userId") int userId);

    List<WorkoutPreviewPart> parts(@Param("dayId") int dayId, @Param("userId") int userId);

    List<Integer> legacyMessages(@Param("dayId") int dayId, @Param("userId") int userId);

    @Transactional
    default void save(int dayId, int userId, WorkoutPreview preview, List<WorkoutPreviewPart> parts, List<Integer> obsolete) {
        savePreview(dayId, userId, preview);
        deleteParts(dayId, userId);
        if (!parts.isEmpty()) {
            insertParts(dayId, userId, parts);
        }
        if (!obsolete.isEmpty()) {
            queueCleanup(dayId, userId, obsolete);
        }
    }

    void savePreview(@Param("dayId") int dayId, @Param("userId") int userId, @Param("preview") WorkoutPreview preview);

    void deleteParts(@Param("dayId") int dayId, @Param("userId") int userId);

    void insertParts(@Param("dayId") int dayId, @Param("userId") int userId, @Param("parts") List<WorkoutPreviewPart> parts);

    void queueCleanup(@Param("dayId") int dayId, @Param("userId") int userId, @Param("ids") List<Integer> ids);

    List<Integer> pendingCleanup(@Param("dayId") int dayId, @Param("userId") int userId);

    void cleaned(@Param("dayId") int dayId, @Param("userId") int userId, @Param("messageId") int messageId);
}
