package at.leoway.api.me;

import at.leoway.api.Errors;
import at.leoway.api.domain.FirstLessonCache;
import at.leoway.api.domain.SavedRoute;
import at.leoway.api.leaveby.Connection;
import at.leoway.api.leaveby.ConnectionSource;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.leaveby.LeaveByCalculator;
import at.leoway.api.security.CurrentStudent;
import at.leoway.api.security.Roles;
import at.leoway.api.stats.DelayRisk;
import at.leoway.api.stats.DelayStatsService;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * How risky the connection to the next first lesson is, and a suggested buffer (F11, #138).
 * Baseline "based on averages": the recorded delays (F09) of the same departure on the same
 * weekday, see {@link DelayRisk}.
 *
 * <p>The connection is the one the leave-by calculation picks from the timetable, without live
 * delays, for the stored next first lesson (the evening sync stores tomorrow's). Its history is
 * read at the home stop (first line, planned departure), or at the school stop (last line, planned
 * arrival) if the recorder has too little at home, like {@code LiveDelays}. The endpoint never asks
 * WebUntis itself; Home loads the leave-by time, which does.
 */
@Path("/me/risk")
@RolesAllowed(Roles.STUDENT)
@ApplicationScoped
@Tag(name = "Risk", description = "Risk level and buffer suggestion for the next connection (F11).")
public class RiskResource {
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    @Schema(
            name = "RiskStatus",
            description =
                    """
                    OK: enough history; see level and suggestedBuffer.
                    NOT_ENOUGH_HISTORY: fewer than 10 recorded runs of this departure on this weekday; nothing is suggested.
                    NO_ROUTE, NO_LESSON (none stored for that date), NO_CONNECTION: nothing to assess.\
                    """)
    public enum Status {
        OK,
        NOT_ENOUGH_HISTORY,
        NO_ROUTE,
        NO_LESSON,
        NO_CONNECTION
    }

    /**
     * @param line the line at {@code stopId}: the first ride's at the home stop, the last ride's at
     *     the school stop
     * @param plannedTime planned Vienna time (HH:MM) of that departure at {@code stopId}
     * @param runs recorded runs with a known delay, the "N recorded mornings"
     * @param lateRuns runs more than {@code lateAfterMinutes} late
     */
    @Schema(name = "RiskHistory")
    public record History(
            String line,
            String stopId,
            String plannedTime,
            LocalDate from,
            LocalDate to,
            long runs,
            long lateRuns,
            Double latePercent,
            int lateAfterMinutes,
            Double p80Delay) {}

    /**
     * @param connection every line of the trip, "3 > 19" with a change
     * @param weekday ISO weekday of {@code date}, 1 = Monday
     * @param suggestedBuffer minutes; 0 for LOW, null without enough history
     * @param currentBuffer the route's buffer now
     * @param leaveEarlierMinutes how much earlier the student leaves if they accept:
     *     suggestedBuffer minus currentBuffer, 0 if the current buffer already covers it
     */
    @Schema(name = "RiskResult")
    public record Result(
            Status status,
            Long routeId,
            LocalDate date,
            Integer weekday,
            String connection,
            OffsetDateTime plannedDeparture,
            DelayRisk.Level level,
            Integer suggestedBuffer,
            Integer currentBuffer,
            Integer leaveEarlierMinutes,
            History history) {
        static Result nothing(Status status, Long routeId, LocalDate date) {
            return new Result(
                    status, routeId, date, null, null, null, null, null, null, null, null);
        }
    }

    @Schema(name = "RiskBufferAccepted")
    public record Accepted(long routeId, int bufferMinutes) {}

    @Inject CurrentStudent current;

    @Inject ConnectionSource connections;

    @Inject DelayStatsService stats;

    @ConfigProperty(name = "leoway.risk.history-weeks", defaultValue = "26")
    int historyWeeks;

    private Clock clock = Clock.systemUTC();

    /** For tests. A method, because tests reach the bean through a client proxy. */
    void useClock(Clock c) {
        clock = c;
    }

    @GET
    @Operation(
            summary = "Risk level and suggested buffer for the next first lesson's connection",
            description =
                    "Uses the student's first saved route unless routeId is given, and the stored"
                        + " next first lesson; date (YYYY-MM-DD) checks that it is on that day."
                        + " History: the same departure on the same weekday over the last 26 weeks."
                        + " Late means more than 3 minutes. LOW below 10 % late, MEDIUM below 30 %,"
                        + " HIGH from 30 %. Buffer: 80th-percentile delay rounded up, 0 for LOW.")
    @APIResponse(responseCode = "200", description = "The result; see status")
    @APIResponse(
            responseCode = "400",
            description = "Invalid date",
            content =
                    @Content(
                            mediaType = MediaType.APPLICATION_JSON,
                            schema = @Schema(implementation = Errors.class)))
    @APIResponse(responseCode = "404", description = "routeId is not one of the student's routes")
    @APIResponse(
            responseCode = "503",
            description =
                    "The connection source can't be reached; "
                            + "Retry-After (seconds) if it is only busy")
    public Result risk(
            @QueryParam("routeId") @Parameter(description = "Saved route; default the first one")
                    Long routeId,
            @QueryParam("date")
                    @Parameter(description = "Day of the lesson, YYYY-MM-DD; default the next one")
                    String date) {
        return assess(current.id(), routeId, date(date));
    }

    @POST
    @Path("/buffer")
    @Operation(
            summary = "Use the suggested buffer on the route",
            description =
                    "Assesses again like GET and stores the suggested buffer on the route, so the"
                            + " leave-by time moves earlier. The buffer is never lowered.")
    @APIResponse(responseCode = "200", description = "Stored")
    @APIResponse(
            responseCode = "400",
            description = "Invalid date",
            content =
                    @Content(
                            mediaType = MediaType.APPLICATION_JSON,
                            schema = @Schema(implementation = Errors.class)))
    @APIResponse(responseCode = "404", description = "routeId is not one of the student's routes")
    @APIResponse(
            responseCode = "409",
            description =
                    "Nothing to accept: not enough history, or the route's buffer "
                            + "already covers the suggestion",
            content =
                    @Content(
                            mediaType = MediaType.APPLICATION_JSON,
                            schema = @Schema(implementation = Errors.class)))
    @APIResponse(responseCode = "503", description = "The connection source can't be reached")
    public Accepted accept(
            @QueryParam("routeId") @Parameter(description = "Saved route; default the first one")
                    Long routeId,
            @QueryParam("date")
                    @Parameter(description = "Day of the lesson, YYYY-MM-DD; default the next one")
                    String date) {
        long id = current.id();
        Result r = assess(id, routeId, date(date));
        if (r.status() != Status.OK || r.leaveEarlierMinutes() == 0) {
            throw new WebApplicationException(
                    Response.status(409)
                            .type(MediaType.APPLICATION_JSON)
                            .entity(
                                    new Errors(
                                            List.of(
                                                    "There is no buffer to add for this"
                                                            + " connection.")))
                            .build());
        }
        return QuarkusTransaction.requiringNew()
                .call(() -> {
                    SavedRoute route = SavedRoute.findById(r.routeId());
                    // Deleted or changed meanwhile: look missing, like any other student's route
                    // (S02).
                    if (route == null || route.studentId != id) {
                        throw new NotFoundException();
                    }
                    route.bufferMinutes = Math.max(route.bufferMinutes, r.suggestedBuffer());
                    return new Accepted(route.id, route.bufferMinutes);
                });
    }

    private Result assess(long studentId, Long routeId, LocalDate date) {
        SavedRoute route = LeaveByResource.route(studentId, routeId);
        Long rid = route == null ? null : route.id;
        Instant now = clock.instant();
        FirstLessonCache lesson = FirstLessonCache.findById(studentId);
        if (lesson == null
                || lesson.startAt == null
                || !lesson.startAt.isAfter(now)
                || (date != null && !date.equals(lesson.lessonDate))) {
            return Result.nothing(Status.NO_LESSON, rid, date);
        }
        LocalDate day = lesson.lessonDate;
        if (route == null) {
            return Result.nothing(Status.NO_ROUTE, null, day);
        }

        LeaveByCalculator.Walks walks = LeaveByCalculator.Walks.of(route);
        List<Connection> found;
        try {
            found =
                    connections.arrivingBy(
                            route.homeStopId,
                            route.schoolStopId,
                            lesson.startAt.minus(Duration.ofMinutes(walks.toSchool())));
        } catch (ConnectionSource.Unavailable e) {
            throw LeaveByResource.unavailable(e.retryAfter);
        }
        // Timetable times only: the risk is about the planned departure, not today's live delay.
        List<Connection> planned = found.stream().map(c -> c.withDelay(null)).toList();
        Connection c =
                switch (LeaveByCalculator.calculate(lesson.startAt, walks, planned, now)) {
                    case LeaveBy.InTime t -> t.connection();
                    case LeaveBy.NoBuffer t -> t.connection();
                    case LeaveBy.Late t -> t.connection();
                    case LeaveBy.NoConnection _ -> null;
                };
        if (c == null) {
            return Result.nothing(Status.NO_CONNECTION, rid, day);
        }

        int weekday = day.getDayOfWeek().getValue();
        LocalDate from = day.minusWeeks(historyWeeks);
        LocalDate to = day.minusDays(1);
        String[] lines = c.line().split(" > ");
        History atHome =
                history(lines[0], route.homeStopId, c.plannedDeparture(), weekday, from, to, now);
        History history = atHome;
        if (atHome.runs() < DelayRisk.MIN_RUNS) {
            History atSchool =
                    history(
                            lines[lines.length - 1],
                            route.schoolStopId,
                            c.plannedArrival(),
                            weekday,
                            from,
                            to,
                            now);
            if (atSchool.runs() > atHome.runs()) {
                history = atSchool;
            }
        }
        Double p80 = history.p80Delay();
        var level = DelayRisk.level(history.runs(), history.lateRuns());
        Status status = level.isPresent() ? Status.OK : Status.NOT_ENOUGH_HISTORY;
        Integer suggested = level.map(l -> DelayRisk.buffer(l, p80)).orElse(null);
        Integer earlier = suggested == null ? null : Math.max(0, suggested - route.bufferMinutes);
        return new Result(
                status,
                rid,
                day,
                weekday,
                c.line(),
                LeaveByResource.vienna(c.plannedDeparture()),
                level.orElse(null),
                suggested,
                route.bufferMinutes,
                earlier,
                history);
    }

    private History history(
            String line,
            String stopId,
            Instant planned,
            int weekday,
            LocalDate from,
            LocalDate to,
            Instant now) {
        String time = planned.atZone(LeaveBy.VIENNA).format(HH_MM);
        DelayStatsService.SlotHistory h = stats.slot(line, stopId, time, weekday, from, to, now);
        return new History(
                line,
                stopId,
                time,
                from,
                to,
                h.summary().measuredRuns(),
                h.summary().lateRuns(),
                h.summary().latePercent(),
                stats.lateAfterMinutes(),
                h.p80Delay());
    }

    private static LocalDate date(String value) {
        if (value == null) {
            return null;
        }
        try {
            if (value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                return LocalDate.parse(value);
            }
        } catch (DateTimeParseException ignored) {
            // Same error for every invalid date.
        }
        throw Errors.badRequest("Enter the date in YYYY-MM-DD format.");
    }
}
