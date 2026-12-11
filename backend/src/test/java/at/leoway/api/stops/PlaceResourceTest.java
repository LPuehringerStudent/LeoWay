package at.leoway.api.stops;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

import at.leoway.api.motis.FakeMotis;
import at.leoway.api.security.Roles;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Address search and walks (#126, #127) with the default Linz AG stop finder and recorded MOTIS
 * answers.
 */
@QuarkusTest
@TestSecurity(user = "place-student", roles = Roles.STUDENT)
class PlaceResourceTest {
    FakeMotis motis;
    FakeLinzAg linz;
    @Inject StopFinder finder;

    @BeforeEach
    void setUp() throws Exception {
        motis = new FakeMotis(18768);
        linz = new FakeLinzAg(18766);
        finder.clearCache();
    }

    @AfterEach
    void tearDown() {
        motis.close();
        linz.close();
    }

    @Test
    void stopsComeFirstThenAddresses() {
        var places =
                given().contentType(ContentType.JSON)
                        .body(Map.of("q", "Meixnerkr"))
                        .post("/api/places/search")
                        .then()
                        .statusCode(200)
                        .body("[0].kind", equalTo("STOP"))
                        .body("[0].id", notNullValue())
                        .body(
                                "find { it.kind == 'ADDRESS' }.name",
                                equalTo("Limesstraße 12-14, Leonding"))
                        .body("find { it.kind == 'ADDRESS' }.id", nullValue())
                        .extract()
                        .jsonPath()
                        .getList("kind", String.class);
        assertEquals(
                places.indexOf("ADDRESS"),
                places.lastIndexOf("STOP") + 1,
                "no stop after an address");
        assertTrue(motis.queries.stream().anyMatch(q -> q.contains("type=ADDRESS")));
    }

    @Test
    void motisDownStillListsStops() {
        motis.status = 503;
        given().contentType(ContentType.JSON)
                .body(Map.of("q", "Meixnerkr"))
                .post("/api/places/search")
                .then()
                .statusCode(200)
                .body("kind", everyItem(equalTo("STOP")))
                .body("$", not(empty()));
    }

    @Test
    void bothDownIs503() {
        motis.status = 503;
        linz.close();
        given().contentType(ContentType.JSON)
                .body(Map.of("q", "Meixnerkr"))
                .post("/api/places/search")
                .then()
                .statusCode(503);
    }

    @Test
    void queryIsValidated() {
        given().contentType(ContentType.JSON)
                .body(Map.of("q", "x"))
                .post("/api/places/search")
                .then()
                .statusCode(400)
                .body("errors", hasSize(1));
        given().contentType(ContentType.JSON)
                .body("{}")
                .post("/api/places/search")
                .then()
                .statusCode(400);
    }

    @Test
    void nearbyStopsAreOnFootNearestFirstOnePerStation() {
        var walks =
                given().contentType(ContentType.JSON)
                        .body(Map.of("latitude", 48.2687001, "longitude", 14.2510922))
                        .post("/api/places/nearby-stops")
                        .then()
                        .statusCode(200)
                        .body("$", hasSize(5))
                        .body("[0].name", equalTo("Leonding Reith"))
                        .body("[0].walkMinutes", equalTo(10))
                        .body("[0].id", equalTo("at:44:40239:0:1"))
                        .body("id", everyItem(not(containsString("2026_"))))
                        .extract()
                        .jsonPath()
                        .getList("walkMinutes", Integer.class);
        assertEquals(walks.stream().sorted().toList(), walks);
        assertEquals(
                5,
                given()
                        .contentType(ContentType.JSON)
                        .body(Map.of("latitude", 48.2687001, "longitude", 14.2510922))
                        .post("/api/places/nearby-stops")
                        .jsonPath()
                        .getList("name")
                        .stream()
                        .distinct()
                        .count());
    }

    @Test
    void nearbyStopsValidateThePoint() {
        given().contentType(ContentType.JSON)
                .body(Map.of("latitude", 91, "longitude", 14))
                .post("/api/places/nearby-stops")
                .then()
                .statusCode(400)
                .body("errors", hasSize(1));
        motis.status = 503;
        given().contentType(ContentType.JSON)
                .body(Map.of("latitude", 48.27, "longitude", 14.25))
                .post("/api/places/nearby-stops")
                .then()
                .statusCode(503);
    }

    @Test
    void walkToSchoolFromAStop() {
        given().queryParam("stopId", "60500120")
                .get("/api/stops/walk-to-school")
                .then()
                .statusCode(200)
                .body("minutes", equalTo(13));
        assertTrue(
                motis.queries.stream()
                        .anyMatch(q ->
                                q.startsWith("/api/v1/one-to-many")
                                        && q.contains("many=48.2687001%3B14.2510922")
                                        && q.contains("mode=WALK")));
        given().get("/api/stops/walk-to-school").then().statusCode(400);
        motis.status = 503;
        given().queryParam("stopId", "60500120")
                .get("/api/stops/walk-to-school")
                .then()
                .statusCode(503);
    }

    @Test
    @TestSecurity(user = "nobody")
    void needsStudentRole() {
        given().contentType(ContentType.JSON)
                .body(Map.of("q", "Limes"))
                .post("/api/places/search")
                .then()
                .statusCode(403);
    }
}
