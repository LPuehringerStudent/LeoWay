package at.leoway.api.lateness;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

import at.leoway.api.appeal.AppealTokens;
import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.domain.SavedRoute;
import at.leoway.api.domain.Student;
import at.leoway.api.security.Roles;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** GET /api/me/lateness (#121): own entries of the last 30 days with the matched recorded connection. */
@QuarkusTest
@TestSecurity(user = "lena", roles = Roles.STUDENT)
class LatenessResourceTest {
    static final String HOME = "60501720";
    static final String SCHOOL = "60500120";
    static final LocalDate DAY = LocalDate.of(2026, 12, 2);

    @Inject
    LatenessResource resource;

    long lena;
    long otherEntry;
    long matched;
    long unmatched;

    @BeforeEach
    void seed() {
        resource.useClock(Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC));
        QuarkusTransaction.requiringNew().run(() -> {
            Student s = new Student();
            s.username = "lena";
            s.persist();
            lena = s.id;
            Student o = new Student();
            o.username = "lena-other";
            o.persist();
            SavedRoute r = new SavedRoute();
            r.studentId = lena;
            r.homeStopId = HOME;
            r.schoolStopId = SCHOOL;
            r.walkToStopMinutes = 4;
            r.walkToSchoolMinutes = 5;
            r.bufferMinutes = 5;
            r.persist();
            // 2.12.: lesson 08:00, arrived 08:07. 4.12.: no recorded trip. 1.11.: older than 30 days.
            matched = entry(lena, DAY, "07:00", "07:07");
            unmatched = entry(lena, LocalDate.of(2026, 12, 4), "07:00", "07:03");
            entry(lena, LocalDate.of(2026, 11, 1), "07:00", "07:10");
            otherEntry = entry(o.id, DAY, "07:00", "07:20");
            record("late-test-19", SCHOOL, "06:52", 2, "06:40", null);
            record("late-test-19", SCHOOL, "06:52", 7, "06:50", null);
            record("late-test-early", SCHOOL, "06:37", 0, "06:36", null);
        });
    }

    static long entry(long student, LocalDate day, String startZ, String endZ) {
        LatenessEntry e = new LatenessEntry();
        e.studentId = student;
        e.lessonDate = day;
        e.startAt = Instant.parse(day + "T" + startZ + ":00Z");
        e.endAt = Instant.parse(day + "T" + endZ + ":00Z");
        e.persist();
        return e.id;
    }

    static void record(String trip, String stop, String plannedZ, Integer delay, String collectedZ, String status) {
        DelayRecord r = new DelayRecord();
        r.source = "linz-ag";
        r.tripId = trip;
        r.line = "19";
        r.stopId = stop;
        r.bay = "1";
        r.serviceDate = DAY;
        r.plannedAt = Instant.parse(DAY + "T" + plannedZ + ":00Z");
        r.reportedDelay = delay;
        r.collectedAt = Instant.parse(DAY + "T" + collectedZ + ":00Z");
        r.tripStatus = status;
        r.persist();
    }

    @AfterEach
    void clean() {
        resource.useClock(Clock.systemUTC());
        QuarkusTransaction.requiringNew().run(() -> {
            Student.delete("username in ?1", java.util.List.of("lena", "lena-other"));
            DelayRecord.delete("tripId like 'late-test-%'");
        });
    }

    @Test
    void listsOwnEntriesOfTheLast30DaysWithTheMatchedDelay() {
        given().get("/api/me/lateness").then().statusCode(200)
                .body("days", equalTo(30))
                .body("hasRoute", equalTo(true))
                .body("entries", hasSize(2))
                .body("entries.id", contains((int) unmatched, (int) matched))
                .body("entries[1].date", equalTo("2026-12-02"))
                .body("entries[1].lessonStart", equalTo("2026-12-02T08:00:00+01:00"))
                .body("entries[1].minutesLate", equalTo(7))
                .body("entries[1].connection.line", equalTo("19"))
                .body("entries[1].connection.stopId", equalTo(SCHOOL))
                .body("entries[1].connection.atSchool", equalTo(true))
                .body("entries[1].connection.plannedAt", equalTo("2026-12-02T07:52:00+01:00"))
                .body("entries[1].connection.delayMinutes", equalTo(7))
                .body("entries[1].connection.source", equalTo("PREDICTION"))
                .body("entries[1].appealable", equalTo(true))
                .body("entries[1].appeal", nullValue())
                .body("entries[0].connection", nullValue())
                .body("entries[0].appealable", equalTo(false))
                .body("entries[0].appeal", nullValue());
    }

    @Test
    void anotherStudentsEntryIs404() {
        given().get("/api/me/lateness/" + matched).then().statusCode(200).body("minutesLate", equalTo(7));
        given().get("/api/me/lateness/" + otherEntry).then().statusCode(404);
        given().get("/api/me/lateness/999999999").then().statusCode(404);
    }

    @Test
    void withoutARouteEntriesHaveNoMatch() {
        QuarkusTransaction.requiringNew().run(() -> SavedRoute.delete("studentId", lena));
        given().get("/api/me/lateness").then().statusCode(200)
                .body("hasRoute", equalTo(false))
                .body("entries", hasSize(2))
                .body("entries.connection", everyItem(nullValue()));
    }

    @Test
    void recordWithoutLiveDataIsTimetableOnly() {
        QuarkusTransaction.requiringNew().run(() -> record("late-test-19", SCHOOL, "06:52", null, "06:55", null));
        given().get("/api/me/lateness/" + matched).then().statusCode(200)
                .body("connection.delayMinutes", nullValue())
                .body("connection.source", equalTo("TIMETABLE"));
    }

    @Test
    void showsTheActiveAppealOnly() {
        Instant now = Instant.parse("2026-12-07T10:00:00Z");
        QuarkusTransaction.requiringNew().run(() -> {
            long rec = DelayRecord.<DelayRecord>find("tripId", "late-test-19").firstResult().id;
            appeal(rec, "revoked", now.minusSeconds(3600), now.plusSeconds(3600), now.minusSeconds(60));
            appeal(rec, "expired", now.minusSeconds(7200), now.minusSeconds(1), null);
            appeal(rec, "active", now.minusSeconds(600), now.plus(java.time.Duration.ofDays(30)), null);
        });
        given().get("/api/me/lateness/" + matched).then().statusCode(200)
                .body("appeal.createdAt", equalTo("2026-12-07T10:50:00+01:00"))
                .body("appeal.expiresAt", equalTo("2027-01-06T11:00:00+01:00"));
        given().get("/api/me/lateness").then().statusCode(200)
                .body("entries[1].appeal.id", notNullValue())
                .body("entries[0].appeal", nullValue());
    }

    private void appeal(long record, String token, Instant created, Instant expires, Instant revoked) {
        DelayAppeal a = new DelayAppeal();
        a.studentId = lena;
        a.latenessEntryId = matched;
        a.delayRecordId = record;
        a.tokenHash = AppealTokens.hash(token);
        a.createdAt = created;
        a.expiresAt = expires;
        a.revokedAt = revoked;
        a.persist();
    }
}
