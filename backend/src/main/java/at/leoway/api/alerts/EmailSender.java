package at.leoway.api.alerts;

import at.leoway.api.domain.AlertChannel;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.vertx.ext.mail.SMTPException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Email alerts (#120). The student's address is the stored target; mails go out as plain text
 * through the configured SMTP server. Like Discord, saving sends a test message and no confirmation
 * link follows.
 *
 * <p>Only a refusal while sending counts as a bounce (permanent 5xx for the recipient). Bounce
 * mails that arrive later are ignored. Error messages carry the class name and SMTP code only,
 * never the address (S01).
 */
@ApplicationScoped
public class EmailSender implements AlertSender {
    static final int MAX_LENGTH = 254;
    static final String SUBJECT = "LeoWay alert";

    /**
     * One plain {@code local@domain} address: no quotes, comments, display name or second address;
     * a dot in the domain.
     */
    private static final Pattern ADDRESS =
            Pattern.compile(
                    "[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@([A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"
                        + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+)");

    /**
     * How the Vert.x mail client starts its message when the recipient or the mail itself is
     * refused (RCPT, DATA). Refusals at other steps, such as the sender address or the login, are
     * our setup problem, not the student's.
     */
    private static final List<String> RECIPIENT_STEPS =
            List.of(
                    "recipient address not accepted",
                    "DATA command not accepted",
                    "sending data failed");

    @Inject Mailer mailer;

    @Override
    public AlertChannel.Kind kind() {
        return AlertChannel.Kind.EMAIL;
    }

    @Override
    public String parseTarget(String input) {
        if (input == null || input.isBlank()) {
            throw new InvalidTarget("email address is missing");
        }
        if (input.indexOf('\r') >= 0 || input.indexOf('\n') >= 0) {
            throw new InvalidTarget("email address is not valid");
        }
        String address = input.strip();
        if (address.length() > MAX_LENGTH) {
            throw new InvalidTarget("email address is too long");
        }
        Matcher m = ADDRESS.matcher(address);
        if (!m.matches()
                || address.startsWith(".")
                || address.contains("..")
                || address.substring(0, address.indexOf('@')).endsWith(".")) {
            throw new InvalidTarget("email address is not valid");
        }
        return address.substring(0, address.indexOf('@') + 1) + m.group(1).toLowerCase(Locale.ROOT);
    }

    @Override
    public String refusedOnSaveText() {
        return "The mail server did not accept this address. Check it for typos or use another"
                + " one.";
    }

    @Override
    public String refusedText() {
        return "The mail server no longer accepts this address. Enter it again or use another one.";
    }

    @Override
    public void send(String target, String message) {
        try {
            mailer.send(Mail.withText(target, SUBJECT, message));
        } catch (RuntimeException e) {
            throw translate(e);
        }
    }

    /**
     * Permanent recipient refusal becomes Rejected, everything else (connection, auth, timeout,
     * 4xx) Unavailable.
     */
    private static RuntimeException translate(RuntimeException failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof SMTPException smtp) {
                if (smtp.isPermanent()
                        && RECIPIENT_STEPS.stream().anyMatch(smtp.getMessage()::startsWith)) {
                    return new Rejected("SMTP refused the recipient: " + smtp.getReplyCode());
                }
                return new Unavailable("email not sent: SMTPException " + smtp.getReplyCode());
            }
        }
        return new Unavailable("email not sent: " + failure.getClass().getSimpleName());
    }
}
