create table collection_run (
    id             bigint generated always as identity primary key,
    source         varchar(40)  not null,
    scope          varchar(100) not null,
    mode           varchar(20)  not null check (mode in ('FULL', 'INCREMENTAL')),
    status         varchar(20)  not null check (status in ('RUNNING', 'SUCCEEDED', 'FAILED')),
    source_version varchar(60),
    updated_from   date,
    fetched_count  int          not null default 0,
    changed_count  int          not null default 0,
    error_message  text,
    started_at     timestamptz  not null default now(),
    finished_at    timestamptz
);
create unique index ux_collection_run_running
    on collection_run (source, scope) where status = 'RUNNING';

create table source_record (
    id                bigint generated always as identity primary key,
    source            varchar(40)  not null,
    external_id       varchar(100) not null,
    payload           jsonb        not null,
    content_hash      char(64)     not null,
    graph_synced_hash char(64),
    source_updated_on date,
    source_version    varchar(60),
    source_url        text         not null,
    first_seen_at     timestamptz  not null default now(),
    retrieved_at      timestamptz  not null default now(),
    collection_run_id bigint       not null references collection_run (id),
    unique (source, external_id)
);
create index ix_source_record_unsynced
    on source_record (source, id) where graph_synced_hash is distinct from content_hash;
