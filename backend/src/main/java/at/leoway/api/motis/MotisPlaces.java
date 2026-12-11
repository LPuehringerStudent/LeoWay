package at.leoway.api.motis;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Addresses and walks on our MOTIS server's OpenStreetMap data (#126, #127). Addresses and their
 * coordinates are private (L02): nothing here caches, stores or logs them, and error messages never
 * contain them.
 */
@ApplicationScoped
public class MotisPlaces {
    static final int MAX_ADDRESSES = 5;
    static final int MAX_NEARBY = 5;

    /** Walks longer than this are not offered as "nearby" (minutes). */
    static final int MAX_WALK = 20;

    @Inject MotisClient client;
    private Clock clock = Clock.systemUTC();

    void useClock(Clock value) {
        clock = value;
    }

    public record Address(String name, double latitude, double longitude) {}

    public record NearbyStop(
            String id, String name, Double latitude, Double longitude, int walkMinutes) {}

    /** Addresses matching {@code query}, best first; "Limesstraße 12-14, Leonding". */
    public List<Address> addresses(String query) throws IOException, InterruptedException {
        JsonNode response =
                client.get(
                        "/api/v1/geocode",
                        Map.of(
                                "text",
                                query,
                                "type",
                                "ADDRESS",
                                "numResults",
                                String.valueOf(MAX_ADDRESSES)));
        if (!response.isArray()) {
            throw new IOException("Invalid MOTIS geocode response");
        }
        List<Address> result = new ArrayList<>();
        for (JsonNode node : response) {
            if (!"ADDRESS".equals(node.path("type").asText())) {
                continue;
            }
            String name = node.path("name").asText();
            if (name.isBlank() || !node.path("lat").isNumber() || !node.path("lon").isNumber()) {
                continue;
            }
            String town = "";
            for (JsonNode area : node.path("areas")) {
                if (area.path("adminLevel").asDouble() == 8) {
                    town = area.path("name").asText();
                }
            }
            String label = town.isBlank() || name.contains(town) ? name : name + ", " + town;
            Address address =
                    new Address(label, node.path("lat").asDouble(), node.path("lon").asDouble());
            if (result.stream().noneMatch(a -> a.name().equals(label))) {
                result.add(address);
            }
        }
        return List.copyOf(result);
    }

    /**
     * Stops within {@link #MAX_WALK} minutes on foot from a point, nearest first, one per station.
     * Ids are canonical (no dataset year, see {@link StopIds}).
     */
    public List<NearbyStop> nearbyStops(double latitude, double longitude)
            throws IOException, InterruptedException {
        JsonNode response =
                client.get(
                        "/api/v6/one-to-all",
                        Map.of(
                                "one", latitude + "," + longitude,
                                "time", clock.instant().truncatedTo(ChronoUnit.MINUTES).toString(),
                                "maxTravelTime", String.valueOf(MAX_WALK),
                                "maxPreTransitTime", String.valueOf(MAX_WALK * 60),
                                "maxTransfers", "0"));
        if (!response.path("all").isArray()) {
            throw new IOException("Invalid MOTIS one-to-all response");
        }
        Map<String, NearbyStop> byStation = new LinkedHashMap<>();
        for (JsonNode reached : response.path("all")) {
            // k = number of rides; 0 means the stop was reached on foot.
            if (reached.path("k").asInt(-1) != 0 || !reached.path("duration").isNumber()) {
                continue;
            }
            JsonNode place = reached.path("place");
            String id = place.path("stopId").asText();
            String name = place.path("name").asText();
            if (!StopIds.nativeId(id) || name.isBlank()) {
                continue;
            }
            int minutes = reached.path("duration").asInt();
            if (minutes > MAX_WALK) {
                continue;
            }
            Double lat = place.path("lat").isNumber() ? place.path("lat").asDouble() : null;
            Double lon = place.path("lon").isNumber() ? place.path("lon").asDouble() : null;
            NearbyStop stop = new NearbyStop(StopIds.canonical(id), name, lat, lon, minutes);
            byStation.merge(
                    StopIds.station(id) + "|" + name,
                    stop,
                    (a, b) -> b.walkMinutes() < a.walkMinutes() ? b : a);
        }
        return byStation.values().stream()
                .sorted(
                        Comparator.comparingInt(NearbyStop::walkMinutes)
                                .thenComparing(NearbyStop::name))
                .limit(MAX_NEARBY)
                .toList();
    }

    /**
     * Minutes on foot between two points, rounded up; empty if MOTIS finds no walk within an hour.
     */
    public Optional<Integer> walkMinutes(double fromLat, double fromLon, double toLat, double toLon)
            throws IOException, InterruptedException {
        JsonNode response =
                client.get(
                        "/api/v1/one-to-many",
                        Map.of(
                                "one",
                                fromLat + ";" + fromLon,
                                "many",
                                toLat + ";" + toLon,
                                "mode",
                                "WALK",
                                "max",
                                "3600",
                                "maxMatchingDistance",
                                "250",
                                "arriveBy",
                                "false"));
        if (!response.isArray() || response.isEmpty()) {
            throw new IOException("Invalid MOTIS one-to-many response");
        }
        JsonNode duration = response.get(0).path("duration");
        if (!duration.isNumber()) {
            return Optional.empty();
        }
        return Optional.of((int) Math.ceil(duration.asDouble() / 60));
    }
}
