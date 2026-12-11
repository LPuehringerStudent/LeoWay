package at.leoway.api.me;

import at.leoway.api.domain.LastLessonCache;
import at.leoway.api.domain.SavedRoute;
import at.leoway.api.domain.WebUntisCredential;
import at.leoway.api.leaveby.Connection;
import at.leoway.api.leaveby.ConnectionSource;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.leaveby.LiveDelays;
import at.leoway.api.security.CurrentStudent;
import at.leoway.api.security.Roles;
import at.leoway.api.webuntis.TimetableSync;
import at.leoway.api.webuntis.WebUntisException;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The way home after today's last lesson (F05, A05, #119): the next connections from the school
 * stop to the home stop, leaving after the last lesson ends plus the walk to the stop. Times are
 * sent in Vienna time with their offset.
 *
 * <p>The last lesson is read from WebUntis on demand and kept for {@code refresh}, so lessons that
 * end early are picked up during the day (A05 non-standard). Connections are only asked for from
 * {@link #BEFORE} the end until {@link #AFTER} it, the time Home shows the card; the request time
 * is the end of the lesson, or later in steps of {@link #STEP}, so students with the same route and
 * end share one cached answer.
 */
@Path("/me/way-home")
@RolesAllowed(Roles.STUDENT)
@ApplicationScoped
@Tag(name = "Way home", description = "Connections home after the last lesson (F05).")
public class WayHomeResource {
    static final Duration BEFORE = Duration.ofHours(1);
    static final Duration AFTER = Duration.ofHours(2);
    static final Duration STEP = Duration.ofMinutes(15);
    static final int SHOWN = 3;

    @Schema(
            name = "WayHomeStatus",
            description =
                    """
                    OK: the next connections home. NO_CONNECTION: none found that can still be reached.
                    TOO_EARLY: more than an hour before the last lesson ends; OVER: more than two hours after it.
                    NO_LESSONS: no lesson takes place today. NO_ROUTE, NOT_CONNECTED, NEEDS_RECONNECT (WebUntis key
                    rejected): nothing to show.\
                    """)
    public enum Status {
        OK,
        NO_CONNECTION,
        TOO_EARLY,
        OVER,
        NO_LESSONS,
        NO_ROUTE,
        NOT_CONNECTED,
        NEEDS_RECONNECT
    }

    /**
     * @param line every line of the trip, "19 > 3" with a change
     * @param leaveSchoolAt when to leave school to catch it: departure minus the walk to the stop
     * @param source PREDICTION with real-time data, TIMETABLE without (U03)
     */
    @Schema(name = "WayHomeConnection")
    public record Ride(
            String line,
            OffsetDateTime leaveSchoolAt,
            OffsetDateTime plannedDeparture,
            OffsetDateTime departure,
            OffsetDateTime plannedArrival,
            OffsetDateTime arrival,
            LeaveBy.Source source) {}

    /**
     * @param lastLessonEnd end of the last lesson that takes place today
     * @param plannedEnd end of the last lesson in the timetable, cancelled ones included
     * @param endsEarly true if lessons end before the timetable said (shown as "changed")
     */
    @Schema(name = "WayHomeResult")
    public record Result(
            Status status,
            Long routeId,
            LocalDate date,
            OffsetDateTime lastLessonEnd,
            OffsetDateTime plannedEnd,
            boolean endsEarly,
            List<Ride> connections) {
        static Result nothing(Status status, Long routeId) {
            return new Result(status, routeId, null, null, null, false, List.of());
        }
    }

    @Inject CurrentStudent current;

    @Inject TimetableSync sync;

    @Inject ConnectionSource connections;

    @Inject LiveDelays liveDelays;

    @ConfigProperty(name = "leoway.way-home.refresh", defaultValue = "PT15M")
    Duration refresh;

    private Clock clock = Clock.systemUTC();

    /** For tests. A method, because tests reach the bean through a client proxy. */
    void useClock(Clock c) {
        clock = c;
    }

    @GET
    @Operation(
            summary = "Next connections home after today's last lesson",
            description =
                    "Uses the student's first saved route unless routeId is given, in the other"
                            + " direction. The last lesson is read from WebUntis at most every 15"
                            + " minutes, so an early finish moves it.")
    @APIResponse(responseCode = "200", description = "The result; see status")
    @APIResponse(responseCode = "404", description = "routeId is not one of the student's routes")
    @APIResponse(
            responseCode = "503",
            description =
                    "WebUntis or the connection source can't be reached; "
                            + "Retry-After (seconds) if the source is only busy")
    public Result wayHome(
            @QueryParam("routeId") @Parameter(description = "Saved route; default the first one")
                    Long routeId) {
        long id = current.id();
        SavedRoute route = route(id, routeId);
        Long rid = route == null ? null : route.id;

        WebUntisCredential credential = WebUntisCredential.findById(id);
        if (credential == null) {
            return Result.nothing(Status.NOT_CONNECTED, rid);
        }
        if (credential.rejectedAt != null) {
            return Result.nothing(Status.NEEDS_RECONNECT, rid);
        }

        Instant now = clock.instant();
        LocalDate today = now.atZone(LeaveBy.VIENNA).toLocalDate();
        LastLessonCache day;
        try {
            day = today(id, today, now);
        } catch (WebUntisException e) {
            if (e.reason() == WebUntisException.Reason.KEY_REJECTED) {
                return Result.nothing(Status.NEEDS_RECONNECT, rid);
            }
            throw unavailable(null);
        }
        if (day == null) {
            return Result.nothing(Status.NOT_CONNECTED, rid);
        }
        if (day.endAt == null) {
            return new Result(
                    Status.NO_LESSONS,
                    rid,
                    today,
                    null,
                    vienna(day.plannedEndAt),
                    false,
                    List.of());
        }
        if (route == null) {
            return about(Status.NO_ROUTE, null, day);
        }
        if (now.isBefore(day.endAt.minus(BEFORE))) {
            return about(Status.TOO_EARLY, rid, day);
        }
        if (now.isAfter(day.endAt.plus(AFTER))) {
            return about(Status.OVER, rid, day);
        }

        // Back from school: the walk to the stop is the route's walk between school and school
        // stop.
        Duration toStop = Duration.ofMinutes(route.walkToSchoolMinutes);
        Instant leaveFrom = day.endAt.isAfter(now) ? day.endAt : now;
        List<Connection> found;
        try {
            found =
                    connections.departingAfter(
                            route.schoolStopId,
                            route.homeStopId,
                            requestTime(day.endAt, now, toStop));
        } catch (ConnectionSource.Unavailable e) {
            throw unavailable(e.retryAfter);
        }
        List<Ride> rides =
                liveDelays.complete(found, route.schoolStopId, route.homeStopId).stream()
                        .filter(c -> !c.departure().minus(toStop).isBefore(leaveFrom))
                        .sorted(
                                Comparator.comparing(Connection::departure)
                                        .thenComparing(Connection::arrival))
                        .limit(SHOWN)
                        .map(c -> ride(c, toStop))
                        .toList();
        return new Result(
                rides.isEmpty() ? Status.NO_CONNECTION : Status.OK,
                rid,
                today,
                vienna(day.endAt),
                vienna(day.plannedEndAt),
                day.endsEarly(),
                rides);
    }

    /**
     * When to ask for departures: the end of the lesson plus the walk, or once that has passed, now
     * plus the walk rounded down to {@link #STEP}. Stable for a quarter of an hour, so the answer
     * comes from the cache.
     */
    static Instant requestTime(Instant lessonEnd, Instant now, Duration toStop) {
        Instant fromLesson = lessonEnd.plus(toStop);
        Instant fromNow = now.plus(toStop);
        if (!fromNow.isAfter(fromLesson)) {
            return fromLesson;
        }
        long step = STEP.toSeconds();
        Instant rounded =
                Instant.ofEpochSecond(Math.floorDiv(fromNow.getEpochSecond(), step) * step);
        return rounded.isAfter(fromLesson) ? rounded : fromLesson;
    }

    /**
     * Today's last lesson, read again from WebUntis if it is from another day or older than {@code
     * refresh}.
     */
    private LastLessonCache today(long studentId, LocalDate today, Instant now) {
        LastLessonCache c = LastLessonCache.findById(studentId);
        if (c != null && c.lessonDate.equals(today) && c.syncedAt.plus(refresh).isAfter(now)) {
            return c;
        }
        return sync.syncLastLesson(studentId, today, now).orElse(null);
    }

    private SavedRoute route(long studentId, Long routeId) {
        if (routeId == null) {
            return SavedRoute.<SavedRoute>find("studentId = ?1 order by id", studentId)
                    .firstResult();
        }
        SavedRoute route = SavedRoute.findById(routeId);
        // Another student's route looks missing, like in RouteResource (S02).
        if (route == null || route.studentId != studentId) {
            throw new NotFoundException();
        }
        return route;
    }

    private static Result about(Status status, Long routeId, LastLessonCache day) {
        return new Result(
                status,
                routeId,
                day.lessonDate,
                vienna(day.endAt),
                vienna(day.plannedEndAt),
                day.endsEarly(),
                List.of());
    }

    private static Ride ride(Connection c, Duration toStop) {
        return new Ride(
                c.line(),
                vienna(c.departure().minus(toStop)),
                vienna(c.plannedDeparture()),
                vienna(c.departure()),
                vienna(c.plannedArrival()),
                vienna(c.arrival()),
                c.predicted() ? LeaveBy.Source.PREDICTION : LeaveBy.Source.TIMETABLE);
    }

    private static OffsetDateTime vienna(Instant t) {
        return t == null ? null : t.atZone(LeaveBy.VIENNA).toOffsetDateTime();
    }

    private static WebApplicationException unavailable(Duration retryAfter) {
        Response.ResponseBuilder res = Response.status(503);
        if (retryAfter != null) {
            res.header("Retry-After", Math.max(1, (retryAfter.toMillis() + 999) / 1000));
        }
        return new WebApplicationException(res.build());
    }
}
