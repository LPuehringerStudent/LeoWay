package at.leoway.api.alerts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.mailer.Mailer;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.ext.mail.SMTPException;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Which addresses are accepted, what is sent, and how SMTP failures map to Rejected and Unavailable
 * (#120).
 */
@QuarkusTest
class EmailSenderTest {
    static final String ADDRESS = "Max.Muster@example.com";

    @Inject EmailSender sender;

    @Inject MockMailbox mailbox;

    @BeforeEach
    void clear() {
        mailbox.clear();
    }

    @Test
    void stripsAndLowercasesOnlyTheDomain() {
        assertEquals(
                "Max.Muster+x@school.example",
                sender.parseTarget("  Max.Muster+x@School.EXAMPLE \t"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "   ",
                "no-at-sign.example",
                "a@b",
                "@example.com",
                "a@",
                "a b@example.com",
                "a@example.com\r\nBcc: x@example.com",
                "a@example.com\n",
                "a@example.com, b@example.com",
                "a@example.com b@example.com",
                "\"a b\"@example.com",
                "Max <a@example.com>",
                "a@@example.com",
                "a@exam_ple.com",
                "a@-example.com",
                "a@example..com",
                ".a@example.com",
                "a..b@example.com",
                "a.@example.com",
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
        // The MailMessage is what would go to the server, with the configured sender filled in.
        var sent = mailbox.getMailMessagesSentTo(ADDRESS);
        assertEquals(1, sent.size());
        assertEquals("leoway@test.invalid", sent.get(0).getFrom());
        assertEquals(List.of(ADDRESS), sent.get(0).getTo());
        assertEquals("LeoWay alert", sent.get(0).getSubject());
        assertEquals("Your bus is 5 minutes late.", sent.get(0).getText());
        assertNull(sent.get(0).getHtml());
        assertEquals(1, mailbox.getTotalMessagesSent());
    }

    @ParameterizedTest
    @CsvSource({
        "recipient address not accepted, 550",
        "recipient address not accepted, 553",
        "DATA command not accepted, 554",
        "sending data failed, 552",
    })
    void permanentRefusalIsRejected(String step, int code) {
        var e =
                assertThrows(
                        AlertSender.Rejected.class,
                        () -> failing(smtp(step, code)).send(ADDRESS, "m"));
        assertEquals("SMTP refused the recipient: " + code, e.getMessage());
    }

    @Test
    void refusalInsideACauseIsFound() {
        var wrapped =
                new RuntimeException(
                        "send failed " + ADDRESS, smtp("recipient address not accepted", 550));
        assertThrows(AlertSender.Rejected.class, () -> failing(wrapped).send(ADDRESS, "m"));
    }

    @ParameterizedTest
    @CsvSource({
        "recipient address not accepted, 450",
        "sending data failed, 421",
        "sender address not accepted, 550",
        "sender address not accepted, 553",
        "AUTH PLAIN failed, 535",
    })
    void otherFailuresAreUnavailable(String step, int code) {
        var e =
                assertThrows(
                        AlertSender.Unavailable.class,
                        () -> failing(smtp(step, code)).send(ADDRESS, "m"));
        assertEquals("email not sent: SMTPException " + code, e.getMessage());
    }

    @Test
    void connectionFailureIsUnavailable() {
        var e =
                assertThrows(
                        AlertSender.Unavailable.class,
                        () ->
                                failing(
                                                new UncheckedIOException(
                                                        new IOException(
                                                                "Connection refused:"
                                                                        + " smtp.example.com:587 "
                                                                        + ADDRESS)))
                                        .send(ADDRESS, "m"));
        assertFalse(e.getMessage().contains(ADDRESS));
        assertFalse(e.getMessage().contains("smtp.example.com"));
    }

    /**
     * Shaped like a real failure: the Vert.x client's exception isn't a RuntimeException, so the
     * blocking Mailer throws it wrapped. Its message repeats the server's reply and so the address.
     */
    private static CompletionException smtp(String step, int code) {
        return new CompletionException(
                new SMTPException(step, code, List.of(code + " <" + ADDRESS + "> refused"), false));
    }

    /** MockMailbox can't simulate refusals, so a Mailer that throws stands in for the server. */
    private EmailSender failing(RuntimeException failure) {
        var s = new EmailSender();
        s.mailer =
                new Mailer() {
                    @Override
                    public void send(io.quarkus.mailer.Mail... mails) {
                        throw failure;
                    }
                };
        return s;
    }
}
