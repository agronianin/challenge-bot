package su.msk.nlx2.challengebot.config;

import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptStatementFailedException;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Проверяет обновление сохранённой SQLite до версии с двумя максимумами и сложностью.
class DifficultyMigrationTest {
    @TempDir
    Path directory;

    // У старых данных появляются только начальные значения новых полей, а повторный запуск сохраняет правки.
    @Test
    void upgradesPreviousVersionAndKeepsValuesOnRestart() throws Exception {
        String url = previousDatabase();
        try (HikariDataSource pool = open(url)) {
            JdbcTemplate db = new JdbcTemplate(pool);
            assertThat(db.queryForObject("PRAGMA user_version", Integer.class)).isEqualTo(4);
            assertThat(db.queryForObject("SELECT max_pull_ups FROM tg_user", Integer.class)).isEqualTo(6);
            assertThat(db.queryForObject("SELECT max_push_ups FROM tg_user", Integer.class)).isNull();
            assertThat(db.queryForObject("SELECT difficulty FROM exercise WHERE id = 1", Integer.class)).isEqualTo(3);
            assertThat(db.queryForObject("SELECT difficulty FROM program", Integer.class)).isEqualTo(3);
            db.update("UPDATE tg_user SET max_push_ups = 0");
            db.update("UPDATE exercise SET difficulty = 1 WHERE id = 1");
            db.update("UPDATE program SET difficulty = 5");
        }
        try (HikariDataSource pool = open(url)) {
            JdbcTemplate db = new JdbcTemplate(pool);
            assertThat(db.queryForObject("SELECT max_push_ups FROM tg_user", Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT difficulty FROM exercise WHERE id = 1", Integer.class)).isOne();
            assertThat(db.queryForObject("SELECT difficulty FROM program", Integer.class)).isEqualTo(5);
            assertThat(db.queryForList("PRAGMA foreign_key_check")).isEmpty();
        }
    }

    // Конфликт в последней команде возвращает всю миграцию к исходной версии.
    @Test
    void rollsBackAnIncompleteUpgrade() throws Exception {
        String url = previousDatabase();
        try (Connection connection = DriverManager.getConnection(url); Statement sql = connection.createStatement()) {
            sql.execute("ALTER TABLE program ADD COLUMN difficulty INTEGER");
            assertThatThrownBy(() -> open(url)).isInstanceOf(ScriptStatementFailedException.class);
            try (ResultSet result = sql.executeQuery("PRAGMA user_version")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt(1)).isOne();
            }
            try (ResultSet result = sql.executeQuery("SELECT count(*) FROM pragma_table_info('exercise') WHERE name = 'difficulty'")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt(1)).isZero();
            }
        }
    }

    private String previousDatabase() throws Exception {
        String url = "jdbc:sqlite:" + directory.resolve("previous.sqlite");
        try (Connection connection = DriverManager.getConnection(url); Statement sql = connection.createStatement()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/sqlite/V1.sql"));
            sql.execute("PRAGMA user_version = 1");
            sql.execute("INSERT INTO tg_user (tg_id, max_pull_ups) VALUES (10, 6)");
            sql.execute("INSERT INTO exercise (name, base_reps) VALUES ('Тестовое упражнение', 8)");
            sql.execute("INSERT INTO chat (tg_chat_id) VALUES (20)");
            sql.execute("""
                    INSERT INTO program (chat_tg_id, days_total, start_date, post_time, timezone, status)
                    VALUES (20, 10, '2026-01-01', '08:00', 'UTC', 'ACTIVE')
                    """);
        }
        return url;
    }

    private HikariDataSource open(String url) throws Exception {
        return new SqliteConfiguration().dataSource(new MockEnvironment().withProperty("spring.datasource.url", url));
    }
}
