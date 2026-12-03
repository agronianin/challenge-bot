package su.msk.nlx2.challengebot.service;

import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;

@Service
@RequiredArgsConstructor
public class ExerciseAlternativeService {
    private final ExerciseRepository exercises;

    public Optional<Exercise> findAlternative(Exercise source) {
        Integer configuredId = source.getAlternativeExerciseId();
        if (configuredId != null) {
            Optional<Exercise> configured = exercises.findById(configuredId).filter(candidate -> isValidAlternative(source, candidate));
            if (configured.isPresent()) {
                return configured;
            }
        }
        return Optional.ofNullable(starterGroup(source))
                .flatMap(exercises::findBySelectionGroup)
                .filter(candidate -> isValidAlternative(source, candidate));
    }

    public boolean isValidAlternative(Exercise source, Exercise candidate) {
        if (!Boolean.TRUE.equals(candidate.getEnabled()) || Objects.equals(source.getId(), candidate.getId())) {
            return false;
        }
        String candidateGroup = candidate.normalizedSelectionGroup();
        if (Exercise.isBuiltInAlternativeGroup(candidateGroup)) {
            return candidateGroup.equals(starterGroup(source)) && candidate.getDifficulty() == 1;
        }
        return candidate.getDifficulty() < source.getDifficulty()
                && source.getTypes().stream().anyMatch(type ->
                        candidate.getTypes().stream().anyMatch(other -> Objects.equals(type.getName(), other.getName())));
    }

    private String starterGroup(Exercise source) {
        String group = source.normalizedSelectionGroup();
        if (Exercise.PULL_UPS_GROUP.equals(group)) {
            return Exercise.PULL_UPS_ALTERNATIVE_GROUP;
        }
        return Exercise.PUSH_UPS_GROUP.equals(group) ? Exercise.PUSH_UPS_ALTERNATIVE_GROUP : null;
    }
}
