ALTER TABLE exercise ADD COLUMN variant_reps_percent INTEGER NOT NULL DEFAULT 100
    CHECK (typeof(variant_reps_percent) = 'integer' AND variant_reps_percent BETWEEN 1 AND 2147483647);
