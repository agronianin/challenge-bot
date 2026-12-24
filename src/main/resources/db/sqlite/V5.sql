CREATE TABLE program_admin (
    program_id INTEGER NOT NULL REFERENCES program(id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES tg_user(id),
    is_owner INTEGER NOT NULL CHECK (is_owner IN (0, 1)),
    PRIMARY KEY (program_id, user_id)
);
CREATE UNIQUE INDEX ux_program_admin_owner ON program_admin(program_id) WHERE is_owner = 1;

ALTER TABLE program_day ADD COLUMN review_required INTEGER NOT NULL DEFAULT 0 CHECK (review_required IN (0, 1));
CREATE INDEX ix_program_day_planned_review ON program_day(program_id, date) WHERE review_required = 1 AND status = 'planned';

ALTER TABLE day_exercise ADD COLUMN review_revision INTEGER NOT NULL DEFAULT 0 CHECK (review_revision >= 0);
ALTER TABLE day_exercise ADD COLUMN review_approved INTEGER NOT NULL DEFAULT 0 CHECK (review_approved IN (0, 1));

CREATE TABLE day_exercise_preview (
    day_exercise_id INTEGER NOT NULL REFERENCES day_exercise(id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES tg_user(id),
    review_revision INTEGER NOT NULL CHECK (review_revision >= 0),
    PRIMARY KEY (day_exercise_id, user_id)
);
