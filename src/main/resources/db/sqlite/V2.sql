ALTER TABLE tg_user ADD COLUMN max_push_ups INTEGER
    CHECK (max_push_ups IS NULL OR (typeof(max_push_ups) = 'integer' AND max_push_ups BETWEEN 0 AND 2147483647));

ALTER TABLE exercise ADD COLUMN difficulty INTEGER NOT NULL DEFAULT 3
    CHECK (typeof(difficulty) = 'integer' AND difficulty BETWEEN 1 AND 5);

ALTER TABLE program ADD COLUMN difficulty INTEGER NOT NULL DEFAULT 3
    CHECK (typeof(difficulty) = 'integer' AND difficulty BETWEEN 1 AND 5);
