CREATE TABLE exercise_preference (
    user_id INTEGER NOT NULL REFERENCES tg_user(id),
    exercise_id INTEGER NOT NULL REFERENCES exercise(id),
    multiplier NUMERIC NOT NULL DEFAULT 1
        CHECK (typeof(multiplier) IN ('integer', 'real') AND multiplier BETWEEN 0.000001 AND 100),
    replacement_id INTEGER REFERENCES exercise(id) ON DELETE SET NULL,
    needs_alternative INTEGER NOT NULL DEFAULT 0 CHECK (needs_alternative IN (0, 1)),
    assignment_id INTEGER REFERENCES day_exercise(id) ON DELETE SET NULL,
    rated INTEGER NOT NULL DEFAULT 0 CHECK (rated IN (0, 1)),
    alternative_open INTEGER NOT NULL DEFAULT 0 CHECK (alternative_open IN (0, 1)),
    PRIMARY KEY (user_id, exercise_id)
);
CREATE INDEX ix_exercise_preference_assignment_id ON exercise_preference(assignment_id);

ALTER TABLE exercise ADD COLUMN alternative_exercise_id INTEGER REFERENCES exercise(id) ON DELETE SET NULL
    CHECK (alternative_exercise_id IS NULL OR alternative_exercise_id <> id);

INSERT INTO exercise (name, base_reps, is_static_reps, static_reps, selection_group, comment, difficulty)
VALUES
    ('Подтягивания с опорой ногами (стартовая замена)', 3, 1, 3, 'feedback_pull_up',
     'Возьмитесь за устойчивую низкую перекладину и оставьте ноги на полу. Помогайте себе ногами на подъёме и плавно опускайтесь.', 1),
    ('Отжимания от стены (стартовая замена)', 3, 1, 3, 'feedback_push_up',
     'Поставьте ладони на стену на уровне груди. Согните руки, приблизьте грудь к стене и плавно вернитесь в исходное положение.', 1)
ON CONFLICT(name) DO NOTHING;

INSERT INTO exercise_type_link (exercise_id, type_name)
SELECT id, 'спина' FROM exercise WHERE selection_group = 'feedback_pull_up'
UNION ALL
SELECT id, 'разгибатели рук' FROM exercise WHERE selection_group = 'feedback_push_up'
ON CONFLICT(exercise_id, type_name) DO NOTHING;
