CREATE TABLE tg_user (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    tg_id INTEGER NOT NULL UNIQUE,
    name TEXT,
    locale TEXT,
    max_pull_ups INTEGER,
    role TEXT NOT NULL DEFAULT 'USER'
);

CREATE TABLE chat (
    tg_chat_id INTEGER PRIMARY KEY NOT NULL,
    title TEXT
);

CREATE TABLE program (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    chat_tg_id INTEGER NOT NULL REFERENCES chat(tg_chat_id),
    days_total INTEGER NOT NULL,
    start_date TEXT NOT NULL,
    post_time TEXT NOT NULL,
    timezone TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    exercises_per_day INTEGER NOT NULL DEFAULT 3,
    types_per_day INTEGER NOT NULL DEFAULT 2,
    rest_day_frequency INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX ix_program_chat_tg_id ON program(chat_tg_id);

CREATE TABLE exercise_type (
    name TEXT PRIMARY KEY NOT NULL
);
INSERT INTO exercise_type(name) VALUES
    ('спина'),
    ('пресс'),
    ('сгибатели ног'),
    ('разгибатели ног'),
    ('сгибатели рук'),
    ('разгибатели рук'),
    ('кардио'),
    ('Растяжка');

CREATE TABLE exercise (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL UNIQUE,
    base_reps INTEGER NOT NULL,
    is_static_reps INTEGER NOT NULL DEFAULT 0 CHECK (is_static_reps IN (0, 1)),
    static_reps INTEGER NOT NULL DEFAULT 0,
    reps_unit TEXT NOT NULL DEFAULT 'REPS',
    enabled INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    selection_group TEXT,
    comment TEXT,
    video_path TEXT,
    file_id TEXT
);

CREATE TABLE exercise_type_link (
    exercise_id INTEGER NOT NULL REFERENCES exercise(id),
    type_name TEXT NOT NULL REFERENCES exercise_type(name),
    PRIMARY KEY (exercise_id, type_name)
);
CREATE INDEX ix_exercise_type_link_type_name ON exercise_type_link(type_name);

CREATE TABLE program_day (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    program_id INTEGER NOT NULL REFERENCES program(id),
    day_index INTEGER NOT NULL,
    date TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'planned',
    UNIQUE (program_id, day_index)
);

CREATE TABLE day_exercise (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    program_day_id INTEGER NOT NULL REFERENCES program_day(id),
    exercise_id INTEGER NOT NULL REFERENCES exercise(id),
    reps INTEGER NOT NULL,
    UNIQUE (program_day_id, exercise_id)
);
CREATE INDEX ix_day_exercise_exercise_id ON day_exercise(exercise_id);

CREATE TABLE completion (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    program_day_id INTEGER NOT NULL REFERENCES program_day(id),
    user_id INTEGER NOT NULL REFERENCES tg_user(id),
    completed_at TEXT,
    is_completed INTEGER NOT NULL DEFAULT 1 CHECK (is_completed IN (0, 1)),
    UNIQUE (program_day_id, user_id)
);
CREATE INDEX ix_completion_user_id ON completion(user_id);

CREATE TABLE user_reminder (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES tg_user(id),
    enabled INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    remind_time TEXT NOT NULL,
    UNIQUE (user_id, remind_time)
);

CREATE TABLE program_participant (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    program_id INTEGER NOT NULL REFERENCES program(id),
    user_id INTEGER NOT NULL REFERENCES tg_user(id),
    joined_at TEXT NOT NULL,
    active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1)),
    UNIQUE (program_id, user_id)
);
CREATE INDEX ix_program_participant_user_id ON program_participant(user_id);

CREATE TABLE program_day_message (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    program_day_id INTEGER NOT NULL REFERENCES program_day(id),
    tg_chat_id INTEGER NOT NULL,
    message_id INTEGER NOT NULL,
    created_at TEXT NOT NULL,
    UNIQUE (tg_chat_id, message_id)
);
CREATE INDEX ix_program_day_message_program_day_id ON program_day_message(program_day_id);
