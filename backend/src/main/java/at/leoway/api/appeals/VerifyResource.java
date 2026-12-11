package at.leoway.api.appeals;

import at.leoway.api.Errors;
import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.domain.DelayRecord;
import at.leoway.api.lateness.AppealRules;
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
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The form teacher's view of an appeal's verification link (#136, F07, S03). Works without login
 * and shows only the delay record behind the appeal: no student name, lateness entry or other data.
 * An unknown, changed, expired or revoked token gives the same 404 "Link not valid".
 */
@Path("/appeals/verify")
@PermitAll
@ApplicationScoped
@Tag(
        name = "Appeals",
        description = "Delay appeals to the form teacher with a verification link (F07).")
public class VerifyResource {
    static final String NOT_VALID = "Link not valid";

    /**
     * How often the departure was late before the lateness day, as the student drafted it
     * (TRACK_RECORD only).
     *
     * @param lateAfterMinutes a run counts as late above this delay
     */
    @Schema(name = "VerifiedHistory")
    public record History(
            LocalDate from,
            LocalDate to,
            int measuredRuns,
            int lateRuns,
            int latePercent,
            int lateAfterMinutes) {}

    /**
     * @param basis what the appeal rests on: the recorded delay, a cancellation or the departure's
     *     track record
     * @param atSchool true: arrival at the school stop; false: departure from the home stop
     * @param actualAt planned time plus the recorded delay; null if cancelled or without real-time
     *     data
     * @param delayMinutes last recorded delay; null without real-time data
     * @param cancelled the trip was reported cancelled
     * @param feed the feed that reported it, for example linz-ag
     * @param source PREDICTION with real-time data, TIMETABLE without
     * @param recordedAt when LeoWay collected this observation
     * @param history only for TRACK_RECORD
     */
    @Schema(name = "VerifiedDelay")
    public record Verified(
            AppealRules.Kind basis,
            String line,
            String stopId,
            String stopName,
            boolean atSchool,
            OffsetDateTime plannedAt,
            OffsetDateTime actualAt,
            Integer delayMinutes,
            boolean cancelled,
            String feed,
            LeaveBy.Source source,
            OffsetDateTime recordedAt,
            History history) {}

    @Inject AppealService appeals;

    @GET
    @Path("/{token}")
    @Transactional
    @Operation(
            summary = "Check a delay appeal's verification link",
            description =
                    "Public. Shows only the recorded connection the appeal points to, and for a"
                            + " track-record appeal the departure's history.")
    @APIResponse(responseCode = "200", description = "The recorded delay")
    @APIResponse(
            responseCode = "404",
            description = "Link not valid: unknown, changed, expired or revoked")
    public Verified verify(@PathParam("token") String token) {
        if (!AppealTokens.wellFormed(token)) {
            throw notValid();
        }
        DelayAppeal a =
                DelayAppeal.<DelayAppeal>find("tokenHash", (Object) AppealTokens.hash(token))
                        .firstResult();
        if (a == null || !a.validAt(appeals.now())) {
            throw notValid();
        }
        DelayRecord r = DelayRecord.findById(a.delayRecordId);
        if (r == null) {
            throw notValid();
        }
        boolean cancelled = AppealRules.cancelled(r);
        OffsetDateTime actual =
                cancelled || r.reportedDelay == null
                        ? null
                        : LatenessResource.vienna(r.plannedAt.plusSeconds(60L * r.reportedDelay));
        History history =
                a.historyFrom == null
                        ? null
                        : new History(
                                a.historyFrom,
                                a.historyTo,
                                a.historyMeasuredRuns,
                                a.historyLateRuns,
                                AppealRules.latePercent(a.historyLateRuns, a.historyMeasuredRuns),
                                a.historyLateAfterMinutes);
        return new Verified(
                AppealRules.Kind.valueOf(a.kind),
                r.line,
                r.stopId,
                WatchedStops.name(r.stopId),
                a.atSchool,
                LatenessResource.vienna(r.plannedAt),
                actual,
                r.reportedDelay,
                cancelled,
                r.source,
                r.reportedDelay == null ? LeaveBy.Source.TIMETABLE : LeaveBy.Source.PREDICTION,
                LatenessResource.vienna(r.collectedAt),
                history);
    }

    private static NotFoundException notValid() {
        return new NotFoundException(
                Response.status(404)
                        .type(MediaType.APPLICATION_JSON)
                        .entity(new Errors(List.of(NOT_VALID)))
                        .build());
    }
}
