package at.leoway.api.appeals;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.domain.SavedRoute;
import at.leoway.api.domain.Student;
import at.leoway.api.security.Roles;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Delay appeals (#136, F07, A07): draft, revoke, verify, and only for the student's own entries (S02). */
@QuarkusTest
@TestSecurity(user = "mia", roles = Roles.STUDENT)
class AppealResourceTest {
    static final String HOME = "60501720";
    static final String SCHOOL = "60500120";
    static final LocalDate DAY = LocalDate.of(2026, 12, 2);
    static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @Inject
    AppealService appeals;

    long mia;
    long matched;
    long unexplained;
    long unmatched;
    long otherEntry;
    long otherAppeal;

    @BeforeEach
    void seed() {
        use(Clock.fixed(NOW, ZoneOffset.UTC));
        QuarkusTransaction.requiringNew().run(() -> {
            mia = student("mia");
            long other = student("mia-other");
            route(mia);
            route(other);
            // 2.12.: lesson 08:00 Vienna, arrived 08:13; line 19 planned 07:52 at the school stop, 11 min late.
            matched = entry(mia, DAY, "07:00", "07:13");
            // 3.12.: 30 min late, the 4-minute delay doesn't explain it.
            unexplained = entry(mia, DAY.plusDays(1), "07:00", "07:30");
            // 4.12.: nothing recorded.
            unmatched = entry(mia, DAY.plusDays(2), "07:00", "07:05");
            otherEntry = entry(other, DAY, "07:00", "07:13");
            long row = record("appeal-test-19", DAY, "06:52", 11, "06:58");
            record("appeal-test-19b", DAY.plusDays(1), "06:52", 4, "06:58");
            DelayAppeal a = new DelayAppeal();
            a.studentId = other;
            a.latenessEntryId = otherEntry;
            a.delayRecordId = row;
            a.atSchool = true;
            a.tokenHash = AppealTokens.hash(AppealTokens.create());
            a.createdAt = NOW;
            a.expiresAt = NOW.plus(Duration.ofDays(30));
            a.persist();
            otherAppeal = a.id;
        });
    }

    void use(Clock c) {
        appeals.useClock(c);
    }

    static long student(String name) {
        Student s = new Student();
        s.username = name;
        s.persist();
        return s.id;
    }

    static void route(long student) {
        SavedRoute r = new SavedRoute();
        r.studentId = student;
        r.homeStopId = HOME;
        r.schoolStopId = SCHOOL;
        r.walkToStopMinutes = 4;
        r.walkToSchoolMinutes = 5;
        r.bufferMinutes = 5;
        r.persist();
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

    static long record(String trip, LocalDate day, String plannedZ, int delay, String collectedZ) {
        DelayRecord r = new DelayRecord();
        r.source = "linz-ag";
        r.tripId = trip;
        r.line = "19";
        r.stopId = SCHOOL;
        r.bay = "1";
        r.serviceDate = day;
        r.plannedAt = Instant.parse(day + "T" + plannedZ + ":00Z");
        r.reportedDelay = delay;
        r.collectedAt = Instant.parse(day + "T" + collectedZ + ":00Z");
        r.persist();
        return r.id;
    }

    @AfterEach
    void clean() {
        use(Clock.systemUTC());
        QuarkusTransaction.requiringNew().run(() -> {
            Student.delete("username in ?1", List.of("mia", "mia-other"));
            DelayRecord.delete("tripId like 'appeal-test-%'");
        });
    }

    static String token(String verifyUrl) {
        return verifyUrl.substring(verifyUrl.lastIndexOf('/') + 1);
    }

    @Test
    void draftsAnEmailWithTheDelayAndAWorkingLink() {
        JsonPath draft = given().post("/api/me/lateness/" + matched + "/appeal").then().statusCode(200)
                .body("verifyUrl", matchesPattern("https://leoway\\.test/verify/[A-Za-z0-9_-]{43}"))
                .body("expiresAt", equalTo("2027-01-06T11:00:00+01:00"))
                .body("subject", equalTo("Delay appeal: late on Wednesday 2 December 2026"))
                .body("body", containsString("marked 13 min late for my first lesson (lesson at 08:00, arrived at 08:13)"))
                .body("body", containsString("line 19, arrival at Meixnerkreuzung planned at 07:52, expected at 08:03, "
                        + "11 min late (recorded by LeoWay at 07:58)"))
                .body("body", containsString("valid until 6 January 2027"))
                .extract().jsonPath();
        String url = draft.getString("verifyUrl");
        assertTrue(draft.getString("body").contains(url));

        DelayAppeal stored = QuarkusTransaction.requiringNew().call(() -> DelayAppeal.findById(draft.getLong("id")));
        assertFalse(Arrays.equals(stored.tokenHash, token(url).getBytes()), "only the hash is stored");
        assertTrue(Arrays.equals(stored.tokenHash, AppealTokens.hash(token(url))));

        given().get("/api/me/lateness/" + matched).then().statusCode(200)
                .body("appealable", equalTo(true))
                .body("appeal.id", equalTo(draft.getInt("id")));
    }

    @Test
    void noAppealWithoutAFittingDelay() {
        given().post("/api/me/lateness/" + unexplained + "/appeal").then().statusCode(409)
                .body("errors[0]", equalTo("No recorded delay explains this lateness entry."));
        given().post("/api/me/lateness/" + unmatched + "/appeal").then().statusCode(409);
        given().get("/api/me/lateness/" + matched).then().statusCode(200).body("appealable", equalTo(true));
        given().get("/api/me/lateness/" + unexplained).then().statusCode(200).body("appealable", equalTo(false));
        given().get("/api/me/lateness/" + unmatched).then().statusCode(200).body("appealable", equalTo(false));
    }

    @Test
    void otherStudentsEntriesAndAppealsLookMissing() {
        given().post("/api/me/lateness/" + otherEntry + "/appeal").then().statusCode(404);
        given().post("/api/me/lateness/999999999/appeal").then().statusCode(404);
        given().delete("/api/me/appeals/" + otherAppeal).then().statusCode(404);
        DelayAppeal untouched = QuarkusTransaction.requiringNew().call(() -> DelayAppeal.findById(otherAppeal));
        assertEquals(null, untouched.revokedAt);
    }

    @Test
    void revokedAndReplacedLinksAreNotValid() {
        JsonPath first = given().post("/api/me/lateness/" + matched + "/appeal").then().statusCode(200)
                .extract().jsonPath();
        JsonPath second = given().post("/api/me/lateness/" + matched + "/appeal").then().statusCode(200)
                .extract().jsonPath();
        given().get("/api/appeals/verify/" + token(first.getString("verifyUrl"))).then().statusCode(404);
        given().get("/api/appeals/verify/" + token(second.getString("verifyUrl"))).then().statusCode(200);

        given().delete("/api/me/appeals/" + second.getLong("id")).then().statusCode(204);
        given().delete("/api/me/appeals/" + second.getLong("id")).then().statusCode(204);
        given().get("/api/appeals/verify/" + token(second.getString("verifyUrl"))).then().statusCode(404)
                .body("errors[0]", equalTo("Link not valid"));
        given().get("/api/me/lateness/" + matched).then().statusCode(200).body("appeal", nullValue());
    }
}
