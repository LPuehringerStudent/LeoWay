package at.leoway.api.stats;

import at.leoway.api.leaveby.LeaveBy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@ApplicationScoped
public class DelayStatsService {
    @Inject EntityManager database;

    @ConfigProperty(name = "leoway.stats.late-after-minutes", defaultValue = "3")
    int lateAfterMinutes;

    @Schema(name = "DelayStatisticsSummary")
    public record Summary(
            long recordedRuns,
            long measuredRuns,
            long lateRuns,
            Double latePercent,
            Double averageDelay,
            Double p90Delay,
            Double typicalLateDelay) {}

    @Schema(name = "WeekdayDelayStatistics")
    public record Weekday(int day, Summary summary) {}

    @Schema(name = "ConnectionStatistics")
    public record Connection(
            String line,
            String stopId,
            String plannedTime,
            Summary summary,
            List<Weekday> weekdays) {}

    private record Slot(String line, String stopId, String plannedTime) {}

    // Select the latest observation before testing for missing delays or cancellations.
    // Trip IDs and bays distinguish vehicles that share the same scheduled minute.
    private static final String RUNS =
            """
            WITH latest AS (
                SELECT DISTINCT ON (stop_id, planned_at, line, trip_id, bay)
                       stop_id, planned_at, line, reported_delay, trip_status
                  FROM delay_record
                 WHERE source = 'linz-ag' AND planned_at >= ?1 AND planned_at < ?2 %s
                 ORDER BY stop_id, planned_at, line, trip_id, bay, collected_at DESC, id DESC
            ), runs AS (
                SELECT line, stop_id,
                       to_char(planned_at AT TIME ZONE 'Europe/Vienna', 'HH24:MI') AS planned_time,
                       extract(isodow FROM planned_at AT TIME ZONE 'Europe/Vienna')::int AS weekday,
                       CASE WHEN coalesce(upper(trip_status), '') NOT LIKE '%%CANCEL%%' THEN reported_delay END AS delay
                  FROM latest
            )
            """;

    private static final String QUERY =
            RUNS
                    + """
                    SELECT line, stop_id, planned_time, weekday, count(*), count(delay),
                           count(*) FILTER (WHERE delay > ?3), avg(delay),
                           percentile_cont(0.9) WITHIN GROUP (ORDER BY delay),
                           percentile_cont(0.5) WITHIN GROUP (ORDER BY delay) FILTER (WHERE delay > ?3)
                      FROM runs
                     GROUP BY GROUPING SETS ((line, stop_id, planned_time), (line, stop_id, planned_time, weekday))
                     ORDER BY line, stop_id, planned_time, weekday NULLS FIRST
                    """;

    /**
     * One departure (line, stop, planned Vienna time) on one ISO weekday, for the risk on Home
     * (F11, #138).
     */
    private static final String SLOT_QUERY =
            RUNS
                    + """
                    SELECT count(*), count(delay), count(*) FILTER (WHERE delay > ?3), avg(delay),
                           percentile_cont(0.9) WITHIN GROUP (ORDER BY delay),
                           percentile_cont(0.8) WITHIN GROUP (ORDER BY delay),
                           percentile_cont(0.5) WITHIN GROUP (ORDER BY delay) FILTER (WHERE delay > ?3)
                      FROM runs
                     WHERE planned_time = ?6 %s
                    """;

    /**
     * History of one departure on one weekday.
     *
     * @param p80Delay 80th-percentile delay in minutes over the measured runs, null if none was
     *     measured
     */
    public record SlotHistory(Summary summary, Double p80Delay) {}

    public int lateAfterMinutes() {
        return lateAfterMinutes;
    }

