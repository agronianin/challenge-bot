package su.msk.nlx2.challengebot.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

@Configuration(proxyBeanMethods = false)
public class SqliteConfiguration {
    private static final String JDBC_PREFIX = "jdbc:sqlite:";
    private static final int SCHEMA_VERSION = 1;

    @Bean
    HikariDataSource dataSource(Environment environment) throws IOException, SQLException {
        String url = environment.getRequiredProperty("spring.datasource.url");
        if (!url.startsWith(JDBC_PREFIX)) {
            throw new IllegalStateException("Укажите SQLite в spring.datasource.url. Для PostgreSQL сначала выполните перенос данных.");
        }
        String storage = url.substring(JDBC_PREFIX.length());
        if (storage.isBlank() || storage.startsWith(":") || storage.startsWith("file:") || storage.contains("?")) {
            throw new IllegalStateException("Укажите путь к файлу SQLite в spring.datasource.url.");
        }
        Path database = Path.of(storage).toAbsolutePath();
        String legacyUrl = environment.getProperty("DATABASE_URL", "");
        boolean legacyDatabaseConfigured = legacyUrl.startsWith("jdbc:postgresql:")
                || environment.containsProperty("DB_NAME")
                || environment.containsProperty("DB_USER")
                || environment.containsProperty("DB_PASSWORD");
        if (!Files.exists(database) && legacyDatabaseConfigured) {
            throw new IllegalStateException("Найдено окружение PostgreSQL. Перенесите данные или удалите старые настройки после проверки.");
        }
        Files.createDirectories(database.getParent());
        SQLiteConfig settings = new SQLiteConfig();
        settings.enforceForeignKeys(true);
        settings.setBusyTimeout(5000);
        // Захватываем запись до первого чтения внутри транзакции.
        settings.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
        SQLiteDataSource sqlite = new SQLiteDataSource(settings);
        sqlite.setUrl(JDBC_PREFIX + database);
        migrate(sqlite, legacyDatabaseConfigured);
        HikariDataSource pool = new HikariDataSource();
        pool.setDataSource(sqlite);
        pool.setMaximumPoolSize(1);
        pool.setMinimumIdle(0);
        return pool;
    }

    private void migrate(SQLiteDataSource sqlite, boolean legacyDatabaseConfigured) throws SQLException {
        try (Connection connection = sqlite.getConnection(); Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            try {
                int version;
                try (ResultSet result = statement.executeQuery("PRAGMA user_version")) {
                    result.next();
                    version = result.getInt(1);
                }
                if (version < 0 || version > SCHEMA_VERSION) {
                    throw new IllegalStateException("Версия схемы SQLite не поддерживается: " + version);
                }
                if (version == 0) {
                    if (legacyDatabaseConfigured) {
                        throw new IllegalStateException("Найдено окружение PostgreSQL. Инициализация пустой SQLite остановлена.");
                    }
                    try (ResultSet objects = statement.executeQuery("SELECT 1 FROM sqlite_schema LIMIT 1")) {
                        if (objects.next()) {
                            throw new IllegalStateException("Файл SQLite уже содержит объекты без версии схемы.");
                        }
                    }
                }
                while (version < SCHEMA_VERSION) {
                    version++;
                    ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/sqlite/V" + version + ".sql"));
                    statement.execute("PRAGMA user_version = " + version);
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    exception.addSuppressed(rollbackError);
                }
                throw exception;
            }
        }
    }
}
