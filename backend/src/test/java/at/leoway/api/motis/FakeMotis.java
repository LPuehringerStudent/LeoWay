package at.leoway.api.motis;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Local fake using curated fixtures matching MOTIS v2.11.4. No private student data or live network
 * calls.
 */
public class FakeMotis implements AutoCloseable {
    public final List<String> queries = new CopyOnWriteArrayList<>();
    public volatile int status = 200;
    public volatile boolean broken;
    public volatile boolean replayRecording;

    /** Datasets with year that MOTIS has loaded; other stop ids answer 400 like the real server. */
    public volatile java.util.Set<String> loaded = java.util.Set.of("linzag-2026");

    private final HttpServer server;

    public FakeMotis(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext(
                "/api/",
                exchange -> {
                    queries.add(exchange.getRequestURI().toString());
                    String path = exchange.getRequestURI().getPath();
                    String body =
                            broken
                                    ? "{}"
                                    : walks(path, exchange.getRequestURI().getQuery()) != null
                                            ? walks(path, exchange.getRequestURI().getQuery())
                                            : replayRecording
                                                    ? recorded(
                                                            path,
                                                            exchange.getRequestURI().getQuery())
                                                    : switch (path) {
                                                        case "/api/v6/plan" -> fixture("plan.json");
                                                        case "/api/v1/geocode" ->
                                                                exchange.getRequestURI()
                                                                                .getRawQuery()
                                                                                .contains(
                                                                                        "Hauptbahnhof")
                                                                        ? fixture("geocode.json")
                                                                                .replace(
                                                                                        "41086",
                                                                                        "41084")
                                                                                .replace(
                                                                                        "Leonding,"
                                                                                            + " Meixnerkreuzung",
                                                                                        "Linz Hauptbahnhof")
                                                                        : fixture("geocode.json");
                                                        case "/api/v6/stop" ->
                                                                stop(
                                                                        exchange.getRequestURI()
                                                                                .getQuery());
                                                        default -> "{}";
                                                    };
                    if (body == null) {
                        exchange.sendResponseHeaders(400, -1);
                        exchange.close();
                        return;
                    }
                    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status, bytes.length);
                    try (var out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                });
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static String recorded(String path, String query) throws IOException {
        return switch (path) {
            case "/api/v1/geocode" ->
                    fixture(
                            query.contains("Hauptbahnhof")
                                    ? "recorded/geocode-hauptbahnhof.json"
                                    : "recorded/geocode-limesstrasse.json");
            // Only these two stops were recorded; any other id is unknown (400), like on the real
            // server.
            case "/api/v6/stop" ->
                    query.endsWith("=ooe-2026_Pat:44:41164")
                            ? fixture("recorded/stop-hauptbahnhof.json")
                            : query.endsWith("=linzag-2026_at:44:41084:0:0")
                                    ? fixture("recorded/stop-limesstrasse.json")
                                    : null;
            // Only the first page was recorded. Model an empty later page.
            case "/api/v6/plan" ->
                    query.contains("pageCursor=")
                            ? "{\"itineraries\":[]}"
                            : fixture("recorded/plan-hbf-limesstrasse-arrive-0755.json");
            default -> "{}";
        };
    }

    /**
     * Addresses and walks (#126, #127), recorded on our server on 2026-12-07; the same in both
     * modes.
     */
    private static String walks(String path, String query) throws IOException {
        return switch (path) {
            case "/api/v1/geocode" ->
                    query.contains("type=ADDRESS")
                            ? fixture("recorded/geocode-address-limesstrasse-12.json")
                            : null;
            case "/api/v6/one-to-all" -> fixture("recorded/one-to-all-school-walk.json");
            case "/api/v1/one-to-many" -> fixture("recorded/one-to-many-limesstrasse-school.json");
            default -> null;
        };
    }

    /** A stop of a loaded dataset, named after its station; null (400) for other datasets. */
    private String stop(String query) {
        String id = query.substring(query.indexOf('=') + 1);
        if (!loaded.contains(id.substring(0, Math.max(0, id.indexOf('_'))))) {
            return null;
        }
        String name =
                id.contains("41086")
                        ? "Meixnerkreuzung"
                        : id.contains("41084") ? "Limesstraße" : "Stop " + id;
        return "{\"place\":{\"stopId\":\""
                + id
                + "\",\"name\":\""
                + name
                + "\",\"lat\":48.262799,\"lon\":14.258649}}";
    }

    public static String fixture(String file) throws IOException {
        try (var in = FakeMotis.class.getResourceAsStream("/motis/" + file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
