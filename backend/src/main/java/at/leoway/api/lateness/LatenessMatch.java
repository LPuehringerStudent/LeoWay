package at.leoway.api.lateness;

import at.leoway.api.domain.DelayRecord;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Matches a lateness entry with the connection that morning (#121, base for F07 appeals and F12
 * statistics). Pure logic, so it can be tested without a database.
 *
 * <p>The connection is the last trip that was planned to reach the school stop in time: planned at
 * the school stop no later than lesson start minus the walk to school, and at most {@link #WINDOW}
 * earlier. If the recorder doesn't watch the school stop, the home stop is used with the same
 * window; the ride time is unknown there, so this is the last departure that could at all have been
 * in time. The trip's last recorded row gives the delay; a row without real-time data is "timetable
 * only". No trip in the window: no match, and nothing is guessed.
 */
public final class LatenessMatch {
    /**
     * How far before the latest possible arrival a trip still counts as "that morning's
     * connection".
     */
    static final Duration WINDOW = Duration.ofMinutes(45);

    private LatenessMatch() {}

    /** The matched trip at one stop: its last recorded observation. */
    public record Match(DelayRecord row, boolean atSchool) {}

    /**
     * @param rows delay records of that day at the route's school and home stops, any order
     * @param lessonStart start of the lesson the student was late for
     */
    public static Optional<Match> match(
            List<DelayRecord> rows,
            String homeStopId,
            String schoolStopId,
            int walkToSchoolMinutes,
            Instant lessonStart) {
        Instant latest = lessonStart.minus(Duration.ofMinutes(walkToSchoolMinutes));
        Optional<DelayRecord> atSchool = lastTrip(rows, schoolStopId, latest);
        if (atSchool.isPresent()) {
            return Optional.of(new Match(atSchool.get(), true));
        }
        return lastTrip(rows, homeStopId, latest).map(r -> new Match(r, false));
    }

    /**
     * The trip at {@code stopId} with the latest planned time in the window, as its newest
     * observation.
     */
    private static Optional<DelayRecord> lastTrip(
            List<DelayRecord> rows, String stopId, Instant latest) {
        Instant earliest = latest.minus(WINDOW);
        Map<String, DelayRecord> newestPerTrip =
                rows.stream()
                        .filter(r ->
                                r.stopId.equals(stopId)
                                        && !r.plannedAt.isAfter(latest)
                                        && !r.plannedAt.isBefore(earliest))
                        .collect(
                                Collectors.toMap(
                                        r -> r.tripId,
                                        r -> r,
                                        (a, b) -> b.collectedAt.isAfter(a.collectedAt) ? b : a));
        return newestPerTrip.values().stream()
                .max(
                        Comparator.comparing((DelayRecord r) -> r.plannedAt)
                                .thenComparing(r -> r.tripId));
    }
}
