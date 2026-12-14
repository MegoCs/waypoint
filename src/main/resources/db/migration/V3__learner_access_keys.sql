-- The key that opens a learner's data is shown once and never stored, only its SHA-256 hash. A fast
-- hash without salt is enough here: the key is 256 random bits, not a password someone might guess.
-- A learner registered before keys existed has no row and cannot be opened by anyone.

create table learner_access_key (
    learner_id uuid primary key references learner on delete cascade,
    key_hash   bytea not null check (octet_length(key_hash) = 32)
);
