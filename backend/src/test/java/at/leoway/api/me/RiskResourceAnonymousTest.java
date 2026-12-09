package at.leoway.api.me;

import static io.restassured.RestAssured.given;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/** The risk endpoints are for logged-in students only (S02, #138). */
@QuarkusTest
class RiskResourceAnonymousTest {
    @Test
    void anonymousIsRejected() {
        given().get("/api/me/risk").then().statusCode(401);
        given().post("/api/me/risk/buffer").then().statusCode(401);
    }
}
