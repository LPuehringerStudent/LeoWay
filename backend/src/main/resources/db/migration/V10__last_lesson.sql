-- The way home (#119, F05, A05): today's last lesson per connected student, replaced on every sync (L03).
-- end_at is the end of the last lesson that takes place; planned_end_at the end of the last lesson in the timetable,
-- cancelled ones included. end_at before planned_end_at means lessons end early. Both NULL: no lessons that day.
-- Goes away with the WebUntis connection.
CREATE TABLE last_lesson (
    student_id     bigint PRIMARY KEY REFERENCES webuntis_credential (student_id) ON DELETE CASCADE,
    lesson_date    date NOT NULL,
    end_at         timestamptz,
    planned_end_at timestamptz,
    synced_at      timestamptz NOT NULL,
    CHECK ((end_at IS NULL) OR (planned_end_at IS NOT NULL AND end_at <= planned_end_at))
);
