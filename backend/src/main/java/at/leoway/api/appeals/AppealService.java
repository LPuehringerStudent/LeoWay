package at.leoway.api.appeals;

import at.leoway.api.Errors;
import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.lateness.AppealRules;
import at.leoway.api.lateness.LatenessMatch;
import at.leoway.api.lateness.LatenessResource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Creates and revokes delay appeals (#136, F07). Callers check ownership (S02) first. The form teacher's address is
 * typed in the student's mail app and never reaches LeoWay.
 */
@ApplicationScoped
public class AppealService {
    /**
     * @param id the appeal, for revoking it
     * @param verifyUrl the link in the email; shown only now, LeoWay keeps a hash
     * @param subject email subject, editable by the student
     * @param body email text, editable by the student
     */
    @Schema(name = "AppealDraft")
    public record Draft(long id, String verifyUrl, OffsetDateTime expiresAt, String subject, String body) {}

    @ConfigProperty(name = "leoway.public-base-url")
    String publicBaseUrl;

    @ConfigProperty(name = "leoway.appeals.validity", defaultValue = "P30D")
    Duration validity;

    private Clock clock = Clock.systemUTC();

    public void useClock(Clock c) {
        clock = c;
    }

    public Instant now() {
        return clock.instant();
    }

    /**
     * A new verification link and email draft for the student's own entry {@code e}. Revokes the entry's previous
     * link, so each entry has at most one working link. 409 if no recorded delay explains the lateness.
     */
    @Transactional
    public Draft draft(LatenessEntry e) {
        int minutesLate = LatenessResource.minutesLate(e);
        LatenessMatch.Match match = LatenessResource.match(e, LatenessResource.route(e.studentId))
                .filter(m -> AppealRules.appealable(minutesLate, m.row()))
                .orElseThrow(() -> new ClientErrorException(Response.status(409).type(MediaType.APPLICATION_JSON)
                        .entity(new Errors(List.of("No recorded delay explains this lateness entry."))).build()));

        Instant now = now();
        // A bulk update runs at once, before the insert below, so the one-live-appeal index is never violated.
        DelayAppeal.update("revokedAt = ?1 where latenessEntryId = ?2 and revokedAt is null", now, e.id);
        String token = AppealTokens.create();
        DelayAppeal a = new DelayAppeal();
        a.studentId = e.studentId;
        a.latenessEntryId = e.id;
        a.delayRecordId = match.row().id;
        a.atSchool = match.atSchool();
        a.tokenHash = AppealTokens.hash(token);
        a.createdAt = now;
        a.expiresAt = now.plus(validity);
        a.persist();

        String link = publicBaseUrl.replaceAll("/+$", "") + "/verify/" + token;
        AppealDraft.Draft d = AppealDraft.of(e, minutesLate, match.row(), match.atSchool(), link, a.expiresAt);
        return new Draft(a.id, link, LatenessResource.vienna(a.expiresAt), d.subject(), d.body());
    }

    /** The entry's appeal that is neither revoked nor expired, or null. */
    public DelayAppeal live(long latenessEntryId) {
        return DelayAppeal.<DelayAppeal>find("latenessEntryId = ?1 and revokedAt is null and expiresAt > ?2",
                latenessEntryId, now()).firstResult();
    }

    /** Revokes {@code a}; revoking twice keeps the first time. */
    @Transactional
    public void revoke(DelayAppeal a) {
        if (a.revokedAt == null) a.revokedAt = now();
    }
}
