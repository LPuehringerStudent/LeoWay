package at.leoway.api.me;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.FirstLessonCache;
import at.leoway.api.domain.SavedRoute;
import at.leoway.api.domain.Student;
import at.leoway.api.domain.WebUntisCredential;
import at.leoway.api.feed.LinzAgAdapter;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.leaveby.LinzAgTripsAccess;
import at.leoway.api.security.Roles;
import at.leoway.api.stops.FakeLinzAg;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * GET /api/me/risk and POST /api/me/risk/buffer (F11, #138) with the same fake Linz AG trips as
 * LeaveByResourceTest: lesson Thursday 19.11.2026 08:00, 3 min walk to school, 5 min buffer, so the
 * timetable picks the 07:39 "3 > 19" (planned arrival 07:51 at the school stop). Its history is
 * seeded in delay_record.
 */
@QuarkusTest
@TestSecurity(user = "anna", roles = Roles.STUDENT)
class RiskResourceTest {
    static final String API = "/api/me/risk";
    static final LocalDate THURSDAY = LeaveByResourceTest.THURSDAY;
    static final String HOME = LeaveByResourceTest.HOME;
    static final String SCHOOL = LeaveByResourceTest.SCHOOL;

    FakeLinzAg fake;
    long annaId;
    long routeId;

    @Inject RiskResource resource;

    @Inject LeaveByResource leaveBy;

    @Inject LinzAgTripsAccess trips;

    @BeforeEach
    void seed() throws Exception {
        fake = new FakeLinzAg(18766);
        Clock evening = Clock.fixed(LeaveByResourceTest.EVENING_BEFORE, ZoneOffset.UTC);
        trips.reset(evening);
        resource.useClock(evening);
        leaveBy.useClock(evening);
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    annaId = student("anna").id;
                    student("ben");
                    WebUntisCredential c = new WebUntisCredential();
                    c.studentId = annaId;
                    c.webUntisUsername = "anna";
                    c.encryptedAccessKey = new byte[] {1};
                    c.keyVersion = 1;
                    c.persist();
                    lesson(annaId);
                    routeId = route(annaId).id;
                });
    }

    @AfterEach
    void clean() {
        fake.close();
        resource.useClock(Clock.systemUTC());
        leaveBy.useClock(Clock.systemUTC());
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    Student.delete("username in ('anna', 'ben')");
                    DelayRecord.delete("tripId like 'risk-test-%'");
                });
    }

    @Test
    void highRiskSuggestsTheEightiethPercentileAsBuffer() {
        // 12 Thursdays, 4 late (33 %): HIGH. Delays 0 x8, 6, 7, 8, 9: 80th percentile 6.8, so 7
        // minutes.
        thursdays("3", HOME, "07:39", 0, 0, 0, 0, 0, 0, 0, 0, 6, 7, 8, 9);
        // Ignored: another weekday, another line, and the lesson day itself (not history yet).
        history("3", HOME, THURSDAY.minusDays(1), "07:39", 30);
        history("4", HOME, THURSDAY.minusWeeks(1), "07:39", 30);
        history("3", HOME, THURSDAY, "07:39", 30);
        given().get(API)
                .then()
                .statusCode(200)
                .body("status", equalTo("OK"))
                .body("routeId", equalTo((int) routeId))
                .body("date", equalTo("2026-11-19"))
                .body("weekday", equalTo(4))
                .body("connection", equalTo("3 > 19"))
                .body("plannedDeparture", equalTo("2026-11-19T07:39:00+01:00"))
                .body("level", equalTo("HIGH"))
                .body("suggestedBuffer", equalTo(7))
                .body("currentBuffer", equalTo(5))
                .body("leaveEarlierMinutes", equalTo(2))
                .body("history.line", equalTo("3"))
                .body("history.stopId", equalTo(HOME))
                .body("history.plannedTime", equalTo("07:39"))
                .body("history.runs", equalTo(12))
                .body("history.lateRuns", equalTo(4))
                .body("history.lateAfterMinutes", equalTo(3))
                .body("history.to", equalTo("2026-11-18"));
    }

    @Test
    void lowRiskSuggestsNoBuffer() {
        thursdays("3", HOME, "07:39", 0, 1, 0, 2, 0, 0, 1, 0, 0, 0, 3, 12);
        given().queryParam("date", "2026-11-19")
                .get(API)
                .then()
                .statusCode(200)
                .body("status", equalTo("OK"))
                .body("level", equalTo("LOW"))
                .body("suggestedBuffer", equalTo(0))
                .body("leaveEarlierMinutes", equalTo(0));
        given().post(API + "/buffer").then().statusCode(409);
    }

    @Test
    void acceptingStoresTheBufferOnTheRouteOnce() {
        thursdays("3", HOME, "07:39", 0, 0, 0, 0, 0, 0, 0, 0, 6, 7, 8, 9);
        given().post(API + "/buffer")
                .then()
                .statusCode(200)
                .body("routeId", equalTo((int) routeId))
                .body("bufferMinutes", equalTo(7));
        assertEquals(
                7,
                QuarkusTransaction.requiringNew()
                        .call(() -> SavedRoute.<SavedRoute>findById(routeId))
                        .bufferMinutes);
        // With 7 minutes the 07:39 no longer fits; leave-by now takes the 07:24.
        given().get("/api/me/leave-by")
                .then()
                .statusCode(200)
                .body("connection.plannedDeparture", equalTo("2026-11-19T07:24:00+01:00"));
        // The 07:24 has no history, so there is nothing more to accept.
        given().get(API)
                .then()
                .statusCode(200)
                .body("status", equalTo("NOT_ENOUGH_HISTORY"))
                .body("connection", equalTo("3 > 11"))
                .body("currentBuffer", equalTo(7));
        given().post(API + "/buffer").then().statusCode(409);
    }

    @Test
    void fewerThanTenRunsSuggestsNothing() {
        thursdays("3", HOME, "07:39", 9, 9, 9, 9, 9, 9, 9, 9, 9);
        given().get(API)
                .then()
                .statusCode(200)
                .body("status", equalTo("NOT_ENOUGH_HISTORY"))
                .body("level", nullValue())
                .body("suggestedBuffer", nullValue())
                .body("history.runs", equalTo(9));
        given().post(API + "/buffer").then().statusCode(409);
    }

    @Test
    void usesTheSchoolStopWhenTheHomeStopHasTooLittle() {
        thursdays("19", SCHOOL, "07:51", 4, 4, 4, 4, 4, 4, 4, 4, 4, 4);
        given().get(API)
                .then()
                .statusCode(200)
                .body("status", equalTo("OK"))
                .body("history.line", equalTo("19"))
                .body("history.stopId", equalTo(SCHOOL))
                .body("history.plannedTime", equalTo("07:51"))
                .body("level", equalTo("HIGH"))
                .body("suggestedBuffer", equalTo(4));
    }

    @Test
    void anotherStudentsRouteLooksMissing() {
        long bens =
                QuarkusTransaction.requiringNew()
                        .call(() ->
                                route(Student.<Student>find("username", "ben").firstResult().id)
                                        .id);
        given().queryParam("routeId", bens).get(API).then().statusCode(404);
        given().queryParam("routeId", bens).post(API + "/buffer").then().statusCode(404);
        assertEquals(
                5,
                QuarkusTransaction.requiringNew()
                        .call(() -> SavedRoute.<SavedRoute>findById(bens))
                        .bufferMinutes);
        given().queryParam("routeId", routeId).get(API).then().statusCode(200);
    }

    @Test
    void nothingToAssess() {
        given().queryParam("date", "2026-11-20")
                .get(API)
                .then()
                .statusCode(200)
                .body("status", equalTo("NO_LESSON"));
        given().queryParam("date", "2026-11-31").get(API).then().statusCode(400);
        QuarkusTransaction.requiringNew().run(() -> SavedRoute.delete("studentId", annaId));
        given().get(API).then().statusCode(200).body("status", equalTo("NO_ROUTE"));
        QuarkusTransaction.requiringNew().run(() -> FirstLessonCache.deleteById(annaId));
        given().get(API).then().statusCode(200).body("status", equalTo("NO_LESSON"));
    }

    /** One run per Thursday before the lesson day, newest first. */
    private static void thursdays(String line, String stop, String time, int... delays) {
        for (int i = 0; i < delays.length; i++) {
            history(line, stop, THURSDAY.minusWeeks(i + 1), time, delays[i]);
        }
    }

    private static void history(String line, String stop, LocalDate day, String time, int delay) {
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    DelayRecord r = new DelayRecord();
                    r.source = LinzAgAdapter.ID;
                    r.line = line;
                    r.tripId = "risk-test-" + line + "-" + day + "-" + stop;
                    r.stopId = stop;
                    r.serviceDate = day;
                    r.plannedAt =
                            day.atTime(LocalTime.parse(time)).atZone(LeaveBy.VIENNA).toInstant();
                    r.collectedAt = r.plannedAt.minusSeconds(60);
                    r.reportedDelay = delay;
                    r.persist();
                });
    }

    private static Student student(String username) {
        Student s = new Student();
        s.username = username;
        s.persist();
        return s;
    }

    private static void lesson(long studentId) {
        FirstLessonCache c = new FirstLessonCache();
        c.studentId = studentId;
        c.lessonDate = THURSDAY;
        c.startAt = THURSDAY.atTime(8, 0).atZone(LeaveBy.VIENNA).toInstant();
        c.endAt = c.startAt.plusSeconds(50 * 60);
        c.subject = "SYP";
        c.syncedAt = LeaveByResourceTest.EVENING_BEFORE;
        c.persist();
    }

    private static SavedRoute route(long studentId) {
        SavedRoute r = new SavedRoute();
        r.studentId = studentId;
        r.homeStopId = HOME;
        r.schoolStopId = SCHOOL;
        r.walkToStopMinutes = 7;
        r.walkToSchoolMinutes = 3;
        r.bufferMinutes = 5;
        r.persist();
        return r;
    }
}
