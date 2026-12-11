package at.leoway.api.motis;

import at.leoway.api.leaveby.Connection;
import at.leoway.api.leaveby.ConnectionSource;
import at.leoway.api.leaveby.LeaveBy;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Timetable journeys from our MOTIS server, with fresh recorder observations attached on every
 * read.
 */
@jakarta.enterprise.inject.Typed(MotisTrips.class)
@ApplicationScoped
public class MotisTrips implements ConnectionSource {
    private static final Set<String> STREET =
            Set.of("WALK", "BIKE", "RENTAL", "CAR", "CAR_PARKING", "CAR_DROPOFF", "ODM", "FLEX");

    public record Ride(
            String line,
            String tripId,
            String from,
            String to,
            String fromPlatform,
            String toPlatform,
            Instant departure,
            Instant arrival,
            long transferWalkSeconds) {}

    public record Journey(Connection connection, List<Ride> rides) {}

    /**
     * {@code arrive}: arrive by {@code time} (leave-by); otherwise depart at or after it (way home,
     * #119).
     */
    private record Key(String from, String to, Instant time, boolean arrive) {}

    private record Entry(List<Journey> journeys, Instant expires) {}

    @Inject MotisClient client;
    @Inject MotisStops stops;
    @Inject MotisDelays delays;
    private final Map<Key, Entry> cache = new LinkedHashMap<>();
    private java.time.Clock clock = java.time.Clock.systemUTC();

    synchronized void clearCache() {
        cache.clear();
    }

    void useClock(java.time.Clock value) {
        clock = value;
    }

    @Override
    public List<Connection> arrivingBy(String from, String to, Instant arriveBy) {
        return get(
                new Key(
                        from,
                        to,
                        arriveBy.truncatedTo(java.time.temporal.ChronoUnit.MINUTES),
                        true));
    }

    @Override
    public List<Connection> departingAfter(String from, String to, Instant departAfter) {
        return get(
                new Key(
                        from,
                        to,
                        departAfter.truncatedTo(java.time.temporal.ChronoUnit.MINUTES),
                        false));
    }

    private List<Connection> get(Key key) {
        Entry entry;
        synchronized (this) {
            entry = cache.get(key);
        }
        if (entry == null || !entry.expires.isAfter(clock.instant())) {
            try {
                entry = new Entry(load(key), clock.instant().plus(Duration.ofMinutes(2)));
                synchronized (this) {
                    if (cache.size() >= 2000) {
                        cache.remove(cache.keySet().iterator().next());
                    }
                    cache.put(key, entry);
                }
            } catch (IOException | RuntimeException e) {
                // A short outage can use the recently loaded timetable, with current recorder
                // delays below.
                if (entry == null
                        || !entry.expires.plus(Duration.ofMinutes(5)).isAfter(clock.instant())) {
                    throw new Unavailable("MOTIS journeys unavailable", null);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Unavailable("MOTIS request interrupted", null);
            }
        }
        return delays.apply(entry.journeys);
    }

    /**
     * Plans in the timetable year that fits the day best and, if that year finds nothing, in the
     * other loaded year (around the timetable change in December both are loaded). Saved ids carry
     * no year, see {@link StopIds}.
     */
    private List<Journey> load(Key key) throws IOException, InterruptedException {
        java.time.LocalDate day = key.time.atZone(LeaveBy.VIENNA).toLocalDate();
        List<String> from = stops.natives(stops.resolve(key.from), day);
        List<String> to = stops.natives(stops.resolve(key.to), day);
        int years = Math.min(from.size(), to.size());
        if (years == 0) {
            throw new IOException("Stop not in the loaded MOTIS data");
        }
        List<Journey> found = List.of();
        for (int i = 0; i < years && found.isEmpty(); i++) {
            found = plan(from.get(i), to.get(i), key);
        }
        return found;
    }

    private List<Journey> plan(String from, String to, Key key)
            throws IOException, InterruptedException {
        Map<String, String> parameters =
                new LinkedHashMap<>(
                        Map.of(
                                "fromPlace",
                                from,
                                "toPlace",
                                to,
                                "time",
                                key.time.toString(),
                                "arriveBy",
                                String.valueOf(key.arrive),
                                "numItineraries",
                                "4"));
        JsonNode body = client.get("/api/v6/plan", parameters);
        List<Journey> found = new ArrayList<>(parse(body));
        // Include later journeys too: the calculator must be able to say "late", not just "no
        // connection".
        if (!body.path("nextPageCursor").asText().isBlank()) {
            parameters.put("pageCursor", body.path("nextPageCursor").asText());
            found.addAll(parse(client.get("/api/v6/plan", parameters)));
        }
        return found.stream().distinct().toList();
    }

    static List<Journey> parse(JsonNode body) throws IOException {
        if (!body.path("itineraries").isArray()) {
            throw new IOException("Invalid MOTIS plan response");
        }
        List<Journey> result = new ArrayList<>();
        for (JsonNode itinerary : body.path("itineraries")) {
            List<Ride> rides = new ArrayList<>();
            List<JsonNode> legs = new ArrayList<>();
            itinerary.path("legs").forEach(legs::add);
            if (legs.isEmpty()) {
                throw new IOException("Missing MOTIS legs");
            }
            if (legs.stream()
                    .anyMatch(l ->
                            l.path("cancelled").asBoolean()
                                    || l.path("from").path("cancelled").asBoolean()
                                    || l.path("to").path("cancelled").asBoolean())) {
                continue;
            }
            long transferWalk = 0;
            for (JsonNode leg : legs) {
                String mode = required(leg, "mode");
                if (STREET.contains(mode)) {
                    transferWalk +=
                            Duration.between(
                                            time(leg, "scheduledStartTime"),
                                            time(leg, "scheduledEndTime"))
                                    .toSeconds();
                    continue;
                }
                String line = leg.path("routeShortName").asText();
                if (line.isBlank()) {
                    line = leg.path("displayName").asText(mode);
                }
                rides.add(
                        new Ride(
                                line,
                                required(leg, "tripId"),
                                required(leg.path("from"), "stopId"),
                                required(leg.path("to"), "stopId"),
                                track(leg.path("from")),
                                track(leg.path("to")),
                                time(leg, "scheduledStartTime"),
                                time(leg, "scheduledEndTime"),
                                transferWalk));
                transferWalk = 0;
            }
            if (rides.isEmpty()) {
                continue;
            }
            Instant start = time(legs.getFirst(), "scheduledStartTime");
            Instant end = time(legs.getLast(), "scheduledEndTime");
            Ride first = rides.getFirst();
            Connection connection =
                    new Connection(
                            rides.stream().map(Ride::line).collect(Collectors.joining(" > ")),
                            first.tripId,
                            first.departure.atZone(LeaveBy.VIENNA).toLocalDate(),
                            start,
                            end,
                            null,
                            null);
            result.add(new Journey(connection, List.copyOf(rides)));
        }
        return List.copyOf(result);
    }

    private static String track(JsonNode place) {
        return place.path("scheduledTrack").asText("");
    }

    private static String required(JsonNode node, String field) throws IOException {
        String value = node.path(field).asText();
        if (value.isBlank()) {
            throw new IOException("Missing MOTIS field: " + field);
        }
        return value;
    }

    private static Instant time(JsonNode node, String field) throws IOException {
        try {
            return Instant.parse(required(node, field));
        } catch (java.time.format.DateTimeParseException e) {
            throw new IOException("Invalid MOTIS time");
        }
    }
}
