package at.leoway.api.feed;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.FeedStatus.State;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The public departure board on Home: newest state per departure, soonest expected first, no login.
 */
@QuarkusTest
class DeparturesResourceTest {
    private static final String API = "/api/departures";
    private static final Instant NOW = Instant.parse("2026-12-09T06:30:00Z"); // 07:30 in Vienna
    @Inject DeparturesResource resource;
    @Inject FeedStatusStore status;

    @BeforeEach
    void seed() {
        resource.useClock(Clock.fixed(NOW, ZoneOffset.UTC));
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    // 19 at 07:33: first seen on time, then 4 min late. Only the newest row counts.
                    record("a", "19", "60501780", "06:33", 0, null, 600);
                    record("a", "19", "60501780", "06:33", 4, null, 60);
                    // 3 at 07:31, no real-time data: timetable only.
                    record("b", "3", "60501780", "06:31", null, null, 300);
                    // Left already: planned 07:20, 2 min late.
                    record("c", "19", "60501780", "06:20", 2, null, 300);
                    // Cancelled.
                    record("d", "11", "60500120", "06:40", null, "TRIP_CANCELLED", 300);
                    // Same departure under a second trip id (#77): shown once.
                    record("e", "11", "60500120", "06:45", 1, null, 120);
                    record("e2", "11", "60500120", "06:45", 1, null, 60);
                    // Too far ahead.
                    record("f", "3", "60500120", "09:00", 0, null, 60);
                    // Another stop LeoWay doesn't watch.
                    record("g", "3", "60999999", "06:35", 0, null, 60);
                });
    }

    @AfterEach
    void clean() {
        resource.useClock(Clock.systemUTC());
        QuarkusTransaction.requiringNew()
                .run(() -> DelayRecord.delete("tripId like 'departures-test-%'"));
    }

    @Test
    void showsTheNewestStateSoonestFirstWithoutLogin() {
        given().get(API)
                .then()
                .statusCode(200)
                .body("updatedAt", startsWith("2026-12-09T07:30"))
                .body("stops.id", contains("60501780", "60500120"))
                .body("stops[0].name", equalTo("Limesstraße"))
                .body("stops[0].departures.line", contains("3", "19"))
                .body("stops[0].departures[0].delayMinutes", nullValue())
                .body("stops[0].departures[0].expected", startsWith("2026-12-09T07:31"))
                .body("stops[0].departures[1].delayMinutes", equalTo(4))
                .body("stops[0].departures[1].planned", startsWith("2026-12-09T07:33"))
                .body("stops[0].departures[1].expected", startsWith("2026-12-09T07:37"))
                .body("stops[1].name", equalTo("Meixnerkreuzung"))
                .body("stops[1].departures.line", contains("11", "11"))
                .body("stops[1].departures[0].cancelled", equalTo(true))
                .body("stops[1].departures[1].expected", startsWith("2026-12-09T07:46"));
    }

    @Test
    void saysWhetherTheFeedIsLive() {
        status.save(new FeedHealth(LinzAgAdapter.ID, State.OK, NOW.minusSeconds(40), null, null));
        resource.useClock(Clock.fixed(NOW, ZoneOffset.UTC));
        given().get(API).then().statusCode(200).body("live", equalTo(true));

        status.save(new FeedHealth(LinzAgAdapter.ID, State.OK, NOW.minusSeconds(600), null, null));
        resource.useClock(Clock.fixed(NOW, ZoneOffset.UTC));
        given().get(API).then().statusCode(200).body("live", equalTo(false));
    }

    private static void record(
            String id,
            String line,
            String stop,
            String utcTime,
            Integer delay,
            String tripStatus,
            long secondsBefore) {
        DelayRecord row = new DelayRecord();
        row.tripId = "departures-test-" + id;
        row.source = "linz-ag";
        row.line = line;
        row.stopId = stop;
        row.plannedAt = Instant.parse("2026-12-09T" + utcTime + ":00Z");
        row.serviceDate = LocalDate.parse("2026-12-09");
        row.collectedAt = NOW.minusSeconds(secondsBefore);
        row.reportedDelay = delay;
        row.tripStatus = tripStatus;
        row.persist();
    }
}
