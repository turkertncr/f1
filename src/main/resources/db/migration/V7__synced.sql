
create table synced_year(
    year int primary key,
    completed_at timestamp
);

create table synced_session(
    session_key int primary key,
    year int,
    completed_at timestamp
)