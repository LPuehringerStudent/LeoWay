package at.leoway.api.appeal;

import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.lateness.LatenessMatch;
import at.leoway.api.lateness.LatenessResource;
import at.leoway.api.security.CurrentStudent;
import at.leoway.api.security.Roles;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * Delay appeals (#136, F07): the student drafts an email to the form teacher with a link that shows the recorded
 * delay. Only the student's own entries and appeals (S02); others look missing (404). The token is returned once,
 * inside the link, and never stored or logged: only its hash is kept.
 */
@Path("/me/appeals")
@RolesAllowed(Roles.STUDENT)
@ApplicationScoped
@Tag(name = "Appeals", description = "Delay appeals: email draft with a verification link for the form teacher.")
public class AppealResource {
    public static final String NOT_APPEALABLE = "No recorded delay explains this lateness entry.";

    @Schema(name = "AppealDraft")
    public record Draft(long id, OffsetDateTime expiresAt, String verifyUrl, String subject, String body) {}

    @Schema(name = "Message")
    public record Message(String message) {}

    @Inject
    CurrentStudent current;

    @ConfigProperty(name = "leoway.public-base-url")
    String publicBaseUrl;

    @ConfigProperty(name = "leoway.appeals.lifetime")
    Duration lifetime;

    /** Links in emails must be absolute: refuse to start with a blank or relative base URL instead of sending dead links. */
    void checkBaseUrl(@Observes StartupEvent event) {
        if (publicBaseUrl == null || !publicBaseUrl.matches("https?://[^\\s/]+.*")) {
            throw new IllegalStateException(
                    "leoway.public-base-url (LEOWAY_PUBLIC_BASE_URL) must be an absolute http(s) URL");
        }
    }

    private Clock clock = Clock.systemUTC();

    void useClock(Clock c) {
        clock = c;
    }

    /**
     * Drafts an appeal for an entry; served as {@code POST /api/me/lateness/{entryId}/appeal} by
     * {@link LatenessResource}, because JAX-RS only looks for a method in the resource class with the longest
     * matching path ({@code /me/lateness}).
     */
    @Transactional
    public Response create(long entryId) {
        long studentId = current.id();
        // The row lock serialises concurrent drafts for one entry, so only one active appeal can exist.
        LatenessEntry entry = LatenessEntry.findById(entryId, LockModeType.PESSIMISTIC_WRITE);
        // Another student's entry and a missing one look the same (S02).
        if (entry == null || entry.studentId != studentId) throw new NotFoundException();
        LatenessMatch.Match match = LatenessResource.match(entry, LatenessResource.route(studentId)).orElse(null);
        boolean cancelled = match != null && LatenessResource.cancelled(match.row());
        int minutesLate = LatenessResource.minutesLate(entry);
        if (!AppealRule.appealable(match != null, cancelled, match == null ? null : match.row().reportedDelay,
                minutesLate)) {
            throw new WebApplicationException(Response.status(409).type(MediaType.APPLICATION_JSON)
                    .entity(new Message(NOT_APPEALABLE)).build());
        }
        Instant now = clock.instant();
        DelayAppeal.update("revokedAt = ?1 where studentId = ?2 and latenessEntryId = ?3 and revokedAt is null",
                now, studentId, entryId);

        String token = AppealTokens.generate();
        DelayAppeal appeal = new DelayAppeal();
        appeal.studentId = studentId;
        appeal.latenessEntryId = entryId;
        appeal.delayRecordId = match.row().id;
        appeal.tokenHash = AppealTokens.hash(token);
        appeal.createdAt = now;
        appeal.expiresAt = now.plus(lifetime);
        appeal.persist();

        String base = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
        String verifyUrl = base + "/verify/" + token;
        AppealDraft.Text text = AppealDraft.of(entry.startAt, minutesLate, match.row(), cancelled, verifyUrl,
                appeal.expiresAt);
        return Response.status(201).entity(new Draft(appeal.id, LatenessResource.vienna(appeal.expiresAt), verifyUrl,
                text.subject(), text.body())).build();
    }

    @DELETE
    @Path("/{id}")
    @Operation(summary = "Revoke a delay appeal", description = "The link stops working. Revoking again is fine.")
    @APIResponse(responseCode = "204", description = "Revoked (or was already revoked)")
    @APIResponse(responseCode = "404", description = "No such appeal of this student")
    @Transactional
    public void revoke(@PathParam("id") long id) {
        DelayAppeal appeal = DelayAppeal.findById(id);
        if (appeal == null || appeal.studentId != current.id()) throw new NotFoundException();
        if (appeal.revokedAt == null) appeal.revokedAt = clock.instant();
    }
}
