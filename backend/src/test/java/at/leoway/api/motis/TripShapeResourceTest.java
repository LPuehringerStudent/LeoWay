package at.leoway.api.motis;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

import at.leoway.api.security.Roles;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** GET /api/stops/trip-shape with recorded MOTIS answers (#141). */
@QuarkusTest
@TestSecurity(user = "shape-student", roles = Roles.STUDENT)
class TripShapeResourceTest {
    static final String HBF = "Pat:44:41164";
    static final String SCHOOL = "at:44:41084:0:0";
    FakeMotis motis;
    @Inject MotisShapes shapes;
    @Inject MotisStops stops;

    @BeforeEach void setUp() throws Exception {
        motis = new FakeMotis(18768);
        motis.replayRecording = true;
        Clock clock = Clock.fixed(Instant.parse("2026-12-09T06:00:00Z"), ZoneOffset.UTC);
        shapes.useClock(clock);
        stops.useClock(clock);
        shapes.clearCache();
        stops.clearCache();
    }

    @AfterEach void tearDown() {
        motis.close();
        shapes.useClock(Clock.systemUTC());
        stops.useClock(Clock.systemUTC());
    }

    @Test void showsTheLinesAndTheirPath() {
        given().queryParam("from", HBF).queryParam("to", SCHOOL)
                .when().get("/api/stops/trip-shape")
                .then().statusCode(200)
                .body("legs.size()", greaterThan(0))
                .body("legs.findAll { !it.walking }.line", everyItem(not(emptyString())))
                .body("legs.findAll { !it.walking }[0].points.size()", greaterThan(2))
                .body("legs[0].departure", startsWith("2026-12-09T07:"));
        assertTrue(motis.queries.stream().anyMatch(q -> q.startsWith("/api/v6/plan")
                && q.contains("arriveBy=true") && q.contains("2026-12-09T06%3A55") || q.contains("2026-12-09T06:55")));
    }

    @Test void oneAnswerPerStopsAndDay() {
        for (int i = 0; i < 3; i++) {
            given().queryParam("from", HBF).queryParam("to", SCHOOL).when().get("/api/stops/trip-shape").then().statusCode(200);
        }
        assertEquals(1, motis.queries.stream().filter(q -> q.startsWith("/api/v6/plan")).count());
    }

    @Test void motisDownIs503() {
        motis.status = 503;
        given().queryParam("from", HBF).queryParam("to", SCHOOL)
                .when().get("/api/stops/trip-shape").then().statusCode(503);
    }

    @Test void stopsAreRequired() {
        given().queryParam("from", HBF).when().get("/api/stops/trip-shape")
                .then().statusCode(400).body("errors", not(empty()));
        given().queryParam("from", "x".repeat(61)).queryParam("to", SCHOOL).when().get("/api/stops/trip-shape")
                .then().statusCode(400);
    }

    @Test @TestSecurity(user = "nobody") void needsStudentRole() {
        given().queryParam("from", HBF).queryParam("to", SCHOOL)
                .when().get("/api/stops/trip-shape").then().statusCode(403);
    }
}
