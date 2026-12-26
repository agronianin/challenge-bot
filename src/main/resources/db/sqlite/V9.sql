-- Одна сводка тренировки на администратора. Старые доставки нужны, пока новая сводка не принята Telegram.
CREATE TABLE workout_preview (
    program_day_id INTEGER NOT NULL REFERENCES program_day(id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES tg_user(id) ON DELETE CASCADE,
    message_id INTEGER NOT NULL,
    revision INTEGER NOT NULL CHECK (revision >= 0),
    source_version TEXT NOT NULL,
    body_html TEXT NOT NULL,
    PRIMARY KEY (program_day_id, user_id)
);

-- Сообщения альбома и предыдущие части длинного текста. Кнопки есть только под самой сводкой.
CREATE TABLE workout_preview_part (
    program_day_id INTEGER NOT NULL,
    user_id INTEGER NOT NULL,
    position INTEGER NOT NULL,
    message_id INTEGER,
    exercise_id INTEGER,
    video_source TEXT,
    body_html TEXT NOT NULL,
    PRIMARY KEY (program_day_id, user_id, position),
    FOREIGN KEY (program_day_id, user_id) REFERENCES workout_preview(program_day_id, user_id) ON DELETE CASCADE
);

-- После замены сводки Telegram может временно отклонить удаление старых сообщений.
CREATE TABLE workout_preview_cleanup (
    program_day_id INTEGER NOT NULL,
    user_id INTEGER NOT NULL,
    message_id INTEGER NOT NULL,
    PRIMARY KEY (program_day_id, user_id, message_id),
    FOREIGN KEY (program_day_id, user_id) REFERENCES workout_preview(program_day_id, user_id) ON DELETE CASCADE
);
