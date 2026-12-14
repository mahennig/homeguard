-- homeguard data model, see ARCHITECTURE.md

create table asset (
    id          bigint generated always as identity primary key,
    asset_key   text        not null unique,
    area        text        not null check (area in ('NAS', 'NETWORK', 'PC', 'WEBSITE', 'ACCOUNT')),
    type        text        not null,
    name        text        not null,
    attributes  jsonb       not null default '{}'::jsonb,
    active      boolean     not null default true
);

create table check_run (
    id          bigint generated always as identity primary key,
    check_id    text        not null,
    asset_id    bigint      not null references asset (id),
    started_at  timestamptz not null,
    duration_ms bigint      not null,
    outcome     text        not null check (outcome in ('OK', 'ERROR')),
    error       text
);
create index check_run_check_asset_started on check_run (check_id, asset_id, started_at desc);
create index check_run_started on check_run (started_at);

create table posture_result (
    id           bigint generated always as identity primary key,
    check_run_id bigint not null unique references check_run (id) on delete cascade,
    status       text   not null check (status in ('PASS', 'WARN', 'FAIL', 'UNKNOWN')),
    message      text   not null,
    fix_hint     text
);

-- Only snapshots that differ from the baseline are stored; a baseline keeps its snapshot
-- even after the check run it came from has been deleted by retention.
create table snapshot (
    id           bigint generated always as identity primary key,
    check_run_id bigint      references check_run (id) on delete set null,
    check_id     text        not null,
    asset_id     bigint      not null references asset (id),
    created_at   timestamptz not null,
    content_hash text        not null,
    content      jsonb       not null
);
create index snapshot_check_asset on snapshot (check_id, asset_id, created_at desc);

create table baseline (
    id          bigint generated always as identity primary key,
    check_id    text        not null,
    asset_id    bigint      not null references asset (id),
    snapshot_id bigint      not null references snapshot (id),
    accepted_at timestamptz not null,
    accepted_by text        not null check (accepted_by in ('USER', 'CORRELATION', 'SYSTEM')),
    unique (check_id, asset_id)
);

create table finding (
    id            bigint generated always as identity primary key,
    check_id      text        not null,
    asset_id      bigint      not null references asset (id),
    severity      text        not null check (severity in ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW')),
    title         text        not null,
    details       jsonb       not null default '{}'::jsonb,
    fix_hint      text,
    status        text        not null check (status in ('OPEN', 'ACKNOWLEDGED', 'EXPECTED', 'RESOLVED')),
    snapshot_hash text,
    first_seen    timestamptz not null,
    last_seen     timestamptz not null,
    notified_at   timestamptz,
    resolved_at   timestamptz
);
-- at most one active finding per check and asset
create unique index finding_active on finding (check_id, asset_id) where status in ('OPEN', 'ACKNOWLEDGED');
create index finding_status on finding (status, severity);

create table agent_device (
    id             bigint generated always as identity primary key,
    name           text not null unique,
    token_hash     text not null,
    last_report_at timestamptz
);
