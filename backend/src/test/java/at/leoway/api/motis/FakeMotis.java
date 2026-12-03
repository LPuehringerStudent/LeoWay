package at.leoway.api.motis;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Local fake using curated fixtures matching MOTIS v2.11.4. No private student data or live network calls. */
public class FakeMotis implements AutoCloseable {
    public final List<String> queries = new CopyOnWriteArrayList<>();
    public volatile int status = 200;
    public volatile boolean broken;
    public volatile boolean replayRecording;
    private final HttpServer server;

    public FakeMotis(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/api/", exchange -> {
            queries.add(exchange.getRequestURI().toString());
            String path = exchange.getRequestURI().getPath();
            String body = broken ? "{}" : replayRecording ? recorded(path, exchange.getRequestURI().getQuery()) : switch (path) {
                case "/api/v6/plan" -> fixture("plan.json");
                case "/api/v1/geocode" -> exchange.getRequestURI().getRawQuery().contains("Hauptbahnhof")
                        ? fixture("geocode.json").replace("41086", "41084").replace("Leonding, Meixnerkreuzung", "Linz Hauptbahnhof")
                        : fixture("geocode.json");
                case "/api/v6/stop" -> "{\"place\":{\"stopId\":\"linzag-2026_at:44:41086:0:1\",\"name\":\"Meixnerkreuzung\",\"lat\":48.262799,\"lon\":14.258649}}";
                default -> "{}";
            };
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
    }
    public String baseUrl() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    private static String recorded(String path, String query) throws IOException {
        return switch (path) {
            case "/api/v1/geocode" -> fixture(query.contains("Hauptbahnhof")
                    ? "recorded/geocode-hauptbahnhof.json" : "recorded/geocode-limesstrasse.json");
            case "/api/v6/stop" -> fixture(query.contains("ooe-2026_Pat:44:41164")
                    ? "recorded/stop-hauptbahnhof.json" : "recorded/stop-limesstrasse.json");
            // Only the first page was recorded. Model an empty later page.
            case "/api/v6/plan" -> query.contains("pageCursor=") ? "{\"itineraries\":[]}"
                    : fixture("recorded/plan-hbf-limesstrasse-arrive-0755.json");
            default -> "{}";
        };
    }
    public static String fixture(String file) throws IOException {
        try (var in = FakeMotis.class.getResourceAsStream("/motis/" + file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
    @Override public void close() { server.stop(0); }
}
