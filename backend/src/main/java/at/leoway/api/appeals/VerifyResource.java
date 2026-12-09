package at.leoway.api.appeals;

import at.leoway.api.Errors;
import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.domain.DelayRecord;
import at.leoway.api.lateness.LatenessResource;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stops.WatchedStops;
import jakarta.annotation.security.PermitAll;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.OffsetDateTime;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The form teacher's view of an appeal's verification link (#136, F07, S03). Works without login and shows only the
 * delay record behind the appeal: no student name, lateness entry or other data. An unknown, changed, expired or
 * revoked token gives the same 404 "Link not valid".
 */
@Path("/appeals/verify")
@PermitAll
@ApplicationScoped
@Tag(name = "Appeals", description = "Delay appeals to the form teacher with a verification link (F07).")
public class VerifyResource {
    static final String NOT_VALID = "Link not valid";

    /**
     * @param atSchool true: arrival at the school stop; false: departure from the home stop
     * @param actualAt planned time plus the recorded delay
     * @param feed the feed that reported it, for example linz-ag
     * @param source PREDICTION with real-time data (always, since only delayed trips can be appealed)
     * @param recordedAt when LeoWay collected this observation
     */
    @Schema(name = "VerifiedDelay")
    public record Verified(String line, String stopId, String stopName, boolean atSchool, OffsetDateTime plannedAt,
            OffsetDateTime actualAt, int delayMinutes, String feed, LeaveBy.Source source, OffsetDateTime recordedAt) {}

    @Inject
    AppealService appeals;

    @GET
    @Path("/{token}")
    @Transactional
    @Operation(summary = "Check a delay appeal's verification link", description = "Public. Shows only the recorded "
            + "delay the appeal points to.")
    @APIResponse(responseCode = "200", description = "The recorded delay")
    @APIResponse(responseCode = "404", description = "Link not valid: unknown, changed, expired or revoked")
    public Verified verify(@PathParam("token") String token) {
        if (!AppealTokens.wellFormed(token)) throw notValid();
        DelayAppeal a = DelayAppeal.<DelayAppeal>find("tokenHash", (Object) AppealTokens.hash(token)).firstResult();
        if (a == null || !a.validAt(appeals.now())) throw notValid();
        DelayRecord r = DelayRecord.findById(a.delayRecordId);
        if (r == null) throw notValid();
        int delay = r.reportedDelay == null ? 0 : r.reportedDelay;
        return new Verified(r.line, r.stopId, WatchedStops.name(r.stopId), a.atSchool,
                LatenessResource.vienna(r.plannedAt), LatenessResource.vienna(r.plannedAt.plusSeconds(60L * delay)),
                delay, r.source, r.reportedDelay == null ? LeaveBy.Source.TIMETABLE : LeaveBy.Source.PREDICTION,
                LatenessResource.vienna(r.collectedAt));
    }

    private static NotFoundException notValid() {
        return new NotFoundException(Response.status(404).type(MediaType.APPLICATION_JSON)
                .entity(new Errors(List.of(NOT_VALID))).build());
    }
}