    public List<Connection> connections(LocalDate from, LocalDate to, String stop, Instant now) {
        Instant end = to.plusDays(1).atStartOfDay(LeaveBy.VIENNA).toInstant();
        var query =
                database.createNativeQuery(QUERY.formatted(stop == null ? "" : "AND stop_id = ?4"))
                        .setParameter(1, from.atStartOfDay(LeaveBy.VIENNA).toInstant())
                        // The recorder also sees upcoming departures. They do not belong in the
                        // history yet.
                        .setParameter(2, end.isBefore(now) ? end : now)
                        .setParameter(3, lateAfterMinutes);
        if (stop != null) {
            query.setParameter(4, stop);
        }

        Map<Slot, Connection> grouped = new LinkedHashMap<>();
        for (Object value : query.getResultList()) {
            Object[] row = (Object[]) value;
            Slot slot = new Slot((String) row[0], (String) row[1], (String) row[2]);
            long recorded = ((Number) row[4]).longValue();
            long measured = ((Number) row[5]).longValue();
            long late = ((Number) row[6]).longValue();
            Summary summary =
                    new Summary(
                            recorded,
                            measured,
                            late,
                            measured == 0 ? null : 100.0 * late / measured,
                            decimal(row[7]),
                            decimal(row[8]),
                            decimal(row[9]));
            if (row[3] == null) {
                grouped.put(
                        slot,
                        new Connection(
                                slot.line(),
                                slot.stopId(),
                                slot.plannedTime(),
                                summary,
                                new ArrayList<>()));
            } else {
                grouped.get(slot)
                        .weekdays()
                        .add(new Weekday(((Number) row[3]).intValue(), summary));
            }
        }
        return grouped.values().stream()
                .sorted(
                        Comparator.comparing(
                                        (Connection c) -> c.summary().latePercent(),
                                        Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(
                                        Comparator.comparingLong((Connection c) ->
                                                        c.summary().measuredRuns())
                                                .reversed()))
                .map(c ->
                        new Connection(
                                c.line(),
                                c.stopId(),
                                c.plannedTime(),
                                c.summary(),
                                List.copyOf(c.weekdays())))
                .toList();
    }

    /**
     * The same figures as {@link #connections} for a single departure on one ISO weekday (1 =
     * Monday), plus the 80th-percentile delay. {@code plannedTime} is the Vienna time as HH:MM,
     * like {@link Connection#plannedTime()}.
     */
    public SlotHistory slot(
            String line,
            String stopId,
            String plannedTime,
            int weekday,
            LocalDate from,
            LocalDate to,
            Instant now) {
        return slot(line, stopId, plannedTime, (Integer) weekday, from, to, now);
    }

    /**
     * Like {@link #slot(String, String, String, int, LocalDate, LocalDate, Instant)}, over every
     * weekday.
     */
    public SlotHistory slot(
            String line,
            String stopId,
            String plannedTime,
            LocalDate from,
            LocalDate to,
            Instant now) {
        return slot(line, stopId, plannedTime, null, from, to, now);
    }

    private SlotHistory slot(
            String line,
            String stopId,
            String plannedTime,
            Integer weekday,
            LocalDate from,
            LocalDate to,
            Instant now) {
        Instant end = to.plusDays(1).atStartOfDay(LeaveBy.VIENNA).toInstant();
        var query =
                database.createNativeQuery(
                                SLOT_QUERY.formatted(
                                        "AND stop_id = ?4 AND line = ?5",
                                        weekday == null ? "" : "AND weekday = ?7"))
                        .setParameter(1, from.atStartOfDay(LeaveBy.VIENNA).toInstant())
                        .setParameter(2, end.isBefore(now) ? end : now)
                        .setParameter(3, lateAfterMinutes)
                        .setParameter(4, stopId)
                        .setParameter(5, line)
                        .setParameter(6, plannedTime);
        if (weekday != null) {
            query.setParameter(7, weekday);
        }
        Object[] row = (Object[]) query.getSingleResult();
        long recorded = ((Number) row[0]).longValue();
        long measured = ((Number) row[1]).longValue();
        long late = ((Number) row[2]).longValue();
        return new SlotHistory(
                new Summary(
                        recorded,
                        measured,
                        late,
                        measured == 0 ? null : 100.0 * late / measured,
                        decimal(row[3]),
                        decimal(row[4]),
                        decimal(row[6])),
                decimal(row[5]));
    }

    private static Double decimal(Object value) {
        return value == null ? null : ((Number) value).doubleValue();
    }
}
