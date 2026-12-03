package su.msk.nlx2.challengebot.config;

import com.zaxxer.hikari.HikariDataSource;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptStatementFailedException;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.env.MockEnvironment;
import su.msk.nlx2.challengebot.model.ExercisePreference;
import su.msk.nlx2.challengebot.repository.ExercisePreferenceRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Проверяет миграцию SQLite и жизненный цикл индивидуальной обратной связи через настоящий маппер.
class ExercisePreferenceMigrationTest {
    @TempDir
    Path directory;

    // Оценка применяется один раз, замена привязана к назначению, а удаление дня сохраняет коэффициент пользователя.
    @Test
    void ratesLatestIssuedAssignmentAndKeepsMultiplierAfterDeletion() throws Exception {
        try (HikariDataSource pool = open(url())) {
            JdbcTemplate db = new JdbcTemplate(pool);
            insertFixtures(db);
            try (SqlSession session = openMapper(pool)) {
                ExercisePreferenceRepository preferences = session.getMapper(ExercisePreferenceRepository.class);
                assertThat(preferences.find(1, 1)).isEmpty();
                assertThat(preferences.rate(1, 1, 1, new BigDecimal("0.8"))).isZero();
                assertThat(preferences.issue(2, 1, 1)).isZero();
                assertThat(preferences.issue(1, 99, 1)).isZero();
                assertThat(preferences.issue(1, 1, 1)).isOne();
                assertThat(preferences.chooseReplacement(1, 1, 1, 2)).isZero();
                assertThat(preferences.rate(1, 1, 1, new BigDecimal("1.2"))).isOne();
                assertThat(preferences.issue(1, 1, 1)).isOne();
                assertThat(preferences.rate(1, 1, 1, new BigDecimal("1.2"))).isZero();
                assertThat(preferences.issue(1, 1, 2)).isOne();
                assertThat(preferences.markUnavailable(1, 1, 1)).isZero();
                assertThat(preferences.markUnavailable(2, 1, 2)).isZero();
                assertThat(preferences.rate(1, 1, 2, new BigDecimal("1.1"))).isOne();
                assertThat(preferences.find(1, 1).orElseThrow().multiplier()).isEqualByComparingTo("1.32");
                assertThat(preferences.issue(1, 1, 3)).isOne();
                assertThat(preferences.markUnavailable(1, 1, 3)).isOne();
                assertThat(preferences.rate(1, 1, 3, new BigDecimal("1.2"))).isZero();
                assertThat(preferences.issue(1, 1, 3)).isOne();
                assertThat(preferences.find(1, 1).orElseThrow().alternativeOpen()).isTrue();
                assertThat(preferences.chooseReplacement(1, 1, 2, 2)).isZero();
                assertThat(preferences.chooseReplacement(1, 1, 3, 2)).isOne();
                assertThat(preferences.chooseReplacement(1, 1, 3, null)).isZero();
                assertThat(preferences.issue(1, 1, 3)).isOne();
                assertThat(preferences.find(1, 1).orElseThrow().replacementId()).isEqualTo(2);
                assertThat(preferences.issue(1, 1, 2)).isOne();
                ExercisePreference reissued = preferences.find(1, 1).orElseThrow();
                assertThat(reissued.needsAlternative()).isFalse();
                assertThat(reissued.replacementId()).isNull();
                assertThat(reissued.multiplier()).isEqualByComparingTo("1.32");
                assertThat(preferences.markUnavailable(1, 1, 2)).isOne();
                assertThat(preferences.chooseReplacement(1, 1, 2, null)).isOne();
                assertThat(preferences.find(1, 1).orElseThrow().replacementId()).isNull();
                assertThat(preferences.issue(1, 1, 3)).isOne();
                assertThat(preferences.markUnavailable(1, 1, 3)).isOne();
            }
            db.update("DELETE FROM day_exercise WHERE id = 3");
            try (SqlSession session = openMapper(pool)) {
                ExercisePreferenceRepository preferences = session.getMapper(ExercisePreferenceRepository.class);
                ExercisePreference preference = preferences.find(1, 1).orElseThrow();
                assertThat(preference.multiplier()).isEqualByComparingTo("1.32");
                assertThat(preference.assignmentId()).isNull();
                assertThat(preference.alternativeOpen()).isFalse();
                assertThat(preferences.markUnavailable(1, 1, 3)).isZero();
                assertThat(preferences.issue(1, 1, 2)).isOne();
                assertThat(preferences.find(1, 1).orElseThrow().rated()).isFalse();
                assertThat(preferences.markUnavailable(1, 1, 2)).isOne();
                preferences.retirePreviousAssignment(1, 1, 2);
                assertThat(preferences.find(1, 1).orElseThrow().alternativeOpen()).isTrue();
                assertThat(preferences.chooseReplacement(1, 1, 2, 2)).isOne();
                preferences.retirePreviousAssignment(1, 1, 1);
                ExercisePreference retired = preferences.find(1, 1).orElseThrow();
                assertThat(retired.assignmentId()).isNull();
                assertThat(retired.alternativeOpen()).isFalse();
                assertThat(retired.needsAlternative()).isFalse();
                assertThat(retired.replacementId()).isNull();
                assertThat(retired.multiplier()).isEqualByComparingTo("1.32");
                assertThat(preferences.chooseReplacement(1, 1, 2, null)).isZero();
            }
        }
    }

