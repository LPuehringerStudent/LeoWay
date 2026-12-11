package at.leoway.api.me;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.leoway.api.domain.SavedRoute;
import at.leoway.api.domain.Student;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.leaveby.LinzAgTripsAccess;
import at.leoway.api.security.Roles;
import at.leoway.api.stops.FakeLinzAg;
import at.leoway.api.webuntis.FakeWebUntis;
import at.leoway.api.webuntis.WebUntisConnection;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * GET /api/me/way-home (#119, A05) against the fake WebUntis and the fake Linz AG "depart after"
 * answer (Limesstraße to Hauptbahnhof on 9.12.2026: "19 > 3" 15:23 and 15:53, bus 19 15:51 running
 * live 4 min late, bus 19 16:21). Last lesson 14:35-15:25; 3 min from school to the stop.
 */
@QuarkusTest
@TestSecurity(user = "hugo", roles = Roles.STUDENT)
class WayHomeResourceTest {
    static final LocalDate WEDNESDAY = LocalDate.of(2026, 12, 9);
    static final String HOME = "60501720";
    static final String SCHOOL = "60501780";
    static final String TIMETABLE =
            """
            {"jsonrpc":"2.0","id":"leoway","result":[
             {"id":1,"date":20261209,"startTime":1300,"endTime":1350,"su":[{"id":1,"name":"AM"}],"activityType":"Unterricht"},
             {"id":2,"date":20261209,"startTime":1435,"endTime":1525,"su":[{"id":2,"name":"POS"}],"activityType":"Unterricht"CODE}
            ]}\
            """;

    FakeWebUntis untis;
    FakeLinzAg linzAg;
    long hugoId;
    long routeId;

    @Inject WayHomeResource resource;

    @Inject WebUntisConnection connection;

    @Inject LinzAgTripsAccess trips;

    static Instant at(String time) {
        return WEDNESDAY.atTime(java.time.LocalTime.parse(time)).atZone(LeaveBy.VIENNA).toInstant();
    }

    @BeforeEach
    void seed() throws Exception {
        untis = new FakeWebUntis(18765);
        untis.timetable = timetable(false);
        linzAg = new FakeLinzAg(18766);
        now("15:00");
        hugoId =
                QuarkusTransaction.requiringNew()
                        .call(() -> {
                            Student s = new Student();
                            s.username = "hugo";
                            s.persist();
                            return s.id;
                        });
        connection.connect(hugoId, FakeWebUntis.USER, FakeWebUntis.KEY);
        routeId =
                QuarkusTransaction.requiringNew()
                        .call(() -> {
                            SavedRoute r = new SavedRoute();
                            r.studentId = hugoId;
                            r.homeStopId = HOME;
                            r.schoolStopId = SCHOOL;
                            r.walkToStopMinutes = 7;
                            r.walkToSchoolMinutes = 3;
                            r.bufferMinutes = 10;
                            r.persist();
                            return r.id;
                        });
    }

    @AfterEach
    void clean() {
        untis.close();
        linzAg.close();
        resource.useClock(Clock.systemUTC());
        QuarkusTransaction.requiringNew().run(() -> Student.delete("username", "hugo"));
    }

    private void now(String time) {
        Clock clock = Clock.fixed(at(time), ZoneOffset.UTC);
        resource.useClock(clock);
        trips.reset(clock);
    }

    /** The day's two lessons; with {@code lastCancelled} the 14:35 lesson is cancelled. */
    static String timetable(boolean lastCancelled) {
        return TIMETABLE.replace("CODE", lastCancelled ? ",\"code\":\"cancelled\"" : "");
    }

    @Test
    void standardCaseShowsTheNextConnectionsAfterTheLastLesson() {
        // A05 standard: the 15:23 leaves before the lesson ends; the next three follow, earliest
        // first.
        // Linz AG gives this trip to the second (timeSec 15:53:30).
        given().get("/api/me/way-home")
                .then()
                .statusCode(200)
                .body("status", equalTo("OK"))
                .body("routeId", equalTo((int) routeId))
                .body("date", equalTo("2026-12-09"))
                .body("lastLessonEnd", equalTo("2026-12-09T15:25:00+01:00"))
                .body("endsEarly", equalTo(false))
                .body("connections", hasSize(3))
                .body("connections.line", contains("19 > 3", "19", "19"))
                .body("connections[0].departure", equalTo("2026-12-09T15:53:30+01:00"))
                .body("connections[0].leaveSchoolAt", equalTo("2026-12-09T15:50:30+01:00"))
                .body("connections[0].source", equalTo("TIMETABLE"))
                // Bus 19 at 15:51 runs 4 min late: 15:55, a prediction.
                .body("connections[1].plannedDeparture", equalTo("2026-12-09T15:51:00+01:00"))
                .body("connections[1].departure", equalTo("2026-12-09T15:55:00+01:00"))
                .body("connections[1].arrival", equalTo("2026-12-09T16:12:00+01:00"))
                .body("connections[1].source", equalTo("PREDICTION"))
                .body("connections[2].departure", equalTo("2026-12-09T16:21:00+01:00"));
        // Asked from school stop to home stop, leaving after 15:25 + 3 min walk.
        String query = linzAg.queries.getLast();
        assertTrue(
                query.contains("name_origin=" + SCHOOL)
                        && query.contains("name_destination=" + HOME),
                query);
        assertTrue(
                query.contains("itdTripDateTimeDepArr=dep") && query.contains("itdTime=1528"),
                query);
    }

    @Test
    void lessonsEndingEarlyMoveTheWayHome() {
        // A05 non-standard: the last lesson is cancelled during the day; the next sync moves the
        // end to 13:50.
        now("13:00");
        given().get("/api/me/way-home")
                .then()
                .statusCode(200)
                .body("status", equalTo("TOO_EARLY"))
                .body("lastLessonEnd", equalTo("2026-12-09T15:25:00+01:00"));

        untis.timetable = timetable(true);
        now("13:10"); // cached for 15 minutes: still the old end
        given().get("/api/me/way-home").then().statusCode(200).body("status", equalTo("TOO_EARLY"));

        now("13:16");
        given().get("/api/me/way-home")
                .then()
                .statusCode(200)
                .body("status", equalTo("OK"))
                .body("lastLessonEnd", equalTo("2026-12-09T13:50:00+01:00"))
                .body("plannedEnd", equalTo("2026-12-09T15:25:00+01:00"))
                .body("endsEarly", equalTo(true));
        assertTrue(linzAg.queries.getLast().contains("itdTime=1353"), linzAg.queries.getLast());
    }

    @Test
    void afterTheLessonTheRequestMovesInQuarterHours() {
        // 15:40: leave from now on. The 15:53 (leave 15:50) is still reachable.
        now("15:40");
        given().get("/api/me/way-home")
                .then()
                .statusCode(200)
                .body("connections[0].departure", equalTo("2026-12-09T15:53:30+01:00"));
        assertTrue(linzAg.queries.getLast().contains("itdTime=1530"), linzAg.queries.getLast());

        // 15:51: the 15:53 needs leaving at 15:50:30, gone; the late bus 19 (leave 15:52) is first.
        now("15:51");
        given().get("/api/me/way-home")
                .then()
                .statusCode(200)
                .body("connections", hasSize(2))
                .body("connections[0].departure", equalTo("2026-12-09T15:55:00+01:00"));
    }

    @Test
    void outsideTheWindowNoConnectionsAreRequested() {
        now("14:20");
        given().get("/api/me/way-home")
                .then()
                .statusCode(200)
                .body("status", equalTo("TOO_EARLY"))
                .body("connections", empty());
        now("17:30");
        given().get("/api/me/way-home").then().statusCode(200).body("status", equalTo("OVER"));
        assertTrue(linzAg.queries.isEmpty());
    }

    @Test
    void noLessonsToday() {
        untis.timetable =
                TIMETABLE
                        .replace("CODE", ",\"code\":\"cancelled\"")
                        .replace(
                                "\"activityType\":\"Unterricht\"},",
                                "\"activityType\":\"Unterricht\",\"code\":\"cancelled\"},");
        given().get("/api/me/way-home")
                .then()
                .statusCode(200)
                .body("status", equalTo("NO_LESSONS"))
                .body("lastLessonEnd", nullValue());
    }

    @Test
    void nothingToShowWithoutRouteOrConnection() {
        QuarkusTransaction.requiringNew().run(() -> SavedRoute.delete("studentId", hugoId));
        given().get("/api/me/way-home")
                .then()
                .statusCode(200)
                .body("status", equalTo("NO_ROUTE"))
                .body("lastLessonEnd", equalTo("2026-12-09T15:25:00+01:00"));

        untis.users.remove(FakeWebUntis.USER);
        now("15:30"); // the cache has run out, the key is asked again and rejected
        given().get("/api/me/way-home")
                .then()
                .statusCode(200)
                .body("status", equalTo("NEEDS_RECONNECT"));
    }

    @Test
    void anotherStudentsRouteLooksMissing() {
        long other =
                QuarkusTransaction.requiringNew()
                        .call(() -> {
                            Student s = new Student();
                            s.username = "hugo-other";
                            s.persist();
                            SavedRoute r = new SavedRoute();
                            r.studentId = s.id;
                            r.homeStopId = HOME;
                            r.schoolStopId = SCHOOL;
                            r.walkToStopMinutes = 1;
                            r.walkToSchoolMinutes = 1;
                            r.persist();
                            return r.id;
                        });
        try {
            given().queryParam("routeId", other).get("/api/me/way-home").then().statusCode(404);
        } finally {
            QuarkusTransaction.requiringNew().run(() -> Student.delete("username", "hugo-other"));
        }
    }

    @Test
    void sourceDownIs503() {
        QuarkusTransaction.requiringNew()
                .run(() -> SavedRoute.update("schoolStopId = 'fail' where id = ?1", routeId));
        given().get("/api/me/way-home").then().statusCode(503);
    }

    @Test
    void requestTimeIsTheLessonEndOrNowInQuarterHours() {
        Duration walk = Duration.ofMinutes(3);
        assertEquals(at("15:28"), WayHomeResource.requestTime(at("15:25"), at("15:00"), walk));
        assertEquals(at("15:28"), WayHomeResource.requestTime(at("15:25"), at("15:25"), walk));
        // 15:40 + 3 = 15:43, down to 15:30 ... but never before the lesson end + walk.
        assertEquals(at("15:30"), WayHomeResource.requestTime(at("15:25"), at("15:40"), walk));
        // 15:30 + 3 = 15:33, down to 15:30.
        assertEquals(at("15:30"), WayHomeResource.requestTime(at("15:25"), at("15:30"), walk));
        assertEquals(at("16:15"), WayHomeResource.requestTime(at("15:25"), at("16:14"), walk));
    }
}
