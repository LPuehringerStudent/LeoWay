package at.leoway.api.stats;

import java.util.Optional;

/**
 * Baseline risk for one connection on one weekday (F11, #138), "based on averages" as the spec
 * allows until the ML model exists. Pure arithmetic, so the thresholds are unit-tested without a
 * database.
 *
 * <ul>
 *   <li>Fewer than {@value #MIN_RUNS} measured runs: not enough history, no level and no buffer.
 *   <li>Share of measured runs late by more than {@code leoway.stats.late-after-minutes} (3): below
 *       {@value #MEDIUM_FROM_PERCENT} % is LOW, below {@value #HIGH_FROM_PERCENT} % is MEDIUM,
 *       otherwise HIGH.
 *   <li>Suggested buffer: the 80th-percentile delay rounded up to whole minutes, 0 for LOW, at most
 *       {@value #MAX_BUFFER} (the largest buffer a route can store).
 * </ul>
 */
public final class DelayRisk {
    private DelayRisk() {}

    public enum Level {
        LOW,
        MEDIUM,
        HIGH
    }

    public static final int MIN_RUNS = 10;
    public static final int MEDIUM_FROM_PERCENT = 10;
    public static final int HIGH_FROM_PERCENT = 30;
    public static final int MAX_BUFFER = 30;

    /** Empty if there are fewer than {@link #MIN_RUNS} measured runs. */
    public static Optional<Level> level(long measuredRuns, long lateRuns) {
        if (measuredRuns < MIN_RUNS) {
            return Optional.empty();
        }
        // Whole numbers, so 3 of 30 is exactly 10 % and counts as MEDIUM.
        if (lateRuns * 100 < MEDIUM_FROM_PERCENT * measuredRuns) {
            return Optional.of(Level.LOW);
        }
        if (lateRuns * 100 < HIGH_FROM_PERCENT * measuredRuns) {
            return Optional.of(Level.MEDIUM);
        }
        return Optional.of(Level.HIGH);
    }

    /** Minutes of buffer to suggest; early departures (negative delays) count as 0. */
    public static int buffer(Level level, Double p80Delay) {
        if (level == Level.LOW || p80Delay == null || p80Delay <= 0) {
            return 0;
        }
        return (int) Math.min(MAX_BUFFER, Math.ceil(p80Delay - 1e-9));
    }
}
