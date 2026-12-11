package at.leoway.api.motis;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.leaveby.Connection;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stops.LinzAgStops;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * MOTIS and EFA trip ids differ. Only an unambiguous line, stop, platform and planned-time match is
 * live.
 */
@ApplicationScoped
public class MotisDelays {
    @Inject LinzAgStops linz;
    private Clock clock = Clock.systemUTC();

    void useClock(Clock value) {
        clock = value;
    }

    public List<Connection> apply(List<MotisTrips.Journey> journeys) {
        if (journeys.isEmpty()) {
            return List.of();
        }
        Instant now = clock.instant();
        List<String> lines =
                journeys.stream()
                        .flatMap(j -> j.rides().stream())
                        .map(MotisTrips.Ride::line)
                        .distinct()
                        .toList();
        List<DelayRecord> rows =
                DelayRecord.<DelayRecord>find(
                                "source = ?1 and line in ?2 and collectedAt >= ?3 and collectedAt"
                                        + " <= ?4 order by collectedAt desc",
                                "linz-ag",
                                lines,
                                now.minus(Duration.ofMinutes(5)),
                                now)
                        .list();
        Map<String, String> aliases = new HashMap<>();
        for (DelayRecord row : rows) {
            if (aliases.containsKey(row.stopId)) {
                continue;
            }
            if (StopIds.globalId(row.stopId)) {
                aliases.put(row.stopId, StopIds.station(row.stopId));
            } else {
                try {
                    aliases.put(row.stopId, StopIds.station(linz.identity(row.stopId).globalId()));
                } catch (IOException | RuntimeException e) {
                    aliases.put(row.stopId, "");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    aliases.put(row.stopId, "");
                }
            }
        }
        List<Connection> result = new ArrayList<>();
        for (MotisTrips.Journey journey : journeys) {
            List<MotisTrips.Ride> rides = journey.rides();
            List<DelayRecord> departures = new ArrayList<>();
            List<DelayRecord> arrivals = new ArrayList<>();
            boolean usable = true;
            for (int i = 0; i < rides.size(); i++) {
                MotisTrips.Ride ride = rides.get(i);
                departures.add(
                        match(
                                rows,
                                aliases,
                                ride.line(),
                                ride.from(),
                                ride.fromPlatform(),
                                ride.departure()));
                arrivals.add(
                        match(
                                rows,
                                aliases,
                                ride.line(),
                                ride.to(),
                                ride.toPlatform(),
                                ride.arrival()));
                if (cancelled(departures.get(i)) || cancelled(arrivals.get(i))) {
                    usable = false;
                }
                if (i > 0) {
                    // Preserve scheduled transfer walking time; a delay on one ride does not delay
                    // the next ride.
                    long available =
                            Duration.between(rides.get(i - 1).arrival(), ride.departure())
                                            .toSeconds()
                                    - ride.transferWalkSeconds();
                    long previousDelay = minutes(arrivals.get(i - 1)) * 60L;
                    long nextDelay = minutes(departures.get(i)) * 60L;
                    if (previousDelay > available + nextDelay) {
                        usable = false;
                    }
                }
            }
            if (usable) {
                Connection c = journey.connection();
                result.add(
                        new Connection(
                                c.line(),
                                c.tripId(),
                                c.serviceDate(),
                                c.plannedDeparture(),
                                c.plannedArrival(),
                                delay(departures.getFirst()),
                                delay(arrivals.getLast())));
            }
        }
        return result;
    }

    static DelayRecord match(
            List<DelayRecord> rows,
            Map<String, String> aliases,
            String line,
            String stop,
            String platform,
            Instant planned) {
        Map<String, DelayRecord> candidates = new HashMap<>();
        for (DelayRecord row : rows) {
            if (!line.equals(row.line)
                    || !StopIds.station(stop).equals(aliases.get(row.stopId))
                    || !planned.atZone(LeaveBy.VIENNA).toLocalDate().equals(row.serviceDate)
                    || !planned.truncatedTo(ChronoUnit.MINUTES)
                            .equals(row.plannedAt.truncatedTo(ChronoUnit.MINUTES))
                    || (!platform.isBlank() && !platform.equals(row.bay))) {
                continue;
            }
            // Rows arrive newest first. Two different trips matching the same point are ambiguous.
            candidates.putIfAbsent(row.tripId, row);
        }
        return candidates.size() == 1 ? candidates.values().iterator().next() : null;
    }

    private static boolean cancelled(DelayRecord row) {
        return row != null
                && row.tripStatus != null
                && row.tripStatus.toUpperCase(java.util.Locale.ROOT).contains("CANCEL");
    }

    private static Integer delay(DelayRecord row) {
        return row == null ? null : row.reportedDelay;
    }

    private static int minutes(DelayRecord row) {
        return delay(row) == null ? 0 : delay(row);
    }
}
