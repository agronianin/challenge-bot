package su.msk.nlx2.challengebot.repository;

import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import su.msk.nlx2.challengebot.model.ExerciseType;

@Mapper
public interface ExerciseTypeRepository {
    Optional<ExerciseType> findByName(String name);

    default ExerciseType save(ExerciseType exerciseType) {
        insertIfAbsent(exerciseType);
        return exerciseType;
    }

    void insertIfAbsent(ExerciseType exerciseType);
}
