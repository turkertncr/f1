alter table race_session add column is_cancelled boolean not null
    default false;

update race_session
set is_cancelled = true
where session_key in (
                      9079, 9080, 9081, 9082, 9086,          -- 2023 Imola
                      11254, 11255, 11256, 11257, 11261,     -- 2026 Bahrain
                      11262, 11263, 11264, 11265, 11269      -- 2026 Saudi Arabia
    );
