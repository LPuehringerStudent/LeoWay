package at.leoway.api.lateness;

import at.leoway.api.appeals.AppealService;
import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.domain.SavedRoute;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.security.CurrentStudent;
import at.leoway.api.security.Roles;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The student's lateness entries from WebUntis, each with the connection that morning and its
 * recorded delay (#121). Only the student's own entries (S02); another student's entry looks
 * missing (404). Times in Vienna time.
 */
@Path("/me/lateness")
@RolesAllowed(Roles.STUDENT)
@ApplicationScoped
@Tag(
        name = "Lateness",
        description = "My lateness entries matched with recorded delays (base for F07, F12).")
public class LatenessResource {
    static final int DAYS = 30;

    /**
     * @param stopId the stop where the delay was recorded: the school stop, or the home stop if the
     *     school stop is not watched
     * @param atSchool true if recorded at the school stop (arrival side), false at the home stop
     * @param delayMinutes last recorded delay; null if the departure had no real-time data
     * @param source PREDICTION with real-time data, TIMETABLE without (U03)
     * @param cancelled the trip was reported cancelled
     */
    @Schema(name = "LatenessConnection")
    public record Connection(
            String line,
            String stopId,
            boolean atSchool,
            OffsetDateTime plannedAt,
            Integer delayMinutes,
            LeaveBy.Source source,
            boolean cancelled) {}

    /** The entry's live appeal (#136): drafted, not revoked, not expired. */
    @Schema(name = "LatenessAppeal")
    public record Appeal(long id, OffsetDateTime createdAt, OffsetDateTime expiresAt) {}

    /**
     * @param connection null if no recorded connection matches (nothing is guessed)
     * @param appealable a delay, a cancellation or the departure's track record explains this
     *     lateness, so an appeal can be drafted (F07, #10)
     * @param appealBasis which of the three an appeal would rest on; null if not appealable
     * @param appeal the live appeal for this entry, or null
     */
    @Schema(name = "LatenessEntry")
    public record Entry(
            long id,
            LocalDate date,
            OffsetDateTime lessonStart,
            OffsetDateTime arrivedAt,
            int minutesLate,
            Connection connection,
            boolean appealable,
            AppealRules.Kind appealBasis,
            Appeal appeal) {}

    @Schema(name = "LatenessList")
    public record Result(int days, boolean hasRoute, List<Entry> entries) {}

    @Inject CurrentStudent current;

    @Inject AppealService appeals;

    @Inject AppealEvidence evidence;

    private Clock clock = Clock.systemUTC();

    void useClock(Clock c) {
        clock = c;
    }

    @GET
    @Operation(
            summary = "My lateness entries of the last 30 days, newest first",
            description =
                    "Each entry is matched with the last trip of the student's first saved route"
                            + " that was planned to arrive in time, and its last recorded delay.")
    @APIResponse(responseCode = "200", description = "The entries; empty if there are none")
    public Result list() {
        long id = current.id();
        LocalDate today = clock.instant().atZone(LeaveBy.VIENNA).toLocalDate();
        List<LatenessEntry> entries =
                LatenessEntry.<LatenessEntry>find(
                                "studentId = ?1 and lessonDate >= ?2 order by lessonDate desc,"
                                        + " startAt desc",
                                id,
                                today.minusDays(DAYS))
                        .list();
        SavedRoute route = route(id);
        AppealEvidence.Memo memo = new AppealEvidence.Memo();
        return new Result(
                DAYS, route != null, entries.stream().map(e -> entry(e, route, memo)).toList());
    }

    @GET
    @Path("/{id}")
    @Operation(summary = "One of my lateness entries with its matched connection")
    @APIResponse(responseCode = "200", description = "The entry")
    @APIResponse(responseCode = "404", description = "No such entry of this student")
    public Entry one(@PathParam("id") long entryId) {
        LatenessEntry e = LatenessEntry.findById(entryId);
        // Another student's entry and a missing one look the same (S02).
        if (e == null || e.studentId != current.id()) {
            throw new NotFoundException();
        }
        return entry(e, route(current.id()), new AppealEvidence.Memo());
    }

    @POST
    @Path("/{id}/appeal")
    @Operation(
            summary = "Draft a delay appeal for one of my lateness entries (F07)",
            description =
                    "Creates a new verification link and returns the email draft. Drafting again"
                            + " revokes the entry's previous link, so each entry has at most one"
                            + " working link.")
    @APIResponse(responseCode = "200", description = "The draft with the new verification link")
    @APIResponse(responseCode = "404", description = "No such entry of this student")
    @APIResponse(
            responseCode = "409",
            description =
                    "Nothing explains this lateness entry, or another draft for it "
                            + "was made at the same moment")
    public AppealService.Draft appeal(@PathParam("id") long entryId) {
        LatenessEntry e = LatenessEntry.findById(entryId);
        // Another student's entry and a missing one look the same (S02).
        if (e == null || e.studentId != current.id()) {
            throw new NotFoundException();
        }
        return appeals.draft(e);
    }

    /**
     * The student's first saved route, the one lateness entries are matched against; null if there
     * is none.
     */
    public static SavedRoute route(long studentId) {
        return SavedRoute.<SavedRoute>find("studentId = ?1 order by id", studentId).firstResult();
    }

    /**
     * The connection that morning for {@code e}, as in the list; empty without a route or a
     * recorded trip.
     */
    public static Optional<LatenessMatch.Match> match(LatenessEntry e, SavedRoute route) {
        if (route == null) {
            return Optional.empty();
        }
        List<DelayRecord> rows =
                DelayRecord.<DelayRecord>find(
                                "serviceDate = ?1 and stopId in ?2",
                                e.lessonDate,
                                List.of(route.homeStopId, route.schoolStopId))
                        .list();
        return LatenessMatch.match(
                rows, route.homeStopId, route.schoolStopId, route.walkToSchoolMinutes, e.startAt);
    }

    public static int minutesLate(LatenessEntry e) {
        return (int) Math.max(0, Duration.between(e.startAt, e.endAt).toMinutes());
    }

    private Entry entry(LatenessEntry e, SavedRoute route, AppealEvidence.Memo memo) {
        int minutes = minutesLate(e);
        Optional<LatenessMatch.Match> match = match(e, route);
        DelayAppeal live = appeals.live(e.id);
        // A live appeal already stores its basis, so only entries without one run the evidence
        // check.
        AppealRules.Kind basis =
                live != null
                        ? AppealRules.Kind.valueOf(live.kind)
                        : match.flatMap(m -> evidence.of(e, m, memo))
                                .map(AppealRules.Evidence::kind)
                                .orElse(null);
        return new Entry(
                e.id,
                e.lessonDate,
                vienna(e.startAt),
                vienna(e.endAt),
                minutes,
                match.map(LatenessResource::connection).orElse(null),
                basis != null,
                basis,
                live == null
                        ? null
                        : new Appeal(live.id, vienna(live.createdAt), vienna(live.expiresAt)));
    }

    private static Connection connection(LatenessMatch.Match m) {
        DelayRecord r = m.row();
        boolean cancelled = AppealRules.cancelled(r);
        return new Connection(
                r.line,
                r.stopId,
                m.atSchool(),
                vienna(r.plannedAt),
                r.reportedDelay,
                r.reportedDelay == null ? LeaveBy.Source.TIMETABLE : LeaveBy.Source.PREDICTION,
                cancelled);
    }

    public static OffsetDateTime vienna(Instant t) {
        return t.atZone(LeaveBy.VIENNA).toOffsetDateTime();
    }
}
