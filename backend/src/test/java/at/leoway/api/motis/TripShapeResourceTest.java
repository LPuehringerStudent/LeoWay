package at.leoway.api.motis;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

import at.leoway.api.domain.SavedRoute;
import at.leoway.api.domain.Student;
import at.leoway.api.security.Roles;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(MotisIntegrationTest.Profile.class)
@TestSecurity(user = "shape-student", roles = Roles.STUDENT)
class TripShapeResourceTest {
    private static final String API = "/api/me/routes/";
    private long ownRoute;
    private long otherRoute;
    FakeMotis motis;
    @Inject MotisShapes shapes;
    @Inject MotisStops stops;

    @BeforeEach
    void setUp() throws Exception {
        motis = new FakeMotis(18768);
        motis.replayRecording = true;
        Clock clock = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);
        shapes.useClock(clock);
        stops.useClock(clock);
        shapes.clearCache();
        stops.clearCache();
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    ownRoute = route("shape-student");
                    otherRoute = route("shape-other-student");
                });
    }

    @AfterEach
    void tearDown() {
        motis.close();
        shapes.clearCache();
        stops.clearCache();
        shapes.useClock(Clock.systemUTC());
        stops.useClock(Clock.systemUTC());
        QuarkusTransaction.requiringNew()
                .run(() -> Student.delete("username in ('shape-student', 'shape-other-student')"));
    }

    @Test
    void showsRecordedRidesAndTransferAndCachesTheResult() {
        given().get(API + ownRoute + "/trip-shape")
                .then()
                .statusCode(200)
                .body("legs.mode", contains("TRAM", "WALK", "BUS"))
                .body("legs.line", contains("3", "", "19"))
                .body("legs[0].points.size()", greaterThan(2))
                .body("legs[2].from.name", equalTo("Leonding Meixnerkreuzung"));
        given().get(API + ownRoute + "/trip-shape").then().statusCode(200);
        assertEquals(1, motis.queries.stream().filter(q -> q.startsWith("/api/v6/plan")).count());
        assertTrue(
                motis.queries.stream()
                        .anyMatch(q ->
                                q.startsWith("/api/v6/plan")
                                        && q.contains("arriveBy=true")
                                        && q.contains("2026-12-04T06%3A55")));
    }

    @Test
    void motisOutageReturnsNoGeometry() {
        motis.status = 503;
        given().get(API + ownRoute + "/trip-shape").then().statusCode(200).body("legs", empty());
    }

    @Test
    void otherAndMissingRoutesLookTheSame() {
        given().get(API + otherRoute + "/trip-shape").then().statusCode(404);
        given().get(API + Long.MAX_VALUE + "/trip-shape").then().statusCode(404);
        assertTrue(motis.queries.isEmpty());
    }

    @Test
    @TestSecurity
    void signedOutRequestsAreRejected() {
        given().get(API + ownRoute + "/trip-shape").then().statusCode(401);
        assertTrue(motis.queries.isEmpty());
    }

    private static long route(String username) {
        Student student = new Student();
        student.username = username;
        student.persist();
        SavedRoute route = new SavedRoute();
        route.studentId = student.id;
        route.homeStopId = "Pat:44:41164";
        route.schoolStopId = "at:44:41084:0:0";
        route.persist();
        return route.id;
    }
}
