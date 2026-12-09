package at.leoway.api.appeal;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** POST /api/me/lateness/{id}/appeal and DELETE /api/me/appeals/{id} (#136). */
@QuarkusTest
@TestSecurity(user = "appeal-anna", roles = Roles.STUDENT)
class AppealResourceTest {
    static final String HOME = "60501720";
    static final String SCHOOL = "60500120";
    static final LocalDate DAY = LocalDate.of(2026, 12, 2);

    long anna;
    long ben;
    long appealable;
    long onTime;
    long benEntry;

    @BeforeEach
    void seed() {
        QuarkusTransaction.requiringNew().run(() -> {
            anna = student("appeal-anna");
            ben = student("appeal-ben");
            for (long s : new long[] {anna, ben}) {
                SavedRoute r = new SavedRoute();
                r.studentId = s;
                r.homeStopId = HOME;
                r.schoolStopId = SCHOOL;
                r.walkToStopMinutes = 4;
                r.walkToSchoolMinutes = 5;
                r.bufferMinutes = 5;
                r.persist();
            }
            // Lesson 08:00 Vienna (07:00Z), arrived 7 min late; trip planned at the school stop 07:52 Vienna, 7 min late.
            appealable = entry(anna, "07:07");
            benEntry = entry(ben, "07:07");
            record("appeal-test-19", "06:52", 7);
            // 4.12.: on-time trip.
            onTime = entry(anna, LocalDate.of(2026, 12, 4), "07:07");
        });
    }

    static long student(String name) {
        Student s = new Student();
        s.username = name;
        s.persist();
        return s.id;
    }

    static long entry(long student, String endZ) {
        return entry(student, DAY, endZ);
    }

    static long entry(long student, LocalDate day, String endZ) {
        LatenessEntry e = new LatenessEntry();
        e.studentId = student;
        e.lessonDate = day;
        e.startAt = Instant.parse(day + "T07:00:00Z");
        e.endAt = Instant.parse(day + "T" + endZ + ":00Z");
        e.persist();
        return e.id;
    }

    static void record(String trip, String plannedZ, Integer delay) {
        record(trip, DAY, plannedZ, delay);
    }

    static void record(String trip, LocalDate day, String plannedZ, Integer delay) {
        DelayRecord r = new DelayRecord();
        r.source = "linz-ag";
        r.tripId = trip;
        r.line = "19";
        r.stopId = SCHOOL;
        r.bay = "1";
        r.serviceDate = day;
        r.plannedAt = Instant.parse(day + "T" + plannedZ + ":00Z");
        r.reportedDelay = delay;
        r.collectedAt = r.plannedAt;
        r.persist();
    }

    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> {
            Student.delete("username in ?1", List.of("appeal-anna", "appeal-ben"));
            DelayRecord.delete("tripId like 'appeal-test-%'");
        });
    }

    @Test
    void createsTheAppealWithADraftAndStoresOnlyTheHash() {
        String url = given().post("/api/me/lateness/" + appealable + "/appeal").then().statusCode(201)
                .body("id", notNullValue())
                .body("expiresAt", notNullValue())
                .body("verifyUrl", startsWith("http://localhost:4200/verify/"))
                .body("subject", equalTo("Delay appeal: late on Wednesday 2 December 2026"))
                .body("body", containsString("I was marked 7 min late on Wednesday 2 December 2026 (lesson at 08:00)."))
                .body("body", containsString("line 19 at Meixnerkreuzung was planned for 07:52 and was 7 min late"))
                .body("body", containsString(" recorded by LeoWay"))
                .extract().path("verifyUrl");
        String token = url.substring(url.lastIndexOf('/') + 1);
        DelayAppeal stored = QuarkusTransaction.requiringNew().call(
                () -> DelayAppeal.<DelayAppeal>find("latenessEntryId", appealable).firstResult());
        assertNotNull(stored);
        assertEquals(anna, stored.studentId);
        assertTrue(java.util.Arrays.equals(AppealTokens.hash(token), stored.tokenHash));
        assertEquals(java.time.Duration.ofDays(30), java.time.Duration.between(stored.createdAt, stored.expiresAt));
        given().get("/api/me/lateness/" + appealable).then().statusCode(200)
                .body("appealable", equalTo(true))
                .body("appeal.id", equalTo((int) (long) stored.id));
    }

    @Test
    void aSecondDraftRevokesTheFirst() {
        int first = given().post("/api/me/lateness/" + appealable + "/appeal").then().statusCode(201)
                .extract().path("id");
        int second = given().post("/api/me/lateness/" + appealable + "/appeal").then().statusCode(201)
                .extract().path("id");
        assertTrue(second != first);
        assertNotNull(QuarkusTransaction.requiringNew().call(() -> DelayAppeal.<DelayAppeal>findById((long) first))
                .revokedAt);
        assertNull(QuarkusTransaction.requiringNew().call(() -> DelayAppeal.<DelayAppeal>findById((long) second))
                .revokedAt);
        given().get("/api/me/lateness/" + appealable).then().body("appeal.id", equalTo(second));
    }

    @Test
    void entryWithoutExplainingDelayIs409() {
        given().post("/api/me/lateness/" + onTime + "/appeal").then().statusCode(409)
                .body("message", equalTo("No recorded delay explains this lateness entry."));
        given().get("/api/me/lateness/" + onTime).then().body("appealable", equalTo(false))
                .body("appeal", nullValue());
    }

    @Test
    void missingEntryIs404() {
        given().post("/api/me/lateness/999999999/appeal").then().statusCode(404);
    }

    @Test
    void anotherStudentsEntryIs404() {
        given().post("/api/me/lateness/" + benEntry + "/appeal").then().statusCode(404);
        assertEquals(0, (long) QuarkusTransaction.requiringNew().call(() -> DelayAppeal.count("studentId", ben)));
    }

    @Test
    void revokingIsIdempotentAndEndsTheActiveAppeal() {
        int id = given().post("/api/me/lateness/" + appealable + "/appeal").then().statusCode(201)
                .extract().path("id");
        given().delete("/api/me/appeals/" + id).then().statusCode(204);
        given().delete("/api/me/appeals/" + id).then().statusCode(204);
        given().get("/api/me/lateness/" + appealable).then().body("appeal", nullValue())
                .body("appealable", equalTo(true));
        given().delete("/api/me/appeals/999999999").then().statusCode(404);
    }

    @Test
    void anotherStudentsAppealIs404AndStaysActive() {
        long benAppeal = QuarkusTransaction.requiringNew().call(() -> {
            DelayAppeal a = new DelayAppeal();
            a.studentId = ben;
            a.latenessEntryId = benEntry;
            a.delayRecordId = DelayRecord.<DelayRecord>find("tripId", "appeal-test-19").firstResult().id;
            a.tokenHash = AppealTokens.hash("ben-token");
            a.createdAt = Instant.now();
            a.expiresAt = a.createdAt.plusSeconds(3600);
            a.persist();
            return a.id;
        });
        given().delete("/api/me/appeals/" + benAppeal).then().statusCode(404);
        assertNull(QuarkusTransaction.requiringNew().call(() -> DelayAppeal.<DelayAppeal>findById(benAppeal))
                .revokedAt);
    }

    @Test
    void deletingTheStudentRemovesTheirAppeals() {
        given().post("/api/me/lateness/" + appealable + "/appeal").then().statusCode(201);
        assertEquals(1, (long) QuarkusTransaction.requiringNew().call(() -> DelayAppeal.count("studentId", anna)));
        QuarkusTransaction.requiringNew().run(() -> Student.deleteById(anna));
        assertEquals(0, (long) QuarkusTransaction.requiringNew().call(() -> DelayAppeal.count("studentId", anna)));
    }

    @Test
    @TestSecurity(user = "appeal-anna", roles = "admin")
    void studentRoleIsRequired() {
        given().post("/api/me/lateness/" + appealable + "/appeal").then().statusCode(403);
        given().delete("/api/me/appeals/1").then().statusCode(403);
    }
}
