package su.msk.nlx2.challengebot.repository;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.type.ExerciseEditField;

@Mapper
public interface ExerciseRepository {
    List<Exercise> findAll();

    Optional<Exercise> findById(Integer id);

    Optional<Exercise> findByName(String name);

    Optional<Exercise> findBySelectionGroup(String group);

    @Transactional
    default Exercise save(Exercise exercise) {
        if (exercise.getId() == null) {
            insert(exercise);
        } else {
            update(exercise);
            deleteTypeLinks(exercise.getId());
        }
        if (!exercise.getTypes().isEmpty()) {
            insertTypeLinks(exercise);
        }
        return exercise;
    }

    void insert(Exercise exercise);

    void update(Exercise exercise);

    int updateFileId(@Param("exercise") Exercise exercise, @Param("fileId") String fileId);

    default void cacheVideoFileId(Exercise exercise, String fileId) {
        if (fileId != null && !fileId.equals(exercise.getFileId()) && updateFileId(exercise, fileId) == 1) {
            exercise.setFileId(fileId);
        }
    }

    int editField(
            @Param("exerciseId") int exerciseId,
            @Param("field") ExerciseEditField field,
            @Param("expected") Object expected,
            @Param("value") Object value
    );

    int editLoad(@Param("exercise") Exercise exercise, @Param("fixed") boolean fixed, @Param("amount") int amount);

    int editVideo(
            @Param("exercise") Exercise exercise,
            @Param("path") String path,
            @Param("fileId") String fileId
    );

    int addType(@Param("exerciseId") int exerciseId, @Param("typeName") String typeName);

    int removeType(@Param("exerciseId") int exerciseId, @Param("typeName") String typeName);

    void deleteTypeLinks(Integer exerciseId);

    boolean hasReferences(int id);

    int deleteById(int id);

    void insertTypeLinks(Exercise exercise);
}
