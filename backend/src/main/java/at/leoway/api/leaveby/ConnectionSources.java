package at.leoway.api.leaveby;

import at.leoway.api.motis.MotisTrips;
import at.leoway.api.motis.StopIds;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** One injection point for Home and background alerts; source selection is a runtime setting. */
@ApplicationScoped
public class ConnectionSources implements ConnectionSource {
    @Inject LinzAgTrips linz;
    @Inject MotisTrips motis;

    @ConfigProperty(name = "leoway.trips.source", defaultValue = "linz-ag")
    String source;

    @PostConstruct
    void validate() {
        if (!List.of("motis", "linz-ag").contains(source)) {
            throw new IllegalArgumentException("leoway.trips.source must be motis or linz-ag");
        }
    }

    @Override
    public List<Connection> arrivingBy(String from, String to, Instant by) {
        return get(from, to, by, false);
    }

    @Override
    public List<Connection> arrivingByInBackground(String from, String to, Instant by) {
        return get(from, to, by, true);
    }

    /**
     * The way home (#119): MOTIS plans by departure too; Linz AG is the backup like for leave-by.
     */
    @Override
    public List<Connection> departingAfter(String from, String to, Instant after) {
        if ("motis".equals(source)) {
            try {
                return motis.departingAfter(from, to, after);
            } catch (Unavailable unavailable) {
                if (Thread.currentThread().isInterrupted()) {
                    throw unavailable;
                }
            }
        }
        return linz.departingAfter(StopIds.global(from), StopIds.global(to), after);
    }

    private List<Connection> get(String from, String to, Instant by, boolean background) {
        if ("motis".equals(source)) {
            try {
                return motis.arrivingBy(from, to, by);
            } catch (Unavailable unavailable) {
                if (Thread.currentThread().isInterrupted()) {
                    throw unavailable;
                }
                // A valid empty MOTIS answer is not an outage; only a failed request reaches the
                // backup.
            }
        }
        return background
                ? linz.arrivingByInBackground(StopIds.global(from), StopIds.global(to), by)
                : linz.arrivingBy(StopIds.global(from), StopIds.global(to), by);
    }
}
