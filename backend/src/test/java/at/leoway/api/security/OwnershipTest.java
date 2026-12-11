package at.leoway.api.security;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import at.leoway.api.domain.AlertChannel;
import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.DelayWarning;
import at.leoway.api.domain.DeletedAccount;
import at.leoway.api.domain.FirstLessonCache;
import at.leoway.api.domain.LastLessonCache;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.domain.SavedRoute;
import at.leoway.api.domain.Student;
import at.leoway.api.domain.WebUntisCredential;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A13: users, including admins, only reach their own private records; deletion removes private
 * data.
 */
@QuarkusTest
class OwnershipTest {
    long annaRoute;
    long benRoute;
    long benId;
    long benLateness;
    Long sharedDelay;

    @BeforeEach
    void seed() {
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    annaRoute = route(student("anna").id);
                    Student ben = student("ben");
                    benId = ben.id;
                    benRoute = route(ben.id);

                    WebUntisCredential key = new WebUntisCredential();
                    key.studentId = ben.id;
                    key.webUntisUsername = "ben.untis";
                    key.encryptedAccessKey = new byte[] {9};
                    key.keyVersion = 1;
                    key.persist();

                    LatenessEntry late = new LatenessEntry();
                    late.studentId = ben.id;
                    late.lessonDate = LocalDate.of(2026, 11, 4);
                    late.startAt = Instant.parse("2026-11-04T07:00:00Z");
                    late.endAt = Instant.parse("2026-11-04T07:10:00Z");
                    late.persist();
                    benLateness = late.id;
                });
    }

    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    Student.delete("username in ('anna', 'ben')");
                    DeletedAccount.deleteById(benId);
                    if (sharedDelay != null) {
                        DelayRecord.deleteById(sharedDelay);
                    }
                });
    }

    @Test
    @TestSecurity(user = "anna", roles = Roles.STUDENT)
    void studentSeesOwnRoute() {
        given().get("/api/me/routes/" + annaRoute)
                .then()
                .statusCode(200)
                .body("id", equalTo((int) annaRoute));
        given().get("/api/me/routes").then().statusCode(200).body("$", hasSize(1));
    }

    @Test
    @TestSecurity(user = "anna", roles = Roles.STUDENT)
    void otherStudentsRouteLooksMissing() {
        given().get("/api/me/routes/" + benRoute).then().statusCode(404);
        given().delete("/api/me/routes/" + benRoute).then().statusCode(404);
        assertEquals(
                1, QuarkusTransaction.requiringNew().call(() -> SavedRoute.count("id", benRoute)));
    }

    @Test
    @TestSecurity(user = "anna", roles = Roles.STUDENT)
    void studentCannotUseAdminEndpoints() {
        given().get("/api/admin/feeds").then().statusCode(403);
    }

    @Test
    @TestSecurity(
            user = "anna",
            roles = {Roles.STUDENT, Roles.ADMIN})
    void adminSeesFeedsAndOwnDataOnly() {
        given().get("/api/admin/feeds").then().statusCode(200);
        given().get("/api/me").then().statusCode(200);
        given().get("/api/me/routes/" + annaRoute).then().statusCode(200);
        given().get("/api/me/routes/" + benRoute).then().statusCode(404);
    }

    @Test
    void anonymousIsRejected() {
        given().get("/api/me").then().statusCode(401);
        given().get("/api/admin/feeds").then().statusCode(401);
    }

    @Test
    @TestSecurity(user = "ghost", roles = Roles.STUDENT)
    void loginWithoutAccountIsForbidden() {
        given().get("/api/me").then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "ben", roles = Roles.STUDENT)
    void deletingTheAccountRemovesPrivateData() {
        QuarkusTransaction.requiringNew().run(this::addPrivateData);
        given().get("/api/me").then().statusCode(200).body("username", equalTo("ben"));
        given().delete("/api/me").then().statusCode(204);

        QuarkusTransaction.requiringNew()
                .run(() -> {
                    assertEquals(0, Student.count("id", benId));
                    assertEquals(0, WebUntisCredential.count("studentId", benId));
                    assertEquals(0, SavedRoute.count("studentId", benId));
                    assertEquals(0, LatenessEntry.count("studentId", benId));
                    assertEquals(0, AlertChannel.count("studentId", benId));
                    assertEquals(0, DelayAppeal.count("studentId", benId));
                    assertEquals(0, DelayWarning.count("studentId", benId));
                    assertEquals(0, FirstLessonCache.count("studentId", benId));
                    assertEquals(0, LastLessonCache.count("studentId", benId));
                    assertNotNull(DelayRecord.findById(sharedDelay));
                    assertNotNull(SavedRoute.findById(annaRoute));
                    DeletedAccount gone = DeletedAccount.findById(benId);
                    assertNotNull(gone, "kept for backup restores (#55)");
                });
        given().get("/api/me").then().statusCode(403);
    }

    private void addPrivateData() {
        Instant time = Instant.parse("2026-11-04T07:00:00Z");
        DelayRecord delay = new DelayRecord();
        delay.source = "ownership-test";
        delay.tripId = "shared-trip";
        delay.line = "3";
        delay.stopId = "1";
        delay.serviceDate = LocalDate.of(2026, 11, 4);
        delay.plannedAt = time;
        delay.collectedAt = time;
        delay.persist();
        sharedDelay = delay.id;

        DelayAppeal appeal = new DelayAppeal();
        appeal.studentId = benId;
        appeal.latenessEntryId = benLateness;
        appeal.delayRecordId = sharedDelay;
        appeal.tokenHash = new byte[32];
        appeal.createdAt = time;
        appeal.expiresAt = time.plusSeconds(60);
        appeal.persist();

        DelayWarning warning = new DelayWarning();
        warning.studentId = benId;
        warning.lessonStart = time;
        warning.atSchool = time.plusSeconds(600);
        warning.line = delay.line;
        warning.tripId = delay.tripId;
        warning.plannedDeparture = time;
        warning.minutesLate = 10;
        warning.sentAt = time;
        warning.persist();

        for (AlertChannel.Kind kind : AlertChannel.Kind.values()) {
            AlertChannel channel = new AlertChannel();
            channel.studentId = benId;
            channel.kind = kind;
            channel.encryptedTarget = new byte[] {1};
            channel.keyVersion = 1;
            channel.persist();
        }

        FirstLessonCache first = new FirstLessonCache();
        first.studentId = benId;
        first.syncedAt = time;
        first.persist();

        LastLessonCache last = new LastLessonCache();
        last.studentId = benId;
        last.lessonDate = delay.serviceDate;
        last.syncedAt = time;
        last.persist();
    }

    private static Student student(String username) {
        Student s = new Student();
        s.username = username;
        s.persist();
        return s;
    }

    private static long route(long studentId) {
        SavedRoute r = new SavedRoute();
        r.studentId = studentId;
        r.homeStopId = "1";
        r.schoolStopId = "60501780";
        r.walkToStopMinutes = 4;
        r.walkToSchoolMinutes = 6;
        r.persist();
        return r.id;
    }
}
