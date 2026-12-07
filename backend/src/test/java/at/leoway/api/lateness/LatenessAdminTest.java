package at.leoway.api.lateness;

import static io.restassured.RestAssured.given;

import at.leoway.api.security.Roles;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import org.junit.jupiter.api.Test;

/** Admins see feeds and health only, no student data (#121). */
@QuarkusTest
class LatenessAdminTest {
    @Test
    @TestSecurity(user = "admin-only", roles = Roles.ADMIN)
    void adminsCannotReadIt() {
        given().get("/api/me/lateness").then().statusCode(403);
    }
}
