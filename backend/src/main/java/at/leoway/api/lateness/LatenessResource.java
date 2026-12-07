package at.leoway.api.lateness;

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
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The student's lateness entries from WebUntis, each with the connection that morning and its recorded delay (#121).
 * Only the student's own entries (S02); another student's entry looks missing (404). Times in Vienna time.
 */
@Path("/me/lateness")
@RolesAllowed(Roles.STUDENT)
@ApplicationScoped
@Tag(name = "Lateness", description = "My lateness entries matched with recorded delays (base for F07, F12).")
public class LatenessResource {
    static final int DAYS = 30;

    /**
     * @param stopId the stop where the delay was recorded: the school stop, or the home stop if the school stop is
     *     not watched
     * @param atSchool true if recorded at the school stop (arrival side), false at the home stop
     * @param delayMinutes last recorded delay; null if the departure had no real-time data
     * @param source PREDICTION with real-time data, TIMETABLE without (U03)
     * @param cancelled the trip was reported cancelled
     */
    @Schema(name = "LatenessConnection")
    public record Connection(String line, String stopId, boolean atSchool, OffsetDateTime plannedAt,
            Integer delayMinutes, LeaveBy.Source source, boolean cancelled) {}

    /** @param connection null if no recorded connection matches (nothing is guessed) */
    @Schema(name = "LatenessEntry")
    public record Entry(long id, LocalDate date, OffsetDateTime lessonStart, OffsetDateTime arrivedAt,
            int minutesLate, Connection connection) {}

    @Schema(name = "LatenessList")
    public record Result(int days, boolean hasRoute, List<Entry> entries) {}

    @Inject
    CurrentStudent current;

    private Clock clock = Clock.systemUTC();

    void useClock(Clock c) {
        clock = c;
    }

    @GET
    @Operation(summary = "My lateness entries of the last 30 days, newest first",
            description = "Each entry is matched with the last trip of the student's first saved route that was "
                    + "planned to arrive in time, and its last recorded delay.")
    @APIResponse(responseCode = "200", description = "The entries; empty if there are none")
    public Result list() {
        long id = current.id();
        LocalDate today = clock.instant().atZone(LeaveBy.VIENNA).toLocalDate();
        List<LatenessEntry> entries = LatenessEntry.<LatenessEntry>find(
                "studentId = ?1 and lessonDate >= ?2 order by lessonDate desc, startAt desc",
                id, today.minusDays(DAYS)).list();
        SavedRoute route = route(id);
        return new Result(DAYS, route != null, entries.stream().map(e -> entry(e, route)).toList());
    }

    @GET
    @Path("/{id}")
    @Operation(summary = "One of my lateness entries with its matched connection")
    @APIResponse(responseCode = "200", description = "The entry")
    @APIResponse(responseCode = "404", description = "No such entry of this student")
    public Entry one(@PathParam("id") long entryId) {
        LatenessEntry e = LatenessEntry.findById(entryId);
        // Another student's entry and a missing one look the same (S02).
        if (e == null || e.studentId != current.id()) throw new NotFoundException();
        return entry(e, route(current.id()));
    }

    private static SavedRoute route(long studentId) {
        return SavedRoute.<SavedRoute>find("studentId = ?1 order by id", studentId).firstResult();
    }

    private static Entry entry(LatenessEntry e, SavedRoute route) {
        int minutes = (int) Math.max(0, Duration.between(e.startAt, e.endAt).toMinutes());
        Connection connection = null;
        if (route != null) {
            List<DelayRecord> rows = DelayRecord.<DelayRecord>find(
                    "serviceDate = ?1 and stopId in ?2", e.lessonDate,
                    List.of(route.homeStopId, route.schoolStopId)).list();
            connection = LatenessMatch.match(rows, route.homeStopId, route.schoolStopId, route.walkToSchoolMinutes,
                    e.startAt).map(LatenessResource::connection).orElse(null);
        }
        return new Entry(e.id, e.lessonDate, vienna(e.startAt), vienna(e.endAt), minutes, connection);
    }

    private static Connection connection(LatenessMatch.Match m) {
        DelayRecord r = m.row();
        boolean cancelled = r.tripStatus != null && r.tripStatus.toUpperCase(java.util.Locale.ROOT).contains("CANCEL");
        return new Connection(r.line, r.stopId, m.atSchool(), vienna(r.plannedAt), r.reportedDelay,
                r.reportedDelay == null ? LeaveBy.Source.TIMETABLE : LeaveBy.Source.PREDICTION, cancelled);
    }

    private static OffsetDateTime vienna(java.time.Instant t) {
        return t.atZone(LeaveBy.VIENNA).toOffsetDateTime();
    }
}
