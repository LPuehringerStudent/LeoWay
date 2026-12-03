package at.leoway.api.motis;

import at.leoway.api.stops.LinzAgStops;
import at.leoway.api.stops.StopFinder.Stop;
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

/** Stops only. Native ids are preserved; legacy ids are translated in memory, not migrated in the database. */
@ApplicationScoped
public class MotisStops {
    @Inject MotisClient client;
    @Inject LinzAgStops linz;
    private record Entry(List<Stop> stops, Instant expires) {}
    private final Map<String, Entry> cache = new LinkedHashMap<>();

    synchronized void clearCache() { cache.clear(); }

    public List<Stop> search(String query) throws IOException, InterruptedException {
        String key = query.strip().toLowerCase(java.util.Locale.ROOT);
        synchronized (this) {
            Entry entry = cache.get(key);
            if (entry != null && entry.expires.isAfter(Instant.now())) return entry.stops;
        }
        List<Stop> found;
        if (StopIds.nativeId(query)) {
            JsonNode place = client.get("/api/v6/stop", Map.of("stopId", query)).path("place");
            Stop stop = place(place, "stopId");
            if (stop == null || !stop.id().equals(query)) throw new IOException("Invalid MOTIS stop");
            found = List.of(stop);
        } else if (query.matches("[0-9]+") || StopIds.globalId(query)) {
            String id = resolve(query);
            Stop stop = search(id).getFirst();
            // The Angular editor resolves saved ids by exact equality. Keep that saved id in the response.
            found = List.of(new Stop(query, stop.name(), stop.latitude(), stop.longitude()));
        } else {
            JsonNode response = client.get("/api/v1/geocode", Map.of("text", query, "type", "STOP", "numResults", "10"));
            if (!response.isArray()) throw new IOException("Invalid MOTIS geocode response");
            List<Stop> stops = new ArrayList<>();
            for (JsonNode node : response) {
                if (!"STOP".equals(node.path("type").asText())) continue;
                Stop stop = place(node, "id");
                if (stop != null && stops.stream().noneMatch(s -> s.id().equals(stop.id()))) stops.add(stop);
            }
            found = List.copyOf(stops.stream().limit(10).toList());
        }
        synchronized (this) {
            if (cache.size() >= 2000) cache.remove(cache.keySet().iterator().next());
            cache.put(key, new Entry(found, Instant.now().plus(Duration.ofHours(6))));
        }
        return found;
    }

    /** EFA's gid is the authority for numeric ids; a similar name alone is not enough. */
    public String resolve(String id) throws IOException, InterruptedException {
        if (StopIds.nativeId(id)) return id;
        LinzAgStops.Identity legacy = linz.identity(id);
        String global = legacy.globalId();
        return search(legacy.stop().name()).stream()
                .filter(s -> StopIds.station(s.id()).equals(StopIds.station(global)))
                .map(Stop::id).findFirst().orElseThrow(() -> new IOException("Saved stop not found in MOTIS"));
    }

    private static Stop place(JsonNode node, String idField) {
        String id = node.path(idField).asText();
        String name = node.path("name").asText();
        if (!StopIds.nativeId(id) || !id.matches("[0-9A-Za-z:._-]{1,40}") || name.isBlank()) return null;
        Double lat = node.path("lat").isNumber() ? node.path("lat").asDouble() : null;
        Double lon = node.path("lon").isNumber() ? node.path("lon").asDouble() : null;
        if (lat == null || lon == null || !Double.isFinite(lat) || !Double.isFinite(lon)
                || Math.abs(lat) > 90 || Math.abs(lon) > 180) { lat = null; lon = null; }
        return new Stop(id, name, lat, lon);
    }
}
