package at.leoway.api.motis;

import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stops.LinzAgStops;
import at.leoway.api.stops.StopFinder.Stop;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Stops only. Search results carry the canonical id (without the dataset year, see {@link
 * StopIds}), so saved routes keep working when the timetable year changes. Legacy Linz AG ids are
 * translated in memory, not migrated.
 */
@ApplicationScoped
public class MotisStops {
    private static final Duration TTL = Duration.ofHours(6);
    private static final int MAX_CACHED = 2000;

    @Inject MotisClient client;
    @Inject LinzAgStops linz;

    /**
     * Dataset names in MOTIS, as imported by deploy/motis-update.sh; the year is added per trip.
     */
    @ConfigProperty(name = "leoway.motis.datasets", defaultValue = "linzag,ooe,rail")
    List<String> datasets = List.of("linzag", "ooe", "rail");

    private record Entry(List<Stop> stops, Instant expires) {}

    private record Place(Optional<Stop> stop, Instant expires) {}

    private final Map<String, Entry> cache = new LinkedHashMap<>();

    /** Native id to the stop MOTIS knows under it, or empty if MOTIS doesn't know it (HTTP 400). */
    private final Map<String, Place> places = new LinkedHashMap<>();

    private Clock clock = Clock.systemUTC();

    synchronized void clearCache() {
        cache.clear();
        places.clear();
    }

    void useClock(Clock value) {
        clock = value;
    }

    public List<Stop> search(String query) throws IOException, InterruptedException {
        String key = query.strip().toLowerCase(java.util.Locale.ROOT);
        synchronized (this) {
            Entry entry = cache.get(key);
            if (entry != null && entry.expires.isAfter(clock.instant())) {
                return entry.stops;
            }
        }
        List<Stop> found;
        if (StopIds.nativeId(query)
                || StopIds.canonicalId(query)
                || query.matches("[0-9]+")
                || StopIds.globalId(query)) {
            // A saved id: the editor resolves it by exact equality, so the answer keeps the id as
            // asked.
            Stop stop = stop(resolve(query));
            found = List.of(new Stop(query, stop.name(), stop.latitude(), stop.longitude()));
        } else {
            JsonNode response =
                    client.get(
                            "/api/v1/geocode",
                            Map.of("text", query, "type", "STOP", "numResults", "10"));
            if (!response.isArray()) {
                throw new IOException("Invalid MOTIS geocode response");
            }
            List<Stop> stops = new ArrayList<>();
            for (JsonNode node : response) {
                if (!"STOP".equals(node.path("type").asText())) {
                    continue;
                }
                Stop stop = place(node, "id");
                if (stop == null) {
                    continue;
                }
                // Around the timetable change both years are loaded: one result per stop.
                Stop canonical =
                        new Stop(
                                StopIds.canonical(stop.id()),
                                stop.name(),
                                stop.latitude(),
                                stop.longitude());
                if (stops.stream().noneMatch(s -> s.id().equals(canonical.id()))) {
                    stops.add(canonical);
                }
            }
            found = List.copyOf(stops.stream().limit(10).toList());
        }
        synchronized (this) {
            if (cache.size() >= MAX_CACHED) {
                cache.remove(cache.keySet().iterator().next());
            }
            cache.put(key, new Entry(found, clock.instant().plus(TTL)));
        }
        return found;
    }

    /**
     * The canonical id for any saved stop id: native ids lose their prefix; numeric Linz AG ids are
     * matched by EFA's global id, which is the authority (a similar name alone is not enough).
     */
    public String resolve(String id) throws IOException, InterruptedException {
        if (StopIds.nativeId(id)) {
            return StopIds.canonical(id);
        }
        if (StopIds.canonicalId(id) && anyNative(id).isPresent()) {
            return id;
        }
        LinzAgStops.Identity legacy = linz.identity(id);
        String global = legacy.globalId();
        return search(legacy.stop().name()).stream()
                .filter(s -> StopIds.station(s.id()).equals(StopIds.station(global)))
                .map(Stop::id)
                .findFirst()
                .orElseThrow(() -> new IOException("Saved stop not found in MOTIS"));
    }

    /**
     * MOTIS ids for {@code canonical} on {@code day}, one per timetable year that has the stop,
     * best year first ({@link StopIds#years}). Empty if MOTIS has none.
     */
    public List<String> natives(String canonical, java.time.LocalDate day)
            throws IOException, InterruptedException {
        List<String> result = new ArrayList<>();
        for (int year : StopIds.years(day)) {
            for (String name : datasets) {
                String id = StopIds.nativeFor(canonical, name, year);
                if (lookup(id).isPresent()) {
                    result.add(id);
                    break;
                }
            }
        }
        return result;
    }

    private Stop stop(String canonical) throws IOException, InterruptedException {
        return anyNative(canonical).orElseThrow(() -> new IOException("Stop not found in MOTIS"));
    }

    private Optional<Stop> anyNative(String canonical) throws IOException, InterruptedException {
        for (String id : natives(canonical, clock.instant().atZone(LeaveBy.VIENNA).toLocalDate())) {
            Optional<Stop> stop = lookup(id);
            if (stop.isPresent()) {
                return stop;
            }
        }
        return Optional.empty();
    }

    private Optional<Stop> lookup(String nativeId) throws IOException, InterruptedException {
        synchronized (this) {
            Place hit = places.get(nativeId);
            if (hit != null && hit.expires.isAfter(clock.instant())) {
                return hit.stop;
            }
        }
        Optional<Stop> stop;
        try {
            Stop found =
                    place(
                            client.get("/api/v6/stop", Map.of("stopId", nativeId)).path("place"),
                            "stopId");
            // A broken answer is an outage, not "unknown stop", so it isn't cached.
            if (found == null || !found.id().equals(nativeId)) {
                throw new IOException("Invalid MOTIS stop");
            }
            stop = Optional.of(found);
        } catch (MotisClient.BadRequest unknown) {
            stop = Optional.empty();
        }
        synchronized (this) {
            if (places.size() >= MAX_CACHED) {
                places.remove(places.keySet().iterator().next());
            }
            places.put(nativeId, new Place(stop, clock.instant().plus(TTL)));
        }
        return stop;
    }

    private static Stop place(JsonNode node, String idField) {
        String id = node.path(idField).asText();
        String name = node.path("name").asText();
        if (!StopIds.nativeId(id) || !id.matches("[0-9A-Za-z:._-]{1,40}") || name.isBlank()) {
            return null;
        }
        Double lat = node.path("lat").isNumber() ? node.path("lat").asDouble() : null;
        Double lon = node.path("lon").isNumber() ? node.path("lon").asDouble() : null;
        if (lat == null
                || lon == null
                || !Double.isFinite(lat)
                || !Double.isFinite(lon)
                || Math.abs(lat) > 90
                || Math.abs(lon) > 180) {
            lat = null;
            lon = null;
        }
        return new Stop(id, name, lat, lon);
    }
}
