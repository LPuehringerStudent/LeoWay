package at.leoway.api.lateness;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.stats.DelayRisk;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * When a matched connection supports a delay appeal (#136, F07). Pure logic, so it can be tested
 * without a database.
 *
 * <p>The form teachers accept any proof (#10): a recorded delay, a cancellation or a bus that is
 * always late. The sync only stores absences that end within the first lesson, so "longer than the
 * first lesson" never reaches this point. In order of strength:
 *
 * <ol>
 *   <li>{@link Kind#CANCELLED}: the trip was reported cancelled.
 *   <li>{@link Kind#DELAY}: a live delay of at least {@value #MIN_DELAY_MINUTES} min that explains
 *       the lateness to within {@value #WINDOW_MINUTES} min (spec: "proposed: 15 minutes").
 *   <li>{@link Kind#TRACK_RECORD}: this departure is late so often that its risk is HIGH ({@link
 *       DelayRisk}), and its 90th-percentile delay explains the lateness to within the same window.
 * </ol>
 */
public final class AppealRules {
    /** Minutes the student may arrive later than the delay alone would explain. */
    public static final int WINDOW_MINUTES = 15;

    /** Smaller delays don't count as proof, so a 1-minute delay can't explain 16 minutes late. */
    public static final int MIN_DELAY_MINUTES = 3;

    private AppealRules() {}

    public enum Kind {
        DELAY,
        CANCELLED,
        TRACK_RECORD
    }

    /**
     * How often this departure was late before the lateness day.
     *
     * @param lateAfterMinutes a run counts as late above this delay
     * @param p90Delay 90th-percentile delay of the measured runs; null if none was measured
     */
    public record History(
            LocalDate from,
            LocalDate to,
            long measuredRuns,
            long lateRuns,
            int lateAfterMinutes,
            Double p90Delay) {}

    /**
     * Share of late runs in percent, rounded. A track record only exists with at least {@link
     * DelayRisk#MIN_RUNS} measured runs, so {@code measuredRuns} is never 0 there; the guard only
     * keeps a damaged row from dividing by 0.
     */
    public static int latePercent(long lateRuns, long measuredRuns) {
        return (int) Math.round(100.0 * lateRuns / Math.max(1, measuredRuns));
    }

    /**
     * @param history only for {@link Kind#TRACK_RECORD}
     */
    public record Evidence(Kind kind, History history) {}

    public static boolean cancelled(DelayRecord row) {
        return row.tripStatus != null && row.tripStatus.toUpperCase(Locale.ROOT).contains("CANCEL");
    }

    /**
     * The strongest evidence for this lateness; {@code history} is only read if nothing stronger
     * fits.
     */
    public static Optional<Evidence> evidence(
            int minutesLate, DelayRecord row, Supplier<Optional<History>> history) {
        if (minutesLate <= 0) {
            return Optional.empty();
        }
        if (cancelled(row)) {
            return Optional.of(new Evidence(Kind.CANCELLED, null));
        }
        if (row.reportedDelay != null
                && row.reportedDelay >= MIN_DELAY_MINUTES
                && minutesLate <= row.reportedDelay + WINDOW_MINUTES) {
            return Optional.of(new Evidence(Kind.DELAY, null));
        }
        return history.get()
                .filter(h -> alwaysLate(minutesLate, h))
                .map(h -> new Evidence(Kind.TRACK_RECORD, h));
    }

    static boolean alwaysLate(int minutesLate, History h) {
        boolean high =
                DelayRisk.level(h.measuredRuns(), h.lateRuns())
                        .filter(l -> l == DelayRisk.Level.HIGH)
                        .isPresent();
        return high
                && h.p90Delay() != null
                && minutesLate <= Math.ceil(h.p90Delay() - 1e-9) + WINDOW_MINUTES;
    }
}
