-- TEXT сохраняет точное десятичное значение при обмене с BigDecimal.
ALTER TABLE program ADD COLUMN daily_growth_percent TEXT NOT NULL DEFAULT '5'
    CHECK (daily_growth_percent GLOB '*[0-9]*' AND daily_growth_percent NOT GLOB '*[^0-9.eE+-]*'
        AND CAST(daily_growth_percent AS NUMERIC) BETWEEN 0 AND 100);

ALTER TABLE program ADD COLUMN rest_rollback_percent TEXT NOT NULL DEFAULT '50'
    CHECK (rest_rollback_percent GLOB '*[0-9]*' AND rest_rollback_percent NOT GLOB '*[^0-9.eE+-]*'
        AND CAST(rest_rollback_percent AS NUMERIC) BETWEEN 0 AND 100);

ALTER TABLE program_day ADD COLUMN load_coefficient TEXT NOT NULL DEFAULT '1'
    CHECK (load_coefficient GLOB '*[0-9]*' AND load_coefficient NOT GLOB '*[^0-9.eE+-]*'
        AND CAST(load_coefficient AS NUMERIC) BETWEEN 1 AND 10000000000000000);

-- Целая часть и 12 знаков дробной части считаются отдельно, чтобы избежать потери точности SQLite REAL.
WITH RECURSIVE
coefficients(program_id, day_index, last_day, cycle, whole, fraction, needs_normalization) AS (
    SELECT p.id, 1, MAX(d.day_index),
           CASE WHEN p.rest_day_frequency > 0 THEN p.rest_day_frequency + 1 END,
           1, 0, 0
    FROM program p
    JOIN program_day d ON d.program_id = p.id AND d.day_index > 0
    GROUP BY p.id

    UNION ALL

    -- Рост 105/100 с HALF_UP и откат N/40 (N умножается на 5% и 50%).
    SELECT program_id, day_index + 1, last_day, cycle,
           CASE
               WHEN (day_index + 1) % cycle = 0 THEN whole - (cycle - 1) / 40 - 1
               WHEN day_index % cycle = 0 THEN whole
               ELSE whole * 105 / 100
           END,
           CASE
               WHEN (day_index + 1) % cycle = 0
                   THEN fraction + 1000000000000 - ((cycle - 1) % 40) * 25000000000
               WHEN day_index % cycle = 0 THEN fraction
               ELSE (whole * 105 % 100 * 1000000000000 + fraction * 105 + 50) / 100
           END,
           1
    FROM coefficients
    WHERE needs_normalization = 0 AND day_index < last_day

    UNION ALL

    -- Переносим переполнение дробной части и ограничиваем результат от 1 до 10^16.
    SELECT program_id, day_index, last_day, cycle,
           MIN(10000000000000000, MAX(1, whole + fraction / 1000000000000)),
           CASE WHEN whole + fraction / 1000000000000 BETWEEN 1 AND 9999999999999999
               THEN fraction % 1000000000000 ELSE 0 END,
           0
    FROM coefficients
    WHERE needs_normalization = 1
)
UPDATE program_day AS day
SET load_coefficient = printf('%lld.%012lld', coefficients.whole, coefficients.fraction)
FROM coefficients
WHERE coefficients.needs_normalization = 0
  AND coefficients.program_id = day.program_id AND coefficients.day_index = day.day_index;
