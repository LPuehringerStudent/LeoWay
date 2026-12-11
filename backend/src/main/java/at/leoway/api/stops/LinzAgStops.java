package at.leoway.api.stops;

import at.leoway.api.motis.StopIds;
import at.leoway.api.stops.StopFinder.Busy;
import at.leoway.api.stops.StopFinder.Stop;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Stop search for the route editor (F02), using the Linz AG stop finder (EFA {@code
 * XML_STOPFINDER_REQUEST}) as tested in the trip request spike (#56, linz-ag-spike/trip.mjs). Only
 * stops are asked for and returned, never addresses or places (L02).
 *
 * <p>Linz AG publishes no rate limit, and the recorder already uses one request every 15 s on the
 * same server. Results are cached, and requests that aren't cached are spaced at least {@code
 * min-gap} apart across all students.
 */
@ApplicationScoped
public class LinzAgStops {
    static final int MAX_RESULTS = 10;
    static final int MAX_CACHED_QUERIES = 2_000;

    /** Same server as the departure monitor (LinzAgAdapter). */
    @ConfigProperty(
            name = "leoway.feeds.linz-ag.base-url",
            defaultValue = "https://www.linzag.at/static")
    String baseUrl;

    @ConfigProperty(name = "leoway.stops.cache-ttl", defaultValue = "P1D")
    Duration cacheTtl;

    @ConfigProperty(name = "leoway.stops.min-gap", defaultValue = "2s")
    Duration minGap;

    @Inject ObjectMapper json;

    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private record Entry(List<Stop> stops, Instant expires) {}

    /** Insertion order, so the oldest query is dropped first when the cache is full. */
    private final Map<String, Entry> cache = new LinkedHashMap<>();

    public record Identity(Stop stop, String globalId) {}

    private final Map<String, Identity> identities = new LinkedHashMap<>();
    private Instant nextRequest = Instant.EPOCH;
    private Clock clock = Clock.systemUTC();

    /** For tests. A method, because tests reach the bean through a client proxy. */
    void useClock(Clock c) {
        clock = c;
    }

    /** For tests. */
    synchronized void clearCache() {
        cache.clear();
        identities.clear();
        nextRequest = Instant.EPOCH;
    }

