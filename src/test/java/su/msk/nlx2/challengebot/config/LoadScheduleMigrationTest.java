package su.msk.nlx2.challengebot.config;

import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptStatementFailedException;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Проверяет перенос сохранённых программ на коэффициенты нагрузки дня в SQLite.
class LoadScheduleMigrationTest {
    @TempDir
    Path directory;

    // V4 заполняет расписание, а V5 сохраняет выданные задания и порядок публикации старых программ.
    @Test
    void backfillsCoefficientsAndKeepsExistingAssignmentsOnRestart() throws Exception {
        String url = createV3();
        try (HikariDataSource pool = open(url)) {
            JdbcTemplate db = new JdbcTemplate(pool);
            assertThat(db.queryForObject("PRAGMA user_version", Integer.class)).isEqualTo(7);
            assertThat(db.queryForObject("SELECT daily_growth_percent FROM program WHERE id = 1", String.class)).isEqualTo("5");
            assertThat(db.queryForObject("SELECT rest_rollback_percent FROM program WHERE id = 1", String.class)).isEqualTo("50");
            // После четырёх тренировок отдых вычитает 10 процентных пунктов, шестой день повторяет этот коэффициент.
            assertThat(db.queryForList("SELECT load_coefficient FROM program_day WHERE program_id = 1 ORDER BY day_index", String.class))
                    .containsExactly("1.000000000000", "1.050000000000", "1.102500000000", "1.157625000000",
                            "1.057625000000", "1.057625000000", "1.110506250000");
            // Для длинной программы проверяем сохранение дробной части и ограничение роста на уровне 10^16.
            assertThat(db.queryForList("""
                    SELECT load_coefficient FROM program_day
                    WHERE program_id = 2 AND day_index IN (728, 800) ORDER BY day_index
                    """, String.class)).containsExactly("2538752849378828.607332325641", "10000000000000000.000000000000");
            assertThat(db.queryForObject("SELECT reps FROM day_exercise", Integer.class)).isEqualTo(19);
            assertThat(db.queryForObject("SELECT count(*) FROM program_day WHERE review_required = 1", Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT count(*) FROM program_admin", Integer.class)).isZero();
            assertThat(db.queryForList("PRAGMA foreign_key_check")).isEmpty();
            db.update("UPDATE program SET daily_growth_percent = '2.75' WHERE id = 1");
            db.update("UPDATE program_day SET load_coefficient = '1.000000000001' WHERE id = 1");
        }
        try (HikariDataSource pool = open(url)) {
            JdbcTemplate db = new JdbcTemplate(pool);
            assertThat(db.queryForObject("SELECT daily_growth_percent FROM program WHERE id = 1", String.class)).isEqualTo("2.75");
            assertThat(db.queryForObject("SELECT load_coefficient FROM program_day WHERE id = 1", String.class)).isEqualTo("1.000000000001");
        }
    }

    // Если добавление коэффициента дня завершается ошибкой, SQLite отменяет оба добавления настроек программы.
    @Test
    void rollsBackV4WhenTheDayColumnAlreadyExists() throws Exception {
        String url = createV3();
        try (Connection connection = DriverManager.getConnection(url); Statement sql = connection.createStatement()) {
            sql.execute("ALTER TABLE program_day ADD COLUMN load_coefficient TEXT");
            assertThatThrownBy(() -> open(url)).isInstanceOf(ScriptStatementFailedException.class);
            JdbcTemplate db = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            assertThat(db.queryForObject("PRAGMA user_version", Integer.class)).isEqualTo(3);
            assertThat(db.queryForObject("""
                    SELECT count(*) FROM pragma_table_info('program')
                    WHERE name IN ('daily_growth_percent', 'rest_rollback_percent')
                    """, Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT reps FROM day_exercise", Integer.class)).isEqualTo(19);
        }
    }

    // Если миграция V5 прерывается в конце, SQLite оставляет схему V4 и прежнее задание целиком.
    @Test
    void rollsBackReviewSchemaWhenTheDeliveryTableAlreadyExists() throws Exception {
        String url = createV3();
        try (Connection connection = DriverManager.getConnection(url); Statement sql = connection.createStatement()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/sqlite/V4.sql"));
            sql.execute("PRAGMA user_version = 4");
            sql.execute("CREATE TABLE day_exercise_preview (placeholder TEXT)");
            assertThatThrownBy(() -> open(url)).isInstanceOf(ScriptStatementFailedException.class);
            JdbcTemplate db = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            assertThat(db.queryForObject("PRAGMA user_version", Integer.class)).isEqualTo(4);
            assertThat(db.queryForObject("SELECT count(*) FROM sqlite_schema WHERE name = 'program_admin'", Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT count(*) FROM pragma_table_info('day_exercise') WHERE name = 'review_revision'", Integer.class))
                    .isZero();
            assertThat(db.queryForObject("SELECT reps FROM day_exercise", Integer.class)).isEqualTo(19);
        }
    }

    private String createV3() throws Exception {
        String url = "jdbc:sqlite:" + directory.resolve("test.sqlite");
        try (Connection connection = DriverManager.getConnection(url); Statement sql = connection.createStatement()) {
            for (int version = 1; version <= 3; version++) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/sqlite/V" + version + ".sql"));
            }
            sql.execute("PRAGMA user_version = 3");
            sql.execute("INSERT INTO chat (tg_chat_id) VALUES (10)");
            sql.execute("""
                    INSERT INTO program (id, chat_tg_id, days_total, start_date, post_time, timezone, rest_day_frequency)
                    VALUES (1, 10, 7, '2026-01-01', '08:00', 'UTC', 4), (2, 10, 800, '2026-01-01', '08:00', 'UTC', 0)
                    """);
            sql.execute("""
                    WITH RECURSIVE days(day_index) AS (
                        SELECT 1 UNION ALL SELECT day_index + 1 FROM days WHERE day_index < 800
                    )
                    INSERT INTO program_day (program_id, day_index, date)
                    SELECT p.id, days.day_index, date(p.start_date, (days.day_index - 1) || ' days')
                    FROM program p JOIN days ON days.day_index <= p.days_total
                    ORDER BY p.id, days.day_index
                    """);
            sql.execute("UPDATE program_day SET status = 'published' WHERE id = 1");
            sql.execute("INSERT INTO exercise (id, name, base_reps) VALUES (30, 'Тестовое упражнение', 10)");
            sql.execute("INSERT INTO day_exercise (program_day_id, exercise_id, reps) VALUES (1, 30, 19)");
        }
        return url;
    }

    private HikariDataSource open(String url) throws Exception {
        return new SqliteConfiguration().dataSource(new MockEnvironment().withProperty("spring.datasource.url", url));
    }
}
