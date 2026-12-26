package su.msk.nlx2.challengebot.service;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.model.csv.ExerciseCsvImportResult;
import su.msk.nlx2.challengebot.model.type.RepsUnit;
import su.msk.nlx2.challengebot.repository.ExerciseTypeRepository;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;

@Service
@RequiredArgsConstructor
public class CsvImporter {
    private static final String HEADER_NAME = "name";
    private static final String HEADER_TYPE_NAME = "type_name";
    private static final String HEADER_DIFFICULTY = "difficulty";
    private static final String HEADER_BASE_REPS = "base_reps";
    private static final String HEADER_VARIANT_REPS_PERCENT = "variant_reps_percent";
    private static final String HEADER_IS_STATIC_REPS = "is_static_reps";
    private static final String HEADER_STATIC_REPS = "static_reps";
    private static final String HEADER_REPS_UNIT = "reps_unit";
    private static final String HEADER_ENABLED = "enabled";
    private static final String HEADER_SELECTION_GROUP = "selection_group";
    private static final String HEADER_VIDEO_PATH = "video_path";
    private static final String HEADER_COMMENT = "comment";

    private final ExerciseRepository exerciseRepository;
    private final ExerciseTypeRepository exerciseTypeRepository;
    private final DailyRunner dailyRunner;

    public ExerciseCsvImportResult importExercises(Path csvPath) {
        return dailyRunner.updateCatalog(() -> importRows(csvPath));
    }

