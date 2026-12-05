ALTER TABLE race_session ADD COLUMN is_cancelled boolean NOT NULL
    DEFAULT false;

UPDATE race_session
SET is_cancelled = true
WHERE session_key IN (
                      9079, 9080, 9081, 9082, 9086,          -- 2023 Imola
                      11254, 11255, 11256, 11257, 11261,     -- 2026 Bahrain
                      11262, 11263, 11264, 11265, 11269      -- 2026 Saudi Arabia
    );