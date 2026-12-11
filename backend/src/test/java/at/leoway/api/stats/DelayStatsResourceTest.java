package at.leoway.api.stats;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

import at.leoway.api.domain.DelayRecord;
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

@QuarkusTest
@TestSecurity(user = "stats-reader", roles = Roles.STUDENT)
class DelayStatsResourceTest {
    private static final String API = "/api/stats/connections";
    @Inject DelayStatsResource resource;

    @BeforeEach
    void seed() {
        resource.useClock(Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC));
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    record("a", "19", "60501780", "2026-11-30T06:31:00Z", 1, null, 120);
                    record("a", "19", "60501780", "2026-11-30T06:31:00Z", 7, null, 60);
                    record("b", "19", "60501780", "2026-12-01T06:31:00Z", 3, null, 60);
                    record("c", "19", "60501780", "2026-12-02T06:31:00Z", null, null, 60);
                    record("d", "19", "60501780", "2026-12-03T06:31:00Z", 20, "TRIP_CANCELLED", 60);
                    record("e", "3", "60500120", "2026-12-01T06:39:00Z", 9, null, 60);
                    record("out", "19", "60501780", "2026-10-01T05:31:00Z", 40, null, 60);
                    record("upcoming", "19", "60501780", "2026-12-07T10:01:00Z", 0, null, 120);
                });
    }

    @AfterEach
    void clean() {
        resource.useClock(Clock.systemUTC());
        QuarkusTransaction.requiringNew()
                .run(() -> DelayRecord.delete("tripId like 'stats-test-%'"));
    }

    @Test
    void ranksRunsUsingLatestDelayAndCountsWeekdays() {
        given().get(API)
                .then()
                .statusCode(200)
                .body("from", equalTo("2026-11-10"))
                .body("to", equalTo("2026-12-07"))
                .body("lateAfterMinutes", equalTo(3))
                .body("line", nullValue())
                .body("lines", contains("19", "3"))
                .body("connections.line", contains("3", "19"))
                .body("connections[1].plannedTime", equalTo("07:31"))
                .body("connections[1].summary.recordedRuns", equalTo(4))
                .body("connections[1].summary.measuredRuns", equalTo(2))
                .body("connections[1].summary.lateRuns", equalTo(1))
                .body("connections[1].summary.latePercent", equalTo(50.0f))
                .body("connections[1].summary.averageDelay", equalTo(5.0f))
                .body("connections[1].summary.p90Delay", equalTo(6.6f))
                .body("connections[1].summary.typicalLateDelay", equalTo(7.0f))
                .body("connections[1].weekdays.day", contains(1, 2, 3, 4))
                .body("connections[1].weekdays[1].summary.latePercent", equalTo(0.0f))
                .body("connections[1].weekdays[2].summary.latePercent", nullValue());
    }

    @Test
    void csvUsesTheSameDatesStopAndFigures() {
        String csv =
                given().queryParam("from", "2026-11-30")
                        .queryParam("to", "2026-12-01")
                        .queryParam("stop", "60501780")
                        .get(API + "/csv")
                        .then()
                        .statusCode(200)
                        .header("Content-Disposition", containsString("connection-statistics.csv"))
                        .contentType(containsString("text/csv"))
                        .extract()
                        .asString();
        assertTrue(
                csv.contains(
                        "2026-11-30,2026-12-01,\"60501780\",\"Limesstraße\",\"19\",07:31,,3,2,2,1,50.0,5.0,6.6,7.0"));
        assertTrue(csv.contains("07:31,1,3,1,1,1,100.0,7.0,7.0"));
        assertFalse(csv.contains("60500120"));
        assertFalse(csv.contains("stats-test-"));
    }

    @Test
    void sortOrderMatchesInTheReportAndCsv() {
        given().queryParam("sort", "late")
                .get(API)
                .then()
                .statusCode(200)
                .body("connections.line", contains("19", "3"));
        String csv =
                given().queryParam("sort", "late")
                        .get(API + "/csv")
                        .then()
                        .statusCode(200)
                        .extract()
                        .asString();
        assertTrue(csv.indexOf("\"19\",07:31") < csv.indexOf("\"3\",07:39"));
        given().queryParam("sort", "unknown").get(API).then().statusCode(400);
    }

    @Test
    void lineFilterIsSharedByTheReportAndCsv() {
        var dates = given().queryParam("from", "2026-11-30").queryParam("to", "2026-12-01");
        given().spec(dates)
                .queryParam("line", "19")
                .get(API)
                .then()
                .statusCode(200)
                .body("line", equalTo("19"))
                .body("lines", contains("19", "3"))
                .body("connections.line", contains("19"))
                .body("connections[0].summary.latePercent", equalTo(50.0f));
        String csv =
                given().spec(dates)
                        .queryParam("line", "19")
                        .get(API + "/csv")
                        .then()
                        .statusCode(200)
                        .extract()
                        .asString();
        assertTrue(csv.contains("\"19\",07:31,,3,2,2,1,50.0,5.0,6.6"));
        assertFalse(csv.contains("\"3\",07:39"));

        given().spec(dates)
                .queryParam("line", "19")
                .queryParam("stop", "60500120")
                .get(API)
                .then()
                .statusCode(200)
                .body("connections", empty())
                .body("line", equalTo("19"))
                .body("lines", contains("19", "3"));
        assertEquals(
                1,
                given().spec(dates)
                        .queryParam("line", "19")
                        .queryParam("stop", "60500120")
                        .get(API + "/csv")
                        .then()
                        .statusCode(200)
                        .extract()
                        .asString()
                        .lines()
                        .count());
    }

    @Test
    void handlesEmptyPeriodsAndRejectsBadFilters() {
        given().queryParam("from", "2026-03-01")
                .queryParam("to", "2026-03-01")
                .get(API)
                .then()
                .statusCode(200)
                .body("connections", empty());
        given().queryParam("from", "2026-02-30").get(API).then().statusCode(400);
        given().queryParam("from", "2026-12-02")
                .queryParam("to", "2026-12-01")
                .get(API + "/csv")
                .then()
                .statusCode(400);
        given().queryParam("stop", "invalid stop").get(API).then().statusCode(400);
        given().queryParam("line", "x".repeat(61)).get(API).then().statusCode(400);
    }

    @Test
    @TestSecurity
    void anonymousRequestsCannotReadStatisticsOrCsv() {
        given().get(API).then().statusCode(401);
        given().get(API + "/csv").then().statusCode(401);
    }

    private static void record(
            String id,
            String line,
            String stop,
            String time,
            Integer delay,
            String status,
            long secondsBefore) {
        DelayRecord row = new DelayRecord();
        row.tripId = "stats-test-" + id;
        row.source = "linz-ag";
        row.line = line;
        row.stopId = stop;
        row.plannedAt = Instant.parse(time);
        row.serviceDate = LocalDate.parse(time.substring(0, 10));
        row.collectedAt = row.plannedAt.minusSeconds(secondsBefore);
        row.reportedDelay = delay;
        row.tripStatus = status;
        row.persist();
    }
}
