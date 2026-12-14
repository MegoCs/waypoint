-- Skill ids refer to the skill graph shipped with the service (data/skills.json). The graph is
-- reference data versioned with the code, so skill_id columns carry no foreign key.

create table learner (
    id               uuid primary key,
    display_name     text        not null check (char_length(display_name) between 1 and 100),
    weekly_hours     smallint    not null check (weekly_hours between 1 and 80),
    goal_kind        text check (goal_kind in ('ROLE', 'PROJECT', 'STACK')),
    goal_title       text check (char_length(goal_title) between 1 and 200),
    goal_description text check (char_length(goal_description) <= 4000),
    goal_source      text check (goal_source in ('AGENT', 'RULES', 'TEMPLATE')),
    goal_summary     text,
    goal_notice      text,
    version          integer     not null default 0,
    created_at       timestamptz not null,
    updated_at       timestamptz not null,
    constraint goal_is_all_or_nothing check (
        (goal_kind is null and goal_title is null and goal_source is null)
        or (goal_kind is not null and goal_title is not null and goal_source is not null))
);

create table learner_skill (
    learner_id       uuid         not null references learner on delete cascade,
    skill_id         integer      not null,
    level            text         not null
        check (level in ('BEGINNER', 'INTERMEDIATE', 'ADVANCED', 'EXPERT')),
    years_experience numeric(4, 1) not null default 0 check (years_experience between 0 and 60),
    primary key (learner_id, skill_id)
);

create table goal_requirement (
    learner_id   uuid    not null references learner on delete cascade,
    skill_id     integer not null,
    target_level text    not null
        check (target_level in ('BEGINNER', 'INTERMEDIATE', 'ADVANCED', 'EXPERT')),
    origin       text    not null
        check (origin in ('AGENT', 'RULES', 'TEMPLATE', 'MANUAL', 'PREREQUISITE')),
    rationale    text,
    primary key (learner_id, skill_id)
);

create table learning_path (
    id         uuid primary key,
    learner_id uuid        not null unique references learner on delete cascade,
    revision   integer     not null check (revision >= 1),
    created_at timestamptz not null,
    updated_at timestamptz not null
);

create table path_step (
    id                uuid primary key,
    path_id           uuid        not null references learning_path on delete cascade,
    position          integer     not null check (position >= 0),
    skill_id          integer     not null,
    from_level        text        not null
        check (from_level in ('NONE', 'BEGINNER', 'INTERMEDIATE', 'ADVANCED')),
    to_level          text        not null
        check (to_level in ('BEGINNER', 'INTERMEDIATE', 'ADVANCED', 'EXPERT')),
    base_hours        integer     not null check (base_hours > 0),
    estimated_hours   integer     not null check (estimated_hours > 0),
    status            text        not null check (status in ('PENDING', 'DONE')),
    completed_at      timestamptz,
    added_in_revision integer     not null,
    guidance          jsonb,
    unique (path_id, skill_id, to_level),
    constraint done_steps_have_a_completion_time check ((status = 'DONE') = (completed_at is not null))
);

create index path_step_by_path on path_step (path_id, position);

-- Append-only history of what happened to a path and why: the answer to "what changed?".
create table path_change (
    id          bigint generated always as identity primary key,
    path_id     uuid        not null references learning_path on delete cascade,
    revision    integer     not null,
    kind        text        not null
        check (kind in ('PATH_CREATED', 'STEP_ADDED', 'STEP_REMOVED', 'STEP_COMPLETED', 'EFFORT_ADJUSTED')),
    skill_id    integer,
    to_level    text,
    reason      text        not null,
    occurred_at timestamptz not null
);

create index path_change_by_path on path_change (path_id, id desc);
