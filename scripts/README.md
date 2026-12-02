# Запуск и эксплуатация

Команды выполняются из корня проекта. Для контейнера нужны Docker Engine и Compose, для локальной Java-сборки — JDK 25 и Maven Wrapper. Скрипту запуска и резервированию нужен Python 3.8 или новее. Для ручных SQL-команд установи `sqlite3`, для переноса из PostgreSQL — `psql`.

## Первый запуск

Создай окружение при первой настройке и заполни `runtime.env`:

```bash
mkdir -p .local
chmod 700 .local
cp -n .env.example .local/runtime.env
chmod 600 .local/runtime.env
./scripts/init-config.sh
./scripts/restart-bot.sh
./scripts/compose.sh ps
./scripts/compose.sh logs --tail=100 bot
```

Compose запускает один сервис без опубликованных портов. Бот создаёт файл `.local/data/challenge.sqlite`, применяет миграции и открывает БД до запуска Telegram и планировщика. Перезапуск сохраняет данные за счёт каталога, смонтированного в `/app/data`.

`scripts/compose.sh` читает `.local/runtime.env`. Для проверки конфигурации без печати секретов используй `./scripts/compose.sh config --quiet`. `init-config.sh` выгружает шаблоны в `.local/config/` и отказывается перезаписывать его. Бот читает приложение и локализацию из сохранённых конфигов. Стандартную конфигурацию Logback бот берёт из образа. Для собственных настроек укажи `LOGGING_CONFIG=/app/external-config/logback-spring.xml` в окружении.

Лимит контейнера составляет 192 МиБ, максимальная куча JVM — 48 МиБ. При необходимости меняй лимит контейнера через `BOT_MEMORY_LIMIT` в `.local/runtime.env`. Консольные логи и `.local/logs/application-info.log` ротируются. Видео доступны в `/app/videos` только для чтения. Порядок подготовки — в [описании набора данных](../datasets/README.md).

Для локального запуска передай параметры из `.local/runtime.env` через окружение или IDE. При отдельной проверке используй другое значение `SQLITE_PATH`, отдельный каталог логов и тестовый токен. Пустой токен или `replace_me` отключает polling. Планировщик остаётся активным. Telegram-бот использует long polling, с одним токеном запускай один экземпляр.

Для первого администратора отправь боту `/start`, затем выполни в БД со своим числовым Telegram user ID:

```bash
sqlite3 -cmd '.timeout 5000' .local/data/challenge.sqlite
```

```sql
UPDATE tg_user SET role = 'ADMIN' WHERE tg_id = 123456789;
```

Снова отправь `/start`, заверши настройку и импортируй CSV через администрирование. Добавь бота в группу с правами публикации и удаления его сообщений.

## Обновление и резервирование

Перед обновлением останови бота и сохрани резервную копию SQLite и конфигов. Скрипт использует SQLite Backup API и может снять согласованный снимок работающей базы. Остановка нужна для точной точки возврата перед обновлением.

```bash
./scripts/compose.sh stop bot
mkdir -p .local/backups
python3 scripts/sqlite-data.py backup .local/data/challenge.sqlite .local/backups/challenge-before-update.sqlite
./scripts/restart-bot.sh
./scripts/compose.sh logs --tail=100 bot
```

Проверяй запуск, доступ к старым данным и Telegram-сценарии. Dockerfile собирает с `-DskipTests`. Отдельно запускай `./mvnw clean test`. На VPS с малым объёмом памяти заранее собери образ `challenge-bot:local` для архитектуры VPS, загрузи его через `docker load` и используй `./scripts/restart-bot.sh --no-build`.

Восстановление выполняй с остановленным ботом. Подготовь новый файл из копии и сверку, затем перемести текущую БД **вместе с имеющимися** файлами `-wal`, `-shm` и `-journal` в отдельную папку, сохраняя их имена. Перемести проверенный файл на рабочее место и запусти совместимую версию приложения.

```bash
python3 scripts/sqlite-data.py backup .local/backups/challenge-before-update.sqlite .local/data/challenge-restored.sqlite
```

Команда откажется перезаписывать существующее назначение. Храни SQLite и копию приватной конфигурации также вне VPS. [Правила хранения](../docs/PRIVATE-DATA.md)

## Перенос из PostgreSQL

Этот порядок нужен для установки с прежней схемой. Старый volume и образ бота сохраняй до проверки результата. Начальный запуск SQLite через `restart-bot.sh` блокируется, если найден прежний Compose-volume `pgdata` и рабочий файл SQLite отсутствует. Если проверка подтвердила, что прежние данные не нужны, чистый запуск допускается с `ALLOW_EMPTY_SQLITE=1` после удаления старых настроек БД из окружения.

1. Зафиксируй прежнюю версию проекта и сохрани конфиги. Для подключения задай стандартные переменные libpq: `PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER` и `PGPASSFILE` для закрытого файла паролей. Пользователю БД нужен доступ на чтение к таблицам и последовательностям.
2. Создай дамп и сначала прогони перенос на восстановленной копии. Для окончательного переноса останови прежнего бота и других писателей. PostgreSQL должен оставаться доступен для чтения.

   ```bash
   umask 077
   mkdir -p .local/backups
   pg_dump --format=custom --file=".local/backups/postgres-before-sqlite-$(date +%Y%m%d-%H%M%S).dump"
   ```

3. Запусти перенос в отдельный файл:

   ```bash
   mkdir -p .local/data
   python3 scripts/sqlite-data.py import-postgres .local/data/challenge-import.sqlite
   ```

   Скрипт читает PostgreSQL в согласованном снимке, копирует все прикладные таблицы с исходными идентификаторами, справочниками и значениями последовательностей, проверяет число строк, внешние ключи и целостность SQLite.
4. Сверь исходные и полученные данные. При отсутствующей рабочей SQLite и её журналах поставь результат в `.local/data/challenge.sqlite`. Удали `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `DATABASE_URL` из `.local/runtime.env`; в `.local/config/application.yml` замени старый блок `spring.datasource` настройкой `url: jdbc:sqlite:${SQLITE_PATH:./.local/data/challenge.sqlite}` либо убери блок. Сохрани остальные настройки. Проверь свойства и запусти нового бота только после остановки прежнего.
5. Проверь программы, участников, упражнения, отметки, напоминания и сохранённые идентификаторы Telegram-сообщений. Для возврата останови SQLite-бота и восстанови прежний код, конфиги и подключение к PostgreSQL. Сохрани отдельно записи, сделанные после переключения, перед возвратом.

`psql` можно запустить на хосте с доступом к прежнему PostgreSQL. Если клиент установлен только в контейнере PostgreSQL, передай рабочей папке временный исполняемый `psql` с проксированием stdin/stdout через `docker exec -i`; параметры подключения должны применяться внутри контейнера. Способ подключения и адреса храни в `.local/`.
