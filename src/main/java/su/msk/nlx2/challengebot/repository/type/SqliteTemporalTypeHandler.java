package su.msk.nlx2.challengebot.repository.type;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.util.function.Function;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

public abstract class SqliteTemporalTypeHandler<T extends TemporalAccessor> extends BaseTypeHandler<T> {
    private final DateTimeFormatter formatter;
    private final Function<String, T> parser;

    protected SqliteTemporalTypeHandler(DateTimeFormatter formatter, Function<String, T> parser) {
        this.formatter = formatter;
        this.parser = parser;
    }

    @Override
    public void setNonNullParameter(PreparedStatement statement, int index, T value, JdbcType jdbcType) throws SQLException {
        statement.setString(index, formatter.format(value));
    }

    @Override
    public T getNullableResult(ResultSet resultSet, String columnName) throws SQLException {
        return parse(resultSet.getString(columnName));
    }

    @Override
    public T getNullableResult(ResultSet resultSet, int index) throws SQLException {
        return parse(resultSet.getString(index));
    }

    @Override
    public T getNullableResult(CallableStatement statement, int index) throws SQLException {
        return parse(statement.getString(index));
    }

    private T parse(String value) {
        return value == null ? null : parser.apply(value);
    }

    public static final class Date extends SqliteTemporalTypeHandler<LocalDate> {
        public Date() {
            super(DateTimeFormatter.ISO_LOCAL_DATE, LocalDate::parse);
        }
    }

    public static final class Time extends SqliteTemporalTypeHandler<LocalTime> {
        public Time() {
            super(DateTimeFormatter.ISO_LOCAL_TIME, LocalTime::parse);
        }
    }

    public static final class DateTime extends SqliteTemporalTypeHandler<LocalDateTime> {
        public DateTime() {
            // SQLite CURRENT_TIMESTAMP разделяет дату и время пробелом.
            super(DateTimeFormatter.ISO_LOCAL_DATE_TIME, value -> LocalDateTime.parse(value.replace(' ', 'T')));
        }
    }
}
