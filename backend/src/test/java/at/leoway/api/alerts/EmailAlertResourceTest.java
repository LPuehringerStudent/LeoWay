package at.leoway.api.alerts;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.leoway.api.domain.AlertChannel;
import at.leoway.api.domain.DeletedAccount;
import at.leoway.api.domain.Student;
import at.leoway.api.security.Roles;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.vertx.ext.mail.SMTPException;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * /api/me/alerts/email (#120, F04, S01) with the mock mailbox; refusals and outages come from a
 * stand-in Mailer.
 */
@QuarkusTest
@TestSecurity(user = "erika", roles = Roles.STUDENT)
class EmailAlertResourceTest {
    static final String LOCAL = "erika.secret";
    static final String ADDRESS = LOCAL + "@example.com";
    static final Instant T0 = Instant.parse("2026-11-18T18:00:00Z");

    long erikaId;

    /** What the stand-in Mailer throws; null delivers to the mock mailbox. */
    RuntimeException failure;

    final List<String> logs = new CopyOnWriteArrayList<>();
    final Handler capture =
            new Handler() {
                @Override
                public void publish(LogRecord r) {
                    logs.add(
                            r instanceof ExtLogRecord e ? e.getFormattedMessage() : r.getMessage());
                    for (Throwable t = r.getThrown(); t != null; t = t.getCause()) {
                        logs.add(t.toString());
                    }
                }

                @Override
                public void flush() {}

                @Override
                public void close() {}
            };

    @Inject Alerts alerts;

    @Inject Mailer mailer;

    @Inject MockMailbox mailbox;

    @BeforeEach
    void start() {
        EmailSender sender = new EmailSender();
        sender.mailer =
                new Mailer() {
                    @Override
                    public void send(Mail... mails) {
                        if (failure != null) {
                            throw failure;
                        }
                        mailer.send(mails);
                    }
                };
        QuarkusMock.installMockForType(sender, EmailSender.class);
        mailbox.clear();
        alerts.resetThrottle();
        at(T0);
        erikaId =
                QuarkusTransaction.requiringNew()
                        .call(() -> {
                            Student s = new Student();
                            s.username = "erika";
                            s.persist();
                            return s.id;
                        });
        java.util.logging.Logger.getLogger("").addHandler(capture);
    }

    @AfterEach
    void stop() {
        java.util.logging.Logger.getLogger("").removeHandler(capture);
        alerts.useClock(Clock.systemUTC());
        QuarkusTransaction.requiringNew()
                .run(() -> {
                    Student.delete("username", "erika");
                    DeletedAccount.deleteById(erikaId);
                });
        assertTrue(
                logs.stream().noneMatch(l -> l != null && l.contains(LOCAL)),
                "address in the log: " + logs);
    }

    void at(Instant t) {
        alerts.useClock(Clock.fixed(t, ZoneOffset.UTC));
    }

    static void save(int status) {
        given().contentType(ContentType.JSON)
                .body(Map.of("address", ADDRESS))
                .put("/api/me/alerts/email")
                .then()
                .statusCode(status);
    }

    /** Shaped like a real refusal: the server's reply repeats the address. */
    static RuntimeException refusal() {
        return new CompletionException(
                new SMTPException(
                        "recipient address not accepted",
                        550,
                        List.of("550 <" + ADDRESS + "> unknown"),
                        false));
    }

    @Test
    void savingSendsATestEmailAndStoresTheAddressEncrypted() {
        String res =
                given().contentType(ContentType.JSON)
                        .body(Map.of("address", ADDRESS))
                        .put("/api/me/alerts/email")
                        .then()
                        .statusCode(200)
                        .body("kind", equalTo("EMAIL"))
                        .body("working", equalTo(true))
                        .body("since", notNullValue())
                        .extract()
                        .asString();
        assertFalse(res.contains(LOCAL), "response never contains the address");

        var sent = mailbox.getMailMessagesSentTo(ADDRESS);
        assertEquals(1, sent.size());
        assertEquals(Alerts.TEST_MESSAGE, sent.getFirst().getText());

        byte[] stored =
                QuarkusTransaction.requiringNew()
                        .call(() ->
                                AlertChannel.find(erikaId, AlertChannel.Kind.EMAIL)
                                        .encryptedTarget);
        assertFalse(
                new String(stored, StandardCharsets.ISO_8859_1).contains(LOCAL),
                "stored as ciphertext");

        String list =
                given().get("/api/me/alerts")
                        .then()
                        .statusCode(200)
                        .body("$", hasSize(1))
                        .body("[0].kind", equalTo("EMAIL"))
                        .extract()
                        .asString();
        assertFalse(list.contains(LOCAL));
    }

    @Test
    void invalidAddressIs400AndStoresNothing() {
        given().contentType(ContentType.JSON)
                .body(Map.of("address", LOCAL + "@nodot"))
                .put("/api/me/alerts/email")
                .then()
                .statusCode(400)
                .body("errors", hasItem("email address is not valid"));
        assertEquals(0, mailbox.getTotalMessagesSent());
        given().get("/api/me/alerts").then().body("$", empty());
    }

    @Test
    void refusalOnSaveIs400AndStoresNothing() {
        failure = refusal();
        given().contentType(ContentType.JSON)
                .body(Map.of("address", ADDRESS))
                .put("/api/me/alerts/email")
                .then()
                .statusCode(400)
                .body(
                        "errors",
                        hasItem(
                                "The mail server did not accept this address. "
                                        + "Check it for typos or use another one."));
        given().get("/api/me/alerts").then().body("$", empty());
    }

    @Test
    void outageIs503AndStoresNothing() {
        failure = new IllegalStateException("Connection refused " + ADDRESS);
        save(503);
        given().get("/api/me/alerts").then().body("$", empty());
    }

    @Test
    void aRefusalWhileTestingMarksTheChannelBrokenUntilSavedAgain() {
        save(200);
        failure = refusal();
        at(T0.plusSeconds(60));
        given().post("/api/me/alerts/email/test")
                .then()
                .statusCode(409)
                .body(
                        "errors",
                        hasItem(
                                "The mail server no longer accepts this address. "
                                        + "Enter it again or use another one."));
        given().get("/api/me/alerts")
                .then()
                .body("[0].working", equalTo(false))
                .body("[0].brokenAt", notNullValue());

        failure = null;
        at(T0.plusSeconds(120));
        save(200);
        given().get("/api/me/alerts").then().body("[0].working", equalTo(true));
        assertEquals(1, alerts.notify(erikaId, "Leave by 07:24"));
    }

    @Test
    void aFailedAlertIsLoggedWithoutTheAddress() {
        save(200);
        failure = refusal();
        assertEquals(0, alerts.notify(erikaId, "Leave by 07:24"));
        assertTrue(
                logs.stream().anyMatch(l -> l != null && l.contains("via EMAIL failed")),
                "logged: " + logs);
    }

    @Test
    void testingAndRemovingWorkLikeDiscord() {
        save(200);
        at(T0.plusSeconds(4));
        given().post("/api/me/alerts/email/test").then().statusCode(429).header("Retry-After", "6");
        at(T0.plusSeconds(10));
        given().post("/api/me/alerts/email/test").then().statusCode(200);
        assertEquals(2, mailbox.getMailMessagesSentTo(ADDRESS).size());
        given().delete("/api/me/alerts/email").then().statusCode(204);
        given().get("/api/me/alerts").then().body("$", empty());
    }

    @Test
    void deletingTheAccountDeletesTheEmailChannel() {
        save(200);
        given().delete("/api/me").then().statusCode(204);
        assertNull(
                QuarkusTransaction.requiringNew()
                        .call(() -> AlertChannel.find(erikaId, AlertChannel.Kind.EMAIL)));
    }
}
