-- Старые доставки не содержат номера сообщения. При ближайшей проверке дня бот пришлёт новую карточку.
ALTER TABLE day_exercise_preview ADD COLUMN message_id INTEGER;
ALTER TABLE day_exercise_preview ADD COLUMN approved INTEGER NOT NULL DEFAULT 0 CHECK (approved IN (0, 1));
ALTER TABLE day_exercise_preview ADD COLUMN video INTEGER NOT NULL DEFAULT 0 CHECK (video IN (0, 1));

ALTER TABLE completion ADD COLUMN revision INTEGER NOT NULL DEFAULT 0 CHECK (revision >= 0);

CREATE TABLE personal_day_card (
    program_day_id INTEGER NOT NULL REFERENCES program_day(id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES tg_user(id) ON DELETE CASCADE,
    message_id INTEGER NOT NULL,
    body_html TEXT NOT NULL,
    PRIMARY KEY (program_day_id, user_id)
);

-- Сохраняем название на момент оценки, чтобы правка каталога не меняла историю участника.
CREATE TABLE exercise_rating (
    day_exercise_id INTEGER NOT NULL REFERENCES day_exercise(id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES tg_user(id) ON DELETE CASCADE,
    exercise_id INTEGER NOT NULL,
    exercise_name TEXT NOT NULL,
    choice TEXT NOT NULL,
    replacement_name TEXT,
    replacement_message_id INTEGER,
    PRIMARY KEY (day_exercise_id, user_id, exercise_id)
);
