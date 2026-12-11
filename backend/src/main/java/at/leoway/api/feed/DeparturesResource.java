package at.leoway.api.feed;

import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stops.WatchedStops;
import jakarta.annotation.security.PermitAll;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The next departures at the watched stops, for the public departure board on Home. Public
 * transport data only, no student data, so it needs no login. Read from what the recorder already
 * stored: it stores every departure when first seen and again whenever its delay or status changes,
 * so the newest row per departure is the current state. No extra request to Linz AG is made;
 * answers are cached for {@link #TTL}.
 */
@Path("/departures")
@PermitAll
@ApplicationScoped
@Tag(name = "Departures", description = "Live departures at the stops LeoWay watches (public).")
public class DeparturesResource {
    static final Duration TTL = Duration.ofSeconds(15);
    static final Duration AHEAD = Duration.ofMinutes(90);

    /** A departure stays on the board this long after it should have left. */
    static final Duration GRACE = Duration.ofSeconds(30);

    static final int PER_STOP = 6;

    /**
     * @param planned departure in the timetable
     * @param expected planned plus the reported delay; equal to planned without real-time data
     * @param delayMinutes reported delay, null without real-time data (U03: timetable only)
     * @param cancelled the feed reported the trip as cancelled
     */
    @Schema(name = "Departure")
    public record Departure(
            String line,
            String bay,
            OffsetDateTime planned,
            OffsetDateTime expected,
            Integer delayMinutes,
            boolean cancelled) {}

    @Schema(name = "DepartureStop")
    public record Stop(String id, String name, List<Departure> departures) {}

    /**
     * {@code live} is false when the feed is not OK right now; the board then says the data may be
     * old.
     */
    @Schema(name = "DepartureBoard")
    public record Board(OffsetDateTime updatedAt, boolean live, List<Stop> stops) {}

    @Inject EntityManager em;

    @Inject FeedStatusStore status;

    @ConfigProperty(name = "leoway.feeds.linz-ag.stops", defaultValue = "60501780,60500120")
    List<String> stops;

    private Clock clock = Clock.systemUTC();
    private Board cached;
    private Instant cachedAt = Instant.MIN;

    void useClock(Clock value) {
        clock = value;
        synchronized (this) {
            cached = null;
        }
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(
            summary = "Next departures at the watched stops",
            description =
                    "Up to six departures per stop in the next 90 minutes, soonest expected first,"
                            + " from the Linz AG feed LeoWay already records. Times in Vienna time."
                            + " Public, no login.")
    @APIResponse(
            responseCode = "200",
            description = "The board; stops without departures have an empty list")
    public Board board() {
        Instant now = clock.instant();
        synchronized (this) {
            if (cached != null && cachedAt.plus(TTL).isAfter(now)) {
                return cached;
            }
        }
        Board board = load(now);
        synchronized (this) {
            cached = board;
            cachedAt = now;
        }
        return board;
    }

    @jakarta.transaction.Transactional
    Board load(Instant now) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows =
                em.createNativeQuery(
                                """
                                SELECT DISTINCT ON (trip_id, stop_id, coalesce(bay, ''))
                                       line, stop_id, bay, planned_at, reported_delay, trip_status
                                FROM delay_record
                                WHERE source = 'linz-ag' AND stop_id IN (:stops) AND planned_at BETWEEN :from AND :to
                                ORDER BY trip_id, stop_id, coalesce(bay, ''), collected_at DESC, id DESC
                                """)
                        .setParameter("stops", stops)
                        .setParameter("from", Timestamp.from(now.minus(Duration.ofMinutes(30))))
                        .setParameter("to", Timestamp.from(now.plus(AHEAD)))
                        .getResultList();

        Map<String, List<Departure>> byStop = new LinkedHashMap<>();
        stops.forEach(id -> byStop.put(id, new ArrayList<>()));
        // A departure can appear under two trip ids (#77): keep one per line, bay and planned time.
        Set<String> seen = new LinkedHashSet<>();
        for (Object[] r : rows) {
            String line = (String) r[0];
            String stop = (String) r[1];
            String bay = (String) r[2];
            Instant planned = instant(r[3]);
            Integer delay = r[4] == null ? null : ((Number) r[4]).intValue();
            boolean cancelled =
                    r[5] != null
                            && ((String) r[5])
                                    .toUpperCase(java.util.Locale.ROOT)
                                    .contains("CANCEL");
            Instant expected = planned.plusSeconds(60L * (delay == null ? 0 : delay));
            if (expected.isBefore(now.minus(GRACE))) {
                continue;
            }
            if (!seen.add(stop + "|" + line + "|" + bay + "|" + planned)) {
                continue;
            }
            byStop.computeIfAbsent(stop, k -> new ArrayList<>())
                    .add(
                            new Departure(
                                    line,
                                    bay,
                                    vienna(planned),
                                    vienna(expected),
                                    delay,
                                    cancelled));
        }
        List<Stop> result =
                byStop.entrySet().stream()
                        .map(e ->
                                new Stop(
                                        e.getKey(),
                                        WatchedStops.name(e.getKey()),
                                        e.getValue().stream()
                                                .sorted(
                                                        Comparator.comparing(Departure::expected)
                                                                .thenComparing(Departure::line))
                                                .limit(PER_STOP)
                                                .toList()))
                        .toList();
        boolean live =
                status.find(LinzAgAdapter.ID)
                        .map(h ->
                                h.state() == at.leoway.api.domain.FeedStatus.State.OK
                                        && h.lastSuccessAt() != null
                                        && Duration.between(h.lastSuccessAt(), now)
                                                        .compareTo(FeedPoller.STALE_AFTER)
                                                <= 0)
                        .orElse(false);
        return new Board(vienna(now), live, result);
    }

    private static Instant instant(Object value) {
        if (value instanceof Instant i) {
            return i;
        }
        if (value instanceof Timestamp t) {
            return t.toInstant();
        }
        if (value instanceof OffsetDateTime o) {
            return o.toInstant();
        }
        throw new IllegalStateException("Unexpected time type " + value.getClass());
    }

    private static OffsetDateTime vienna(Instant time) {
        return time.atZone(LeaveBy.VIENNA).toOffsetDateTime();
    }
}
