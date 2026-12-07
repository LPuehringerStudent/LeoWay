package at.leoway.api.alerts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.mailer.MockMailbox;
import io.quarkus.mailer.Mailer;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Which addresses are accepted, what is sent, and how SMTP failures map to Rejected and Unavailable (#120). */
@QuarkusTest
class EmailSenderTest {
    static final String ADDRESS = "Max.Muster@example.com";

    @Inject
    EmailSender sender;

    @Inject
    MockMailbox mailbox;

    @BeforeEach
    void clear() {
        mailbox.clear();
    }

    @Test
    void stripsAndLowercasesOnlyTheDomain() {
        assertEquals("Max.Muster+x@school.example", sender.parseTarget("  Max.Muster+x@School.EXAMPLE \t"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "   ", "no-at-sign.example", "a@b", "@example.com", "a@", "a b@example.com",
        "a@example.com\r\nBcc: x@example.com", "a@example.com\n", "a@example.com, b@example.com",
        "a@example.com b@example.com", "\"a b\"@example.com", "Max <a@example.com>", "a@@example.com",
        "a@exam_ple.com", "a@-example.com", "a@example..com", ".a@example.com", "a..b@example.com", "a.@example.com",
    })
    void rejectsEverythingElse(String input) {
        var e = assertThrows(AlertSender.InvalidTarget.class, () -> sender.parseTarget(input));
        assertFalse(e.getMessage().contains("example"));
    }

    @Test
    void rejectsNull() {
        assertThrows(AlertSender.InvalidTarget.class, () -> sender.parseTarget(null));
    }

    @Test
    void rejectsTooLong() {
        String over = "a".repeat(64) + "@" + ("b".repeat(61) + ".").repeat(3) + "example.com";
        assertTrue(over.length() > EmailSender.MAX_LENGTH);
        var e = assertThrows(AlertSender.InvalidTarget.class, () -> sender.parseTarget(over));
        assertFalse(e.getMessage().contains("bbbb"));
    }

    @Test
    void sendsPlainTextFromTheConfiguredAddress() {
        sender.send(ADDRESS, "Your bus is 5 minutes late.");
        var sent = mailbox.getMessagesSentTo(ADDRESS);
        assertEquals(1, sent.size());
        assertEquals("leoway@test.invalid", sent.get(0).getFrom());
        assertEquals("LeoWay alert", sent.get(0).getSubject());
        assertEquals("Your bus is 5 minutes late.", sent.get(0).getText());
        assertEquals(1, mailbox.getTotalMessagesSent());
    }

    @ParameterizedTest
    @ValueSource(strings = {"550", "551", "552", "553", "554"})
    void permanentRefusalIsRejected(String code) {
        var e = assertThrows(AlertSender.Rejected.class, () -> failing(new IllegalStateException(
                "recipient " + ADDRESS + " refused: " + code + " 5.1.1 <" + ADDRESS + ">: user unknown")).send(ADDRESS, "m"));
        assertFalse(e.getMessage().contains(ADDRESS));
        assertEquals("SMTP refused the recipient: " + code, e.getMessage());
    }

    @Test
    void refusalInsideACauseIsFound() {
        assertThrows(AlertSender.Rejected.class, () -> failing(
                new RuntimeException("send failed", new IllegalStateException("550 no such user " + ADDRESS))).send(ADDRESS, "m"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"421 service not available", "450 mailbox busy", "452 insufficient storage",
        "535 authentication failed", "530 authentication required", "500 syntax error", "no code at all"})
    void otherFailuresAreUnavailable(String text) {
        var e = assertThrows(AlertSender.Unavailable.class,
                () -> failing(new IllegalStateException(text + " " + ADDRESS)).send(ADDRESS, "m"));
        assertFalse(e.getMessage().contains(ADDRESS));
    }

    @Test
    void connectionFailureIsUnavailable() {
        var e = assertThrows(AlertSender.Unavailable.class,
                () -> failing(new IOException("Connection refused: smtp.example.com/10.0.0.1:587 for " + ADDRESS)).send(ADDRESS, "m"));
        assertFalse(e.getMessage().contains(ADDRESS));
        assertFalse(e.getMessage().contains("smtp.example.com"));
    }

    /** MockMailbox can't simulate refusals, so a Mailer that fails like the Vert.x client stands in for the server. */
    private EmailSender failing(Throwable failure) {
        var s = new EmailSender();
        s.mailer = new Mailer() {
            @Override
            public void send(io.quarkus.mailer.Mail... mails) {
                if (failure instanceof RuntimeException r) throw r;
                throw new RuntimeException(failure);
            }
        };
        return s;
    }
}
