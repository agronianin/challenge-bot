package su.msk.nlx2.challengebot.repository;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.transaction.annotation.Transactional;
import su.msk.nlx2.challengebot.model.Exercise;

@Mapper
public interface ExerciseRepository {
    List<Exercise> findAll();

    Optional<Exercise> findById(Integer id);

    Optional<Exercise> findByName(String name);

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

    void updateFileId(Exercise exercise);

    void deleteTypeLinks(Integer exerciseId);

    void insertTypeLinks(Exercise exercise);
}
