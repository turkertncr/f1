create table circuits(
    circuit_id bigint generated always as identity primary key,
    year int not null,
    circuit_key int not null,
    rotation double precision,
    x jsonb not null default '[]'::jsonb,
    y jsonb not null default '[]'::jsonb,
    corners jsonb not null default '[]'::jsonb,
    constraint uk_circuit_key_year unique (circuit_key, year)
);