    /** Normalised so "Meixnerkreuzung " and "meixnerkreuzung" share one cache entry. */
    static String key(String query) {
        return query.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public List<Stop> search(String query) throws IOException, InterruptedException {
        String key = key(query);
        synchronized (this) {
            Instant now = clock.instant();
            Entry hit = cache.get(key);
            if (hit != null && hit.expires.isAfter(now)) {
                return hit.stops;
            }
            if (now.isBefore(nextRequest)) {
                throw new Busy(Duration.between(now, nextRequest));
            }
            nextRequest = now.plus(minGap);
        }
        JsonNode body = json.readTree(request(StopIds.global(key)));
        remember(body);
        List<Stop> stops = parse(body);
        if (StopIds.globalId(query)) {
            String station = StopIds.station(query);
            Map<String, Identity> known;
            synchronized (this) {
                known = Map.copyOf(identities);
            }
            stops =
                    stops.stream()
                            .filter(s -> {
                                Identity identity = known.get(s.id());
                                return identity != null
                                        && StopIds.station(identity.globalId()).equals(station);
                            })
                            .map(s -> new Stop(query, s.name(), s.latitude(), s.longitude()))
                            .toList();
        }
        synchronized (this) {
            cache.remove(key);
            if (cache.size() >= MAX_CACHED_QUERIES) {
                cache.remove(cache.keySet().iterator().next());
            }
            cache.put(key, new Entry(stops, clock.instant().plus(cacheTtl)));
        }
        return stops;
    }

    /**
     * Resolve old numeric saved ids once, using EFA's explicit gid, never guessing from a stop
     * name.
     */
    public Identity identity(String id) throws IOException, InterruptedException {
        synchronized (this) {
            Identity known = identities.get(id);
            if (known != null) {
                return known;
            }
        }
        try {
            search(id);
        } catch (Busy busy) {
            Thread.sleep(Math.min(2000, Math.max(1, busy.retryAfter.toMillis())));
            search(id);
        }
        synchronized (this) {
            Identity result = identities.get(id);
            if (result == null) {
                throw new IOException("No global id for legacy stop");
            }
            return result;
        }
    }

    private synchronized void remember(JsonNode body) {
        JsonNode points = body.path("stopFinder").path("points");
        if (points.has("point")) {
            points = points.path("point");
        }
        List<JsonNode> nodes = new ArrayList<>();
        if (points.isArray()) {
            points.forEach(nodes::add);
        } else if (points.isObject()) {
            nodes.add(points);
        }
        for (JsonNode node : nodes) {
            if (!"stop".equals(node.path("anyType").asText())) {
                continue;
            }
            String gid = node.path("ref").path("gid").asText();
            if (!gid.startsWith("at:")) {
                continue;
            }
            Stop stop = stop(node);
            identities.put(stop.id(), new Identity(stop, gid));
            identities.put(gid, new Identity(stop, gid));
            while (identities.size() > MAX_CACHED_QUERIES * 2) {
                identities.remove(identities.keySet().iterator().next());
            }
        }
    }

    String request(String query) throws IOException, InterruptedException {
        // anyObjFilter_sf=2: stops only, so addresses and points of interest never come back (L02)
        String params =
                "outputFormat=JSON&coordOutputFormat=WGS84%5BDD.DDDDD%5D&locationServerActive=1&stateless=1&type_sf=any&anyObjFilter_sf=2"
                    + "&name_sf="
                        + URLEncoder.encode(query, StandardCharsets.UTF_8);
        HttpRequest req =
                HttpRequest.newBuilder(URI.create(baseUrl + "/XML_STOPFINDER_REQUEST?" + params))
                        .timeout(Duration.ofSeconds(10))
                        .header("User-Agent", "LeoWay-school-project")
                        .GET()
                        .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) {
            throw new IOException("Linz AG stop finder returned HTTP " + res.statusCode());
        }
        return res.body();
    }

    /**
     * Best matches first. EFA returns one match as {@code points.point} (an object) and several as
     * an array.
     */
    static List<Stop> parse(JsonNode body) {
        JsonNode points = body.path("stopFinder").path("points");
        if (points.has("point")) {
            points = points.path("point");
        }
        List<JsonNode> list = new ArrayList<>();
        if (points.isArray()) {
            points.forEach(list::add);
        } else if (points.isObject()) {
            list.add(points);
        }

        return list.stream()
                .filter(p -> "stop".equals(p.path("anyType").asText()))
                .filter(p -> !p.path("ref").path("id").asText().isBlank())
                .sorted(
                        Comparator.comparingInt((JsonNode p) -> p.path("quality").asInt())
                                .reversed())
                .map(LinzAgStops::stop)
                .distinct()
                .limit(MAX_RESULTS)
                .toList();
    }

    private static Stop stop(JsonNode p) {
        Double latitude = null;
        Double longitude = null;
        String[] coords = p.path("ref").path("coords").asText().split(",");
        if (coords.length == 2) {
            try {
                double lon = Double.parseDouble(coords[0]);
                double lat = Double.parseDouble(coords[1]);
                if (Double.isFinite(lat)
                        && Double.isFinite(lon)
                        && Math.abs(lat) <= 90
                        && Math.abs(lon) <= 180) {
                    latitude = lat;
                    longitude = lon;
                }
            } catch (NumberFormatException ignored) {
                /* A stop can still be selected without a map position. */
            }
        }
        return new Stop(
                p.path("ref").path("id").asText(), p.path("name").asText(), latitude, longitude);
    }
}