    private ExerciseCsvImportResult importRows(Path csvPath) {
        int createdCount = 0;
        int updatedCount = 0;
        try (
                Reader reader = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8);
                CSVParser parser = CSVFormat.DEFAULT.builder()
                        .setHeader()
                        .setSkipHeaderRecord(true)
                        .setIgnoreEmptyLines(true)
                        .setTrim(true)
                        .build()
                        .parse(reader)
        ) {
            for (CSVRecord record : parser) {
                boolean created = upsertExercise(record);
                if (created) {
                    createdCount++;
                    continue;
                }
                updatedCount++;
            }
            return new ExerciseCsvImportResult(createdCount, updatedCount);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось прочитать CSV-файл.", e);
        }
    }

    private boolean upsertExercise(CSVRecord record) {
        String name = getRequiredValue(record, HEADER_NAME);
        Set<ExerciseType> types = getTypes(record);
        Integer baseReps = getNonNegativeInteger(record, HEADER_BASE_REPS);
        Boolean staticReps = getBoolean(record, HEADER_IS_STATIC_REPS);
        Integer staticRepsValue = getNonNegativeInteger(record, HEADER_STATIC_REPS);
        RepsUnit repsUnit = getRepsUnit(record);
        Exercise exercise = exerciseRepository.findByName(name).orElseGet(Exercise::new);
        boolean created = exercise.getId() == null;
        Boolean enabled = getOptionalBoolean(record, HEADER_ENABLED).orElse(created ? true : exercise.getEnabled());
        String selectionGroup = getOptionalValue(record, HEADER_SELECTION_GROUP);
        String oldGroup = exercise.normalizedSelectionGroup();
        if (Exercise.isBuiltInAlternativeGroup(oldGroup)) {
            selectionGroup = oldGroup;
        } else if (Exercise.isBuiltInAlternativeGroup(selectionGroup)) {
            throw rowError(record, "Встроенные группы замен нельзя назначать через CSV.");
        }
        String videoPath = getOptionalValue(record, HEADER_VIDEO_PATH);
        String comment = getOptionalValue(record, HEADER_COMMENT);
        String difficulty = getOptionalValue(record, HEADER_DIFFICULTY);
        if (difficulty != null) {
            if (!difficulty.matches("[1-5]")) {
                throw rowError(record, "Поле \"" + HEADER_DIFFICULTY + "\" должно быть целым числом от 1 до 5.");
            }
            exercise.setDifficulty(Integer.parseInt(difficulty));
        }
        String variantRepsPercent = getOptionalValue(record, HEADER_VARIANT_REPS_PERCENT);
        if (variantRepsPercent != null) {
            exercise.setVariantRepsPercent(parseInteger(record, HEADER_VARIANT_REPS_PERCENT, variantRepsPercent, 1));
        }
        exercise.setName(name);
        exercise.getTypes().clear();
        exercise.getTypes().addAll(types);
        exercise.setBaseReps(baseReps);
        exercise.setStaticReps(staticReps);
        exercise.setStaticRepsValue(staticRepsValue);
        exercise.setRepsUnit(repsUnit);
        exercise.setEnabled(enabled);
        exercise.setSelectionGroup(selectionGroup);
        exercise.setVideoPath(videoPath);
        exercise.setComment(comment);
        exerciseRepository.save(exercise);
        return created;
    }

    private Set<ExerciseType> getTypes(CSVRecord record) {
        String value = getRequiredValue(record, HEADER_TYPE_NAME);
        List<String> typeNames = Arrays.stream(value.split("[;|]"))
                .map(String::trim)
                .filter(typeName -> !typeName.isEmpty())
                .distinct()
                .toList();
        if (typeNames.isEmpty()) {
            throw rowError(record, "Поле \"" + HEADER_TYPE_NAME + "\" должно содержать хотя бы один тип.");
        }
        return typeNames.stream()
                .map(typeName -> exerciseTypeRepository.findByName(typeName).orElseGet(() -> createType(typeName)))
                .collect(Collectors.toSet());
    }

    private ExerciseType createType(String typeName) {
        ExerciseType type = new ExerciseType();
        type.setName(typeName);
        return exerciseTypeRepository.save(type);
    }

    private String getRequiredValue(CSVRecord record, String header) {
        String value = getRawValue(record, header);
        if (value == null || value.isBlank()) {
            throw rowError(record, "Поле \"" + header + "\" обязательно.");
        }
        return value.trim();
    }

    private String getOptionalValue(CSVRecord record, String header) {
        if (!record.isMapped(header)) {
            return null;
        }
        String value = getRawValue(record, header);
        if (value == null) {
            return null;
        }
        String trimmedValue = value.trim();
        return trimmedValue.isEmpty() ? null : trimmedValue;
    }

    private Integer getNonNegativeInteger(CSVRecord record, String header) {
        return parseInteger(record, header, getRequiredValue(record, header), 0);
    }

    private int parseInteger(CSVRecord record, String header, String value, int minimum) {
        String error = "Поле \"" + header + "\" должно быть целым числом " + minimum + " или больше.";
        try {
            int number = Integer.parseInt(value);
            if (number < minimum) {
                throw rowError(record, error);
            }
            return number;
        } catch (NumberFormatException e) {
            throw rowError(record, error);
        }
    }

    private Boolean getBoolean(CSVRecord record, String header) {
        String value = getRequiredValue(record, header).toLowerCase();
        return parseBoolean(record, header, value);
    }

    private java.util.Optional<Boolean> getOptionalBoolean(CSVRecord record, String header) {
        String value = getOptionalValue(record, header);
        if (value == null) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(parseBoolean(record, header, value.toLowerCase()));
    }

    private Boolean parseBoolean(CSVRecord record, String header, String value) {
        return switch (value) {
            case "true", "1", "yes", "y", "да" -> true;
            case "false", "0", "no", "n", "нет" -> false;
            default -> throw rowError(record, "Поле \"" + header + "\" должно содержать true/false.");
        };
    }

    private RepsUnit getRepsUnit(CSVRecord record) {
        String value = getOptionalValue(record, HEADER_REPS_UNIT);
        if (value == null) {
            return RepsUnit.REPS;
        }
        return switch (value.trim().toLowerCase()) {
            case "repetitions", "repetition", "reps", "rep", "повторения", "повторы", "раз" -> RepsUnit.REPS;
            case "seconds", "second", "sec", "secs", "s", "секунды", "сек" -> RepsUnit.SEC;
            default -> throw rowError(record, "Поле \"" + HEADER_REPS_UNIT + "\" должно содержать repetitions или seconds.");
        };
    }

    private String getRawValue(CSVRecord record, String header) {
        try {
            return record.get(header);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("В CSV отсутствует обязательная колонка \"" + header + "\".");
        }
    }

    private IllegalArgumentException rowError(CSVRecord record, String message) {
        return new IllegalArgumentException("Строка " + (record.getRecordNumber() + 1) + ": " + message);
    }
}
