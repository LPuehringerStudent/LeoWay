package at.leoway.api.appeals;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.domain.Student;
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
 * The form teacher's verification link (#136, F07, S03): no login, only the delay record, "Link not
 * valid" else.
 */
@QuarkusTest
@TestSecurity
class VerifyResourceTest {
    static final LocalDate DAY = LocalDate.of(2026, 12, 2);
    static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @Inject AppealService appeals;

    long entry;
    String token;

    @BeforeEach
    void seed() {
        appeals.useClock(Clock.fixed(NOW, ZoneOffset.UTC));
        token = AppealTokens.create();
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    Student s = new Student();
                    s.username = "noah";
                    s.persist();
                    entry = AppealResourceTest.entry(s.id, DAY, "07:00", "07:13");
                    long row =
                            AppealResourceTest.record("verify-test-19", DAY, "06:52", 11, "06:58");
                    DelayAppeal a = new DelayAppeal();
                    a.studentId = s.id;
                    a.latenessEntryId = entry;
                    a.delayRecordId = row;
                    a.atSchool = true;
                    a.tokenHash = AppealTokens.hash(token);
                    a.createdAt = NOW;
                    a.expiresAt = NOW.plus(Duration.ofDays(30));
                    a.persist();
                });
    }

    @AfterEach
    void clean() {
        appeals.useClock(Clock.systemUTC());
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    Student.delete("username", "noah");
                    DelayRecord.delete("tripId like 'verify-test-%'");
                });
    }

    @Test
    void showsOnlyTheDelayRecordWithoutLogin() {
        given().get("/api/appeals/verify/" + token)
                .then()
                .statusCode(200)
                .body("line", equalTo("19"))
                .body("stopId", equalTo(AppealResourceTest.SCHOOL))
                .body("stopName", equalTo("Meixnerkreuzung"))
                .body("atSchool", equalTo(true))
                .body("plannedAt", equalTo("2026-12-02T07:52:00+01:00"))
                .body("actualAt", equalTo("2026-12-02T08:03:00+01:00"))
                .body("delayMinutes", equalTo(11))
                .body("feed", equalTo("linz-ag"))
                .body("source", equalTo("PREDICTION"))
                .body("recordedAt", equalTo("2026-12-02T07:58:00+01:00"))
                .body("basis", equalTo("DELAY"))
                .body("cancelled", equalTo(false))
                .body("history", nullValue())
                .body(
                        "keySet()",
                        containsInAnyOrder(
                                "basis",
                                "line",
                                "stopId",
                                "stopName",
                                "atSchool",
                                "plannedAt",
                                "actualAt",
                                "delayMinutes",
                                "cancelled",
                                "feed",
                                "source",
                                "recordedAt",
                                "history"));
    }

    @Test
    void changedAndMalformedLinksAreNotValid() {
        String changed = token.substring(0, 42) + (token.charAt(42) == 'A' ? 'B' : 'A');
        given().get("/api/appeals/verify/" + changed)
                .then()
                .statusCode(404)
                .body("errors[0]", equalTo("Link not valid"));
        given().get("/api/appeals/verify/short")
                .then()
                .statusCode(404)
                .body("errors[0]", equalTo("Link not valid"));
    }

    @Test
    void expiredLinksAreNotValid() {
        appeals.useClock(
                Clock.fixed(NOW.plus(Duration.ofDays(30)).minusSeconds(1), ZoneOffset.UTC));
        given().get("/api/appeals/verify/" + token).then().statusCode(200);
        appeals.useClock(Clock.fixed(NOW.plus(Duration.ofDays(30)), ZoneOffset.UTC));
        given().get("/api/appeals/verify/" + token)
                .then()
                .statusCode(404)
                .body("errors[0]", equalTo("Link not valid"));
    }

    @Test
    void appealsGoAwayWithTheLatenessEntry() {
        QuarkusTransaction.requiringNew().run(() -> LatenessEntry.deleteById(entry));
        given().get("/api/appeals/verify/" + token).then().statusCode(404);
    }

    @Test
    void draftingAndRevokingNeedALogin() {
        given().post("/api/me/lateness/" + entry + "/appeal").then().statusCode(401);
        given().delete("/api/me/appeals/1").then().statusCode(401);
    }
}
