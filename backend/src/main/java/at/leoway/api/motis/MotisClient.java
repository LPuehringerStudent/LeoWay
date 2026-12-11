package at.leoway.api.motis;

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
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Calls only our configured MOTIS server. Query values and response bodies are never logged. */
@ApplicationScoped
public class MotisClient {
    @ConfigProperty(name = "leoway.motis.base-url", defaultValue = "http://motis:8080")
    String baseUrl;

    @Inject ObjectMapper json;
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public JsonNode get(String path, Map<String, String> parameters)
            throws IOException, InterruptedException {
        String query =
                parameters.entrySet().stream()
                        .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                        .collect(Collectors.joining("&"));
        HttpRequest request =
                HttpRequest.newBuilder(URI.create(baseUrl + path + "?" + query))
                        .timeout(Duration.ofSeconds(8))
                        .header("User-Agent", "LeoWay-school-project")
                        .GET()
                        .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 400) {
            throw new BadRequest();
        }
        if (response.statusCode() != 200) {
            throw new IOException("MOTIS HTTP " + response.statusCode());
        }
        try {
            JsonNode result = json.readTree(response.body());
            if (result == null) {
                throw new IOException("Empty MOTIS response");
            }
            return result;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IOException("Invalid MOTIS response");
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /**
     * MOTIS answers 400 for ids it doesn't know, e.g. a stop of a timetable year that isn't loaded.
     */
    public static class BadRequest extends IOException {
        public BadRequest() {
            super("MOTIS HTTP 400");
        }
    }
}
