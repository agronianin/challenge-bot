#!/usr/bin/env python3
"""Резервирование SQLite и однократный перенос старой PostgreSQL."""
import argparse
import datetime
import json
import os
from pathlib import Path
import sqlite3
import subprocess
import tempfile
from contextlib import closing

ROOT = Path(__file__).resolve().parents[1]
TABLES = (
    "tg_user", "chat", "program", "exercise_type", "exercise", "exercise_type_link",
    "program_day", "day_exercise", "completion", "user_reminder",
    "program_participant", "program_day_message",
)
TIMESTAMP_COLUMNS = {
    "completion": "completed_at",
    "program_participant": "joined_at",
    "program_day_message": "created_at",
}
LEGACY_METADATA_TABLES = {"databasechangelog", "databasechangeloglock"}


def validate(database):
    if database.execute("PRAGMA integrity_check").fetchall() != [("ok",)]:
        raise ValueError("Проверка целостности SQLite завершилась ошибкой.")
    if database.execute("PRAGMA foreign_key_check").fetchone():
        raise ValueError("В SQLite найдены нарушенные внешние ключи.")
    if database.execute("PRAGMA user_version").fetchone()[0] < 1:
        raise ValueError("Файл SQLite не содержит версию схемы Challenge.")
    tables = {row[0] for row in database.execute("SELECT name FROM sqlite_schema WHERE type = 'table'")}
    if not set(TABLES) <= tables:
        raise ValueError("В файле SQLite отсутствуют таблицы Challenge.")


def backup(source, target):
    with closing(sqlite3.connect(source.resolve().as_uri() + "?mode=ro", uri=True)) as origin:
        origin.backup(target)


def import_postgres(target):
    # Все таблицы читаются в одном снимке. Подключение задаётся штатными переменными libpq.
    schema = ROOT / "src/main/resources/db/sqlite/V1.sql"
    target.execute("PRAGMA foreign_keys = ON")
    target.executescript(schema.read_text(encoding="utf-8"))
    columns = {table: [row[1] for row in target.execute(f"PRAGMA table_info({table})")] for table in TABLES}
    sequences = {table for table in TABLES if columns[table][0] == "id"}
    table_sql = """
        SELECT json_build_array('tables', array_agg(tablename))
          FROM pg_tables
         WHERE schemaname = 'public';
    """
    query = ["BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;", "SET LOCAL search_path TO public;", table_sql]
    for table in TABLES:
        query.append(f"SELECT json_build_array('{table}', row_to_json(t)) FROM {table} AS t;")
    for table in sorted(sequences):
        query.append(f"""
            SELECT json_build_array('sequence', '{table}', COALESCE(last_value, 0))
              FROM pg_sequences
             WHERE (quote_ident(schemaname) || '.' || quote_ident(sequencename))::regclass
                   = pg_get_serial_sequence('{table}', 'id')::regclass;
        """)
    query.append("COMMIT;")
    arguments = ["psql", "-X", "-qAt", "-w", "-v", "ON_ERROR_STOP=1", "-f", "-"]
    counts = dict.fromkeys(TABLES, 0)
    seen_sequences = set()
    with target, tempfile.TemporaryFile(mode="w+t", encoding="utf-8") as query_file:
        query_file.write("\n".join(query))
        query_file.seek(0)
        # При переносе исходный справочник сохраняется полностью, включая удалённые исходные значения.
        target.execute("DELETE FROM exercise_type")
        environment = dict(os.environ, PGCLIENTENCODING="UTF8")
        with subprocess.Popen(arguments, stdin=query_file, stdout=subprocess.PIPE, text=True,
                              encoding="utf-8", env=environment) as process:
            try:
                for line in process.stdout:
                    kind, *data = json.loads(line)
                    if kind == "tables":
                        if set(data[0] or []) - LEGACY_METADATA_TABLES != set(TABLES):
                            raise ValueError("Набор таблиц PostgreSQL отличается от ожидаемой схемы.")
                    elif kind == "sequence":
                        table, last_value = data
                        seen_sequences.add(table)
                        target.execute("INSERT INTO sqlite_sequence(name, seq) SELECT ?, 0 WHERE NOT EXISTS "
                                       "(SELECT 1 FROM sqlite_sequence WHERE name = ?)", (table, table))
                        target.execute("UPDATE sqlite_sequence SET seq = MAX(seq, ?) WHERE name = ?", (last_value, table))
                    else:
                        row = data[0]
                        names = columns[kind]
                        if set(row) != set(names):
                            raise ValueError(f"Столбцы PostgreSQL отличаются от ожидаемых в таблице {kind}.")
                        timestamp = TIMESTAMP_COLUMNS.get(kind)
                        if timestamp and row[timestamp] is not None:
                            row[timestamp] = iso_temporal(datetime.datetime.fromisoformat(row[timestamp]))
                        if kind == "user_reminder":
                            row["remind_time"] = iso_temporal(datetime.time.fromisoformat(row["remind_time"]))
                        placeholders = ", ".join("?" for _ in names)
                        target.execute(f"INSERT INTO {kind} ({', '.join(names)}) VALUES ({placeholders})",
                                       [row[name] for name in names])
                        counts[kind] += 1
            except Exception:
                process.kill()
                raise
            if process.wait():
                raise ValueError("Чтение PostgreSQL завершилось ошибкой.")
        if seen_sequences != sequences:
            raise ValueError("В PostgreSQL отсутствуют ожидаемые последовательности.")
        for table, count in counts.items():
            if target.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0] != count:
                raise ValueError(f"Количество строк не совпало в таблице {table}.")
        target.execute("PRAGMA user_version = 1")
        validate(target)
    return counts


def iso_temporal(value):
    # Формат совпадает с DateTimeFormatter.ISO_LOCAL_TIME / ISO_LOCAL_DATE_TIME в MyBatis.
    result = value.isoformat()
    return result.rstrip("0") if value.microsecond else result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    backup_parser = commands.add_parser("backup", help="Согласованная копия SQLite в новый файл")
    backup_parser.add_argument("source", type=Path)
    backup_parser.add_argument("destination", type=Path)
    import_parser = commands.add_parser("import-postgres", help="Перенос PostgreSQL в новый файл SQLite")
    import_parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    temporary = None
    try:
        # WAL/SHM могут остаться после аварии. Публиковать новый файл рядом с ними нельзя.
        for suffix in ("", "-wal", "-shm", "-journal"):
            if os.path.lexists(f"{args.destination}{suffix}"):
                raise FileExistsError("Путь назначения уже занят файлом SQLite или его журналом.")
        descriptor, temporary = tempfile.mkstemp(prefix=".sqlite-", dir=args.destination.parent)
        os.close(descriptor)
        with closing(sqlite3.connect(temporary)) as target:
            counts = import_postgres(target) if args.command == "import-postgres" else None
            if args.command == "backup":
                backup(args.source, target)
            validate(target)
        os.link(temporary, args.destination)
        if counts is not None:
            print("Перенесено строк по таблицам:")
            for table, count in counts.items():
                print(f"{table}: {count}")
        print("Файл SQLite создан и проверен.")
    except (OSError, sqlite3.Error, ValueError, KeyError) as error:
        parser.exit(1, f"Операция SQLite прервана. {error}\n")
    finally:
        if temporary is not None:
            Path(temporary).unlink(missing_ok=True)


if __name__ == "__main__":
    main()
