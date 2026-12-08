-- The four-week report can scan by time even when all stops are selected.
CREATE INDEX delay_record_stats_time_idx ON delay_record (planned_at)
    WHERE source = 'linz-ag';