    // Фактически выданную замену можно оценить, а два назначения одного дня не могут выдать одно движение.
    @Test
    void ratesReplacementAndRejectsDuplicateMovementInTheSameDay() throws Exception {
        try (HikariDataSource pool = open(url())) {
            JdbcTemplate db = new JdbcTemplate(pool);
            insertFixtures(db);
            db.update("INSERT INTO exercise (id, name, base_reps) VALUES (3, 'Другое упражнение', 8)");
            db.update("INSERT INTO day_exercise (id, program_day_id, exercise_id, reps) VALUES (4, 1, 3, 8)");
            try (SqlSession session = openMapper(pool)) {
                ExercisePreferenceRepository preferences = session.getMapper(ExercisePreferenceRepository.class);
                assertThat(preferences.issue(1, 3, 1)).isZero();
                assertThat(preferences.issue(1, 2, 1)).isOne();
                assertThat(preferences.issue(1, 2, 4)).isZero();
                assertThat(preferences.rate(1, 2, 4, new BigDecimal("0.8"))).isZero();
                assertThat(preferences.rate(1, 2, 1, new BigDecimal("0.8"))).isOne();
                assertThat(preferences.find(1, 1)).isEmpty();
                assertThat(preferences.find(1, 2).orElseThrow().multiplier()).isEqualByComparingTo("0.8");
            }
        }
    }

    // Миграция V2 не создаёт оценок задним числом, а новые настройки переживают перезапуск с ограниченным коэффициентом.
    @Test
    void upgradesExistingDatabaseAndKeepsRatingOnRestart() throws Exception {
        createV2();
        try (HikariDataSource pool = open(url())) {
            JdbcTemplate db = new JdbcTemplate(pool);
            assertThat(db.queryForObject("PRAGMA user_version", Integer.class)).isEqualTo(3);
            assertThat(db.queryForObject("SELECT count(*) FROM day_exercise", Integer.class)).isEqualTo(3);
            try (SqlSession session = openMapper(pool)) {
                ExercisePreferenceRepository preferences = session.getMapper(ExercisePreferenceRepository.class);
                assertThat(preferences.find(1, 1)).isEmpty();
                assertThat(preferences.issue(1, 1, 1)).isOne();
                assertThat(preferences.rate(1, 1, 1, new BigDecimal("1000"))).isOne();
                assertThat(preferences.find(1, 1).orElseThrow().multiplier()).isEqualByComparingTo("100");
                assertThat(preferences.issue(1, 1, 2)).isOne();
                assertThat(preferences.rate(1, 1, 2, new BigDecimal("0.000000001"))).isOne();
            }
        }
        try (HikariDataSource pool = open(url()); SqlSession session = openMapper(pool)) {
            ExercisePreferenceRepository preferences = session.getMapper(ExercisePreferenceRepository.class);
            ExercisePreference saved = preferences.find(1, 1).orElseThrow();
            assertThat(saved.multiplier()).isEqualByComparingTo("0.000001");
            assertThat(saved.assignmentId()).isEqualTo(2);
            assertThat(saved.rated()).isTrue();
        }
    }

