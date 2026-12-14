-- Skills the learner removed from what their goal requires. Remembered for as long as they have that
-- goal, so that interpreting it again does not bring the skills back.
create table waived_skill (
    learner_id uuid    not null references learner on delete cascade,
    skill_id   integer not null,
    primary key (learner_id, skill_id)
);
