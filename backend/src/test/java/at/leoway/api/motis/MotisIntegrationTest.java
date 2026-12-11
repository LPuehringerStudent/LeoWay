package at.leoway.api.motis;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.FirstLessonCache;
import at.leoway.api.domain.SavedRoute;
import at.leoway.api.domain.Student;
import at.leoway.api.domain.WebUntisCredential;
import at.leoway.api.me.LeaveByClock;
import at.leoway.api.me.LeaveByResource;
import at.leoway.api.security.Roles;
import at.leoway.api.stops.FakeLinzAg;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(MotisIntegrationTest.Profile.class)
@TestSecurity(user = "motis-student", roles = Roles.STUDENT)
class MotisIntegrationTest {
    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "leoway.trips.source",
                    "motis",
                    "leoway.motis.base-url",
                    "http://127.0.0.1:18768");
        }
    }

    static final Instant NOW = Instant.parse("2026-11-19T06:00:00Z");

    /** Saved without the dataset year (linzag-2026_), as stop search returns them. */
    static final String HOME = "at:44:41084:0:1";

    static final String SCHOOL = "at:44:41086:0:1";
    FakeMotis fake;
    FakeLinzAg linz;
    long studentId;
    @Inject MotisStops stops;
    @Inject MotisDelays delays;
    @Inject MotisTrips trips;
    @Inject LeaveByResource leaveBy;

    @BeforeEach
    void setUp() throws Exception {
        fake = new FakeMotis(18768);
        linz = new FakeLinzAg(18766);
        stops.clearCache();
        trips.clearCache();
        delays.useClock(Clock.fixed(NOW, ZoneOffset.UTC));
        LeaveByClock.set(leaveBy, Clock.fixed(NOW, ZoneOffset.UTC));
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    Student student = new Student();
                    student.username = "motis-student";
                    student.persist();
                    studentId = student.id;
                    WebUntisCredential credential = new WebUntisCredential();
                    credential.studentId = studentId;
                    credential.webUntisUsername = student.username;
                    credential.encryptedAccessKey = new byte[] {1};
                    credential.keyVersion = 1;
                    credential.persist();
                    FirstLessonCache lesson = new FirstLessonCache();
                    lesson.studentId = studentId;
                    lesson.lessonDate = LocalDate.of(2026, 11, 19);
                    lesson.startAt = Instant.parse("2026-11-19T07:00:00Z");
                    lesson.endAt = lesson.startAt.plusSeconds(3000);
                    lesson.syncedAt = NOW;
                    lesson.persist();
                    SavedRoute route = new SavedRoute();
                    route.studentId = studentId;
                    route.homeStopId = HOME;
                    route.schoolStopId = SCHOOL;
                    route.walkToStopMinutes = 7;
                    route.walkToSchoolMinutes = 3;
                    route.bufferMinutes = 5;
                    route.persist();
                });
    }

    @AfterEach
    void clean() {
        fake.close();
        linz.close();
        delays.useClock(Clock.systemUTC());
        trips.useClock(Clock.systemUTC());
        LeaveByClock.set(leaveBy, Clock.systemUTC());
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    Student.delete("username", "motis-student");
                    DelayRecord.delete("tripId like 'motis-test-%'");
                });
    }

    @Test
    void a02HomeUsesMotisWithoutChangingThePublicResponse() {
        given().get("/api/me/leave-by")
                .then()
                .statusCode(200)
                .body("status", equalTo("IN_TIME"))
                .body("leaveAt", equalTo("2026-11-19T07:17:00+01:00"))
                .body("connection.line", equalTo("3 > 11"))
                .body("source", equalTo("TIMETABLE"));
        assertTrue(fake.queries.stream().anyMatch(q -> q.startsWith("/api/v6/plan")));
        assertTrue(linz.queries.isEmpty());
    }

    @Test
    void recordedDecemberJourneyUsesTramThreeAndCountsTheFinalWalk() throws Exception {
        fake.replayRecording = true;
        String station = "Pat:44:41164";
        String destination = "at:44:41084:0:0";
        Instant deadline = Instant.parse("2026-12-04T06:55:00Z");
        Clock clock = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);
        LeaveByClock.set(leaveBy, clock);
        trips.useClock(clock);
        delays.useClock(clock);
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    SavedRoute route = SavedRoute.find("studentId", studentId).firstResult();
                    route.homeStopId = station;
                    route.schoolStopId = destination;
                    route.walkToSchoolMinutes = 0;
                    route.bufferMinutes = 0;
                    FirstLessonCache lesson = FirstLessonCache.findById(studentId);
                    lesson.lessonDate = LocalDate.of(2026, 12, 4);
                    lesson.startAt = deadline;
                    lesson.endAt = deadline.plusSeconds(3000);
                    lesson.syncedAt = clock.instant();
                });

        assertEquals(station, stops.search("Linz Hauptbahnhof").getFirst().id());
        assertEquals(destination, stops.search("Limesstraße").getFirst().id());
        assertEquals("Linz/Donau Hauptbahnhof", stops.search(station).getFirst().name());
        assertEquals(
                "Linz/Donau Hauptbahnhof",
                stops.search("ooe-2026_" + station).getFirst().name(),
                "routes saved with the year in the id still load");
        assertEquals("Leonding Limesstraße", stops.search(destination).getFirst().name());

        given().get("/api/me/leave-by")
                .then()
                .statusCode(200)
                .body("status", equalTo("IN_TIME"))
                .body("connection.line", equalTo("3"))
                .body("connection.departure", equalTo("2026-12-04T07:39:00+01:00"))
                .body("connection.arrival", equalTo("2026-12-04T07:54:00+01:00"))
                .body("leaveAt", equalTo("2026-12-04T07:32:00+01:00"))
                .body("source", equalTo("TIMETABLE"));
        assertTrue(
                fake.queries.stream()
                        .anyMatch(q ->
                                q.startsWith("/api/v6/plan?")
                                        && q.contains("fromPlace=ooe-2026_Pat%3A44%3A41164")
                                        && q.contains("time=2026-12-04T06%3A55%3A00Z")
                                        && q.contains("arriveBy=true")));
        assertTrue(
                fake.queries.stream().anyMatch(q -> q.contains("pageCursor=LATER%7C1796367360")));
        assertTrue(linz.queries.isEmpty());
    }

    @Test
    void stopSearchExcludesAddressesAndResolvesOldNumericIdsWithoutChangingThem() {
        given().queryParam("q", "Meixnerkr")
                .get("/api/stops")
                .then()
                .statusCode(200)
                .body("$", hasSize(1))
                .body("[0].id", equalTo(SCHOOL));
        given().queryParam("q", "60500120")
                .get("/api/stops")
                .then()
                .statusCode(200)
                .body("[0].id", equalTo("60500120"))
                .body("[0].name", containsString("Meixnerkreuzung"));
        assertEquals(SCHOOL, assertDoesNotThrow(() -> stops.resolve("60500120")));
        assertTrue(fake.queries.stream().anyMatch(q -> q.contains("type=STOP")));
        SavedRoute saved = SavedRoute.find("studentId", studentId).firstResult();
        assertEquals(HOME, saved.homeStopId);
    }

    @Test
    void motisOutageFallsBackToLinzAgForHomeAndStops() {
        fake.status = 503;
        given().get("/api/me/leave-by").then().statusCode(200).body("status", equalTo("IN_TIME"));
        given().queryParam("q", "meixnerkr")
                .get("/api/stops")
                .then()
                .statusCode(200)
                .body("[0].id", equalTo("60500120"));
        assertTrue(linz.queries.stream().anyMatch(q -> q.contains("name_origin=at:44:41084")));
    }

    @Test
    void anExistingRouteWithTwoNumericStopIdsStillUsesMotisWithoutRewritingTheRoute() {
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    SavedRoute route = SavedRoute.find("studentId", studentId).firstResult();
                    route.homeStopId = "60501720";
                    route.schoolStopId = "60500120";
                });
        given().get("/api/me/leave-by")
                .then()
                .statusCode(200)
                .body("leaveAt", equalTo("2026-11-19T07:17:00+01:00"));
        assertTrue(fake.queries.stream().anyMatch(q -> q.startsWith("/api/v6/plan")));
        SavedRoute saved = SavedRoute.find("studentId", studentId).firstResult();
        assertEquals("60501720", saved.homeStopId);
        assertEquals("60500120", saved.schoolStopId);
    }

    @Test
    void savedStopsKeepWorkingAfterTheTimetableYearChanges() {
        // 2026-12-14: the 2027 timetable runs and the 2026 data is gone. The route was saved in
        // November.
        fake.loaded = java.util.Set.of("linzag-2027");
        Instant after = Instant.parse("2026-12-14T06:00:00Z");
        trips.useClock(Clock.fixed(after, ZoneOffset.UTC));
        assertEquals(3, trips.arrivingBy(HOME, SCHOOL, after.plusSeconds(3420)).size());
        assertTrue(
                fake.queries.stream()
                        .anyMatch(q ->
                                q.startsWith("/api/v6/plan?")
                                        && q.contains(
                                                "fromPlace=linzag-2027_at%3A44%3A41084%3A0%3A1")));
        // A route saved with the old prefix in the id maps to the new year too.
        trips.clearCache();
        assertEquals(
                3, trips.arrivingBy("linzag-2026_" + HOME, SCHOOL, after.plusSeconds(3420)).size());
        assertTrue(linz.queries.isEmpty());
    }

    @Test
    void bothYearsLoadedPlansInTheYearOfTheTrip() {
        fake.loaded = java.util.Set.of("linzag-2026", "linzag-2027");
        trips.arrivingBy(HOME, SCHOOL, Instant.parse("2026-11-19T06:57:00Z"));
        assertTrue(fake.queries.stream().anyMatch(q -> q.contains("fromPlace=linzag-2026_")));
        assertFalse(fake.queries.stream().anyMatch(q -> q.contains("fromPlace=linzag-2027_")));
    }

    @Test
    void wayHomeDepartsAfterOnMotis() {
        var found = trips.departingAfter(SCHOOL, HOME, Instant.parse("2026-11-19T14:30:00Z"));
        assertFalse(found.isEmpty());
        assertTrue(
                fake.queries.stream()
                        .anyMatch(q ->
                                q.startsWith("/api/v6/plan?") && q.contains("arriveBy=false")));
    }

    @Test
    void latestDelayMatchesDifferentTripIdsAndKeepsDepartureAndArrivalSeparate() {
        record("motis-test-first", "3", HOME, "1", "06:24", 2, NOW.minusSeconds(30), null);
        record("motis-test-last", "11", SCHOOL, "1", "06:36", 4, NOW.minusSeconds(30), null);
        var c = trips.arrivingBy(HOME, SCHOOL, Instant.parse("2026-11-19T06:57:00Z")).get(1);
        assertEquals(2, c.delayMinutes());
        assertEquals(4, c.arrivalDelayMinutes());
        // A new observation updates delays even when the MOTIS timetable answer is cached.
        record("motis-test-last", "11", SCHOOL, "1", "06:36", 6, NOW.minusSeconds(5), null);
        assertEquals(
                6,
                trips.arrivingBy(HOME, SCHOOL, Instant.parse("2026-11-19T06:57:00Z"))
                        .get(1)
                        .arrivalDelayMinutes());
    }

    @Test
    void staleWrongPlatformWrongTimeAndAmbiguousTripsAreNotLive() {
        record("motis-test-stale", "11", SCHOOL, "1", "06:36", 20, NOW.minusSeconds(301), null);
        record("motis-test-platform", "11", SCHOOL, "2", "06:36", 20, NOW.minusSeconds(5), null);
        record("motis-test-time", "11", SCHOOL, "1", "06:35", 20, NOW.minusSeconds(5), null);
        record("motis-test-one", "3", HOME, "1", "06:24", 2, NOW.minusSeconds(5), null);
        record("motis-test-two", "3", HOME, "1", "06:24", 3, NOW.minusSeconds(5), null);
        var c = trips.arrivingBy(HOME, SCHOOL, Instant.parse("2026-11-19T06:57:00Z")).get(1);
        assertNull(c.delayMinutes());
        assertNull(c.arrivalDelayMinutes());
        assertFalse(c.predicted());
    }

    @Test
    void missedTransfersAndCancelledRidesAreExcluded() {
        record(
                "motis-test-transfer",
                "3",
                "at:44:41085:0:1",
                "1",
                "06:31",
                4,
                NOW.minusSeconds(5),
                null);
        record(
                "motis-test-cancel",
                "11",
                SCHOOL,
                "1",
                "06:53",
                0,
                NOW.minusSeconds(5),
                "TRIP_CANCELLED");
        assertEquals(
                1, trips.arrivingBy(HOME, SCHOOL, Instant.parse("2026-11-19T06:57:00Z")).size());
    }

    @Test
    void delayRowsUsingTheOldNumericStopIdMatchTheMotisStation() {
        record("motis-test-numeric", "11", "60500120", "1", "06:36", 3, NOW.minusSeconds(5), null);
        var c = trips.arrivingBy(HOME, SCHOOL, Instant.parse("2026-11-19T06:57:00Z")).get(1);
        assertEquals(3, c.arrivalDelayMinutes());
    }

    private static void record(
            String trip,
            String line,
            String stop,
            String bay,
            String planned,
            int delay,
            Instant collected,
            String status) {
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    DelayRecord row = new DelayRecord();
                    row.source = "linz-ag";
                    row.tripId = trip;
                    row.line = line;
                    row.stopId = stop;
                    row.bay = bay;
                    row.serviceDate = LocalDate.of(2026, 11, 19);
                    row.plannedAt = Instant.parse("2026-11-19T" + planned + ":00Z");
                    row.reportedDelay = delay;
                    row.collectedAt = collected;
                    row.tripStatus = status;
                    row.persist();
                });
    }
}
