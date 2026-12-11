package at.leoway.api.stops;

import at.leoway.api.motis.MotisStops;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Public stop-search contract, independent of the upstream planner. */
@ApplicationScoped
public class StopFinder {
    public record Stop(String id, String name, Double latitude, Double longitude) {}

    public static class Busy extends RuntimeException {
        public final Duration retryAfter;

        Busy(Duration retryAfter) {
            super("stop finder busy");
            this.retryAfter = retryAfter;
        }
    }

    @Inject LinzAgStops linz;
    @Inject MotisStops motis;

    @ConfigProperty(name = "leoway.trips.source", defaultValue = "linz-ag")
    String source;

    public List<Stop> search(String query) throws IOException, InterruptedException {
        if ("motis".equals(source)) {
            try {
                return motis.search(query);
            } catch (IOException | RuntimeException unavailable) {
                /* Linz AG remains the backup. */
            }
        }
        return linz.search(query);
    }

    void clearCache() {
        linz.clearCache();
    }
}
