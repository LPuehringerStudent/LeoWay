package at.leoway.api.motis;

import at.leoway.api.leaveby.LeaveBy;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The path of a typical morning trip between two stops, for the route map (#141): every leg with
 * its line and the shape MOTIS returns ({@code legGeometry}, an encoded polyline). Stop to stop
 * only, so no home address is involved (L02). The trip is the one that arrives by {@link
 * #ARRIVE_BY} on the next weekday, so all students with the same stops share one cached answer per
 * day.
 */
@ApplicationScoped
public class MotisShapes {
    static final LocalTime ARRIVE_BY = LocalTime.of(7, 55);
    private static final Duration TTL = Duration.ofHours(6);
    private static final int MAX_CACHED = 500;

    /** More points than any leg in Upper Austria needs; protects the map from a broken answer. */
    static final int MAX_POINTS = 5000;

    public record Place(String name, double latitude, double longitude) {}

    /**
     * @param points [latitude, longitude] pairs along the leg
     */
    public record Leg(
            String mode,
            String line,
            Place from,
            Place to,
            Instant departure,
            Instant arrival,
            List<double[]> points) {
        public boolean walking() {
            return "WALK".equals(mode);
        }
    }

    private record Key(String from, String to, LocalDate day) {}

    private record Entry(List<Leg> legs, Instant expires) {}

    @Inject MotisClient client;
    @Inject MotisStops stops;

    private final Map<Key, Entry> cache = new LinkedHashMap<>();
    private Clock clock = Clock.systemUTC();

    synchronized void clearCache() {
        cache.clear();
    }

    void useClock(Clock value) {
        clock = value;
    }

    /**
     * Legs of the trip, empty if MOTIS finds none; IOException if MOTIS can't be reached or answers
     * nonsense.
     */
    public List<Leg> trip(String from, String to) throws IOException, InterruptedException {
        LocalDate day = schoolDay(clock.instant());
        Key key = new Key(from, to, day);
        synchronized (this) {
            Entry hit = cache.get(key);
            if (hit != null && hit.expires.isAfter(clock.instant())) {
                return hit.legs;
            }
        }
        List<String> fromIds = stops.natives(stops.resolve(from), day);
        List<String> toIds = stops.natives(stops.resolve(to), day);
        Instant arriveBy = day.atTime(ARRIVE_BY).atZone(LeaveBy.VIENNA).toInstant();
        List<Leg> legs = List.of();
        for (String fromId : fromIds) {
            for (String toId : toIds) {
                if (!year(fromId).equals(year(toId))) {
                    continue;
                }
                legs =
                        parse(
                                client.get(
                                        "/api/v6/plan",
                                        Map.of(
                                                "fromPlace",
                                                fromId,
                                                "toPlace",
                                                toId,
                                                "time",
                                                arriveBy.toString(),
                                                "arriveBy",
                                                "true",
                                                "numItineraries",
                                                "4",
                                                "detailedLegs",
                                                "true",
                                                "useRoutedTransfers",
                                                "true")),
                                arriveBy);
                if (!legs.isEmpty()) {
                    break;
                }
            }
            if (!legs.isEmpty()) {
                break;
            }
        }
        synchronized (this) {
            if (cache.size() >= MAX_CACHED) {
                cache.remove(cache.keySet().iterator().next());
            }
            cache.put(key, new Entry(legs, clock.instant().plus(TTL)));
        }
        return legs;
    }

    /** Today if it is a weekday before {@link #ARRIVE_BY}, otherwise the next weekday. */
    static LocalDate schoolDay(Instant now) {
        var local = now.atZone(LeaveBy.VIENNA);
        LocalDate day =
                local.toLocalTime().isBefore(ARRIVE_BY)
                        ? local.toLocalDate()
                        : local.toLocalDate().plusDays(1);
        while (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY) {
            day = day.plusDays(1);
        }
        return day;
    }

    private static String year(String nativeId) {
        return nativeId.substring(nativeId.indexOf('-') + 1, nativeId.indexOf('_'));
    }

    /** Latest departure that arrives in time. When departures tie, prefer the earlier arrival. */
    static List<Leg> parse(JsonNode body, Instant arriveBy) throws IOException {
        if (!body.path("itineraries").isArray()) {
            throw new IOException("Invalid MOTIS plan response");
        }
        List<List<Leg>> candidates = new ArrayList<>();
        for (JsonNode itinerary : body.path("itineraries")) {
            List<Leg> legs = parseLegs(itinerary.path("legs"));
            if (legs.stream().anyMatch(l -> !l.walking())
                    && !legs.getLast().arrival().isAfter(arriveBy)) {
                candidates.add(legs);
            }
        }
        return candidates.stream()
                .max(
                        Comparator.<List<Leg>, Instant>comparing(
                                        legs -> legs.getFirst().departure())
                                .thenComparing(
                                        legs -> legs.getLast().arrival(),
                                        Comparator.reverseOrder()))
                .orElse(List.of());
    }

    private static List<Leg> parseLegs(JsonNode nodes) throws IOException {
        List<Leg> legs = new ArrayList<>();
        for (JsonNode leg : nodes) {
            if (leg.path("cancelled").asBoolean()
                    || leg.path("from").path("cancelled").asBoolean()
                    || leg.path("to").path("cancelled").asBoolean()) {
                return List.of();
            }
            String mode = leg.path("mode").asText();
            if (mode.isBlank()) {
                throw new IOException("Missing MOTIS leg mode");
            }
            String line = leg.path("routeShortName").asText();
            if (line.isBlank() && !"WALK".equals(mode)) {
                line = leg.path("displayName").asText(mode);
            }
            Place from = place(leg.path("from"));
            Place to = place(leg.path("to"));
            if ("WALK".equals(mode) && from.equals(to)) {
                continue;
            }
            List<double[]> points = decode(leg.path("legGeometry"));
            // A partial path would make a straight segment look like a real journey.
            if (points.size() < 2) {
                return List.of();
            }
            legs.add(
                    new Leg(
                            mode,
                            line,
                            from,
                            to,
                            instant(leg, "scheduledStartTime"),
                            instant(leg, "scheduledEndTime"),
                            List.copyOf(points)));
        }
        return List.copyOf(legs);
    }

    /** Google's encoded polyline format with MOTIS's {@code precision} (6 on our server). */
    static List<double[]> decode(JsonNode geometry) throws IOException {
        String encoded = geometry.path("points").asText("");
        int precision = geometry.path("precision").asInt(6);
        if (precision < 1 || precision > 7) {
            throw new IOException("Invalid MOTIS polyline precision");
        }
        double factor = Math.pow(10, precision);
        List<double[]> points = new ArrayList<>();
        int index = 0;
        long lat = 0;
        long lon = 0;
        while (index < encoded.length()) {
            long[] next = new long[2];
            for (int c = 0; c < 2; c++) {
                long result = 0;
                int shift = 0;
                int b;
                do {
                    if (index >= encoded.length() || shift > 35) {
                        throw new IOException("Invalid MOTIS polyline");
                    }
                    b = encoded.charAt(index++) - 63;
                    if (b < 0 || b > 63) {
                        throw new IOException("Invalid MOTIS polyline");
                    }
                    result |= (long) (b & 0x1f) << shift;
                    shift += 5;
                } while (b >= 0x20);
                next[c] = (result & 1) != 0 ? ~(result >> 1) : result >> 1;
            }
            lat += next[0];
            lon += next[1];
            double latitude = lat / factor;
            double longitude = lon / factor;
            if (Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
                throw new IOException("Invalid MOTIS polyline");
            }
            points.add(new double[] {latitude, longitude});
            if (points.size() > MAX_POINTS) {
                throw new IOException("MOTIS polyline too long");
            }
        }
        return points;
    }

    private static Place place(JsonNode node) throws IOException {
        double lat = node.path("lat").asDouble(Double.NaN);
        double lon = node.path("lon").asDouble(Double.NaN);
        if (!(Math.abs(lat) <= 90 && Math.abs(lon) <= 180)) {
            throw new IOException("Invalid MOTIS stop coordinates");
        }
        return new Place(node.path("name").asText(), lat, lon);
    }

    private static Instant instant(JsonNode node, String field) throws IOException {
        try {
            return Instant.parse(node.path(field).asText());
        } catch (java.time.format.DateTimeParseException e) {
            throw new IOException("Invalid MOTIS time");
        }
    }
}