    // Конфликт имени индекса оставляет версию и данные V2, включая исходную таблицу назначений.
    @Test
    void rollsBackV3IfItsIndexCannotBeCreated() throws Exception {
        createV2();
        try (Connection connection = DriverManager.getConnection(url()); Statement sql = connection.createStatement()) {
            sql.execute("CREATE INDEX ix_exercise_preference_assignment_id ON tg_user(tg_id)");
            assertThatThrownBy(() -> open(url())).isInstanceOf(ScriptStatementFailedException.class);
            JdbcTemplate db = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            assertThat(db.queryForObject("PRAGMA user_version", Integer.class)).isEqualTo(2);
            assertThat(db.queryForObject("SELECT count(*) FROM sqlite_schema WHERE name = 'exercise_preference'", Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT count(*) FROM day_exercise", Integer.class)).isEqualTo(3);
        }
    }

    private void createV2() throws Exception {
        try (Connection connection = DriverManager.getConnection(url()); Statement sql = connection.createStatement()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/sqlite/V1.sql"));
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/sqlite/V2.sql"));
            sql.execute("PRAGMA user_version = 2");
            insertFixtures(new JdbcTemplate(new SingleConnectionDataSource(connection, true)));
        }
    }

    private void insertFixtures(JdbcTemplate db) {
        // Убираем стартовые варианты из чистой V3, чтобы использовать те же ID, что и при обновлении V2.
        db.update("DELETE FROM exercise_type_link");
        db.update("DELETE FROM exercise");
        db.update("INSERT INTO tg_user (id, tg_id) VALUES (1, 10), (2, 20)");
        db.update("INSERT INTO exercise (id, name, base_reps) VALUES (1, 'Упражнение', 10), (2, 'Замена', 5)");
        db.update("INSERT INTO chat (tg_chat_id) VALUES (30)");
        db.update("""
                INSERT INTO program (id, chat_tg_id, days_total, start_date, post_time, timezone)
                VALUES (1, 30, 2, '2026-01-01', '08:00', 'UTC'), (2, 30, 1, '2026-01-03', '08:00', 'UTC')
                """);
        db.update("""
                INSERT INTO program_day (id, program_id, day_index, date)
                VALUES (1, 1, 1, '2026-01-01'), (2, 2, 1, '2026-01-03'), (3, 1, 2, '2026-01-02')
                """);
        db.update("""
                INSERT INTO program_participant (program_id, user_id, joined_at, active)
                VALUES (1, 1, '2026-01-01', 1), (2, 1, '2026-01-03', 1), (1, 2, '2026-01-01', 0)
                """);
        db.update("INSERT INTO day_exercise (id, program_day_id, exercise_id, reps) VALUES (1, 1, 1, 10), (2, 2, 1, 11), (3, 3, 1, 12)");
    }

    private String url() {
        return "jdbc:sqlite:" + directory.resolve("test.sqlite");
    }

    private HikariDataSource open(String url) throws Exception {
        return new SqliteConfiguration().dataSource(new MockEnvironment().withProperty("spring.datasource.url", url));
    }

    private SqlSession openMapper(HikariDataSource pool) {
        Configuration configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), pool));
        configuration.addMapper(ExercisePreferenceRepository.class);
        return new SqlSessionFactoryBuilder().build(configuration).openSession(true);
    }
}
