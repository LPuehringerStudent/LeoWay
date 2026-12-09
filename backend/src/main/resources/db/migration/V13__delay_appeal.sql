-- Delay appeals (#136, F07, S03). A student's appeal links one lateness entry to the delay record behind it. The form
-- teacher's address is entered in the student's mail app and never stored. Only the SHA-256 hash of the verification
-- token is kept, so a database copy can't be turned into working links. Goes away with the student or the entry (L03).
CREATE TABLE delay_appeal (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id        bigint NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    lateness_entry_id bigint NOT NULL REFERENCES lateness_entry (id) ON DELETE CASCADE,
    -- No foreign key: delay_record must stay deletable for retention and untruncatable (V3). A link whose record
    -- was deleted shows "Link not valid".
    delay_record_id   bigint NOT NULL,
    at_school         boolean NOT NULL,     -- arrival at the school stop; false: departure from the home stop
    token_hash        bytea NOT NULL UNIQUE CHECK (octet_length(token_hash) = 32),
    created_at        timestamptz NOT NULL,
    expires_at        timestamptz NOT NULL CHECK (expires_at > created_at),
    revoked_at        timestamptz
);
-- At most one live appeal per lateness entry: drafting again revokes the previous link.
CREATE UNIQUE INDEX delay_appeal_live_idx ON delay_appeal (lateness_entry_id) WHERE revoked_at IS NULL;
CREATE INDEX delay_appeal_student_idx ON delay_appeal (student_id);
