-- Appeals for cancelled trips and for departures that are always late (#10: teachers accept any proof).
-- kind says what the verification page shows. For TRACK_RECORD the departure's history is kept as it was when the
-- student drafted the appeal, so the teacher sees what the student sent even if later runs change the figures.
ALTER TABLE delay_appeal
    ADD COLUMN kind text NOT NULL DEFAULT 'DELAY' CHECK (kind IN ('DELAY', 'CANCELLED', 'TRACK_RECORD')),
    ADD COLUMN history_from date,
    ADD COLUMN history_to date,
    ADD COLUMN history_measured_runs integer CHECK (history_measured_runs >= 0),
    ADD COLUMN history_late_runs integer CHECK (history_late_runs >= 0),
    ADD COLUMN history_late_after_minutes integer,
    ADD CONSTRAINT delay_appeal_history_check CHECK (
        (kind = 'TRACK_RECORD') = (history_from IS NOT NULL)
        AND (history_from IS NULL) = (history_to IS NULL)
        AND (history_from IS NULL) = (history_measured_runs IS NULL)
        AND (history_from IS NULL) = (history_late_runs IS NULL)
        AND (history_from IS NULL) = (history_late_after_minutes IS NULL));
