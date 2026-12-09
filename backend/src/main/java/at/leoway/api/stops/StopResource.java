package at.leoway.api.stops;

import at.leoway.api.Errors;
import at.leoway.api.security.Roles;
import at.leoway.api.stops.StopFinder.Stop;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.ServiceUnavailableException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import at.leoway.api.motis.MotisPlaces;
import at.leoway.api.motis.MotisShapes;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.logging.Logger;

/**
 * Stop search for accounts with student access (F02). Every uncached search uses the one request slot shared by
 * everyone (see {@link StopFinder}), so an anonymous script could otherwise keep it busy for all students (#90).
 */
@Path("/stops")
@RolesAllowed(Roles.STUDENT)
@Tag(name = "Stops", description = "Public-transport stops from the configured planner (MOTIS or Linz AG). Stops only; addresses are in Places.")
public class StopResource {
    private static final Logger LOG = Logger.getLogger(StopResource.class);
    static final int MIN_QUERY = 2;
    static final int MAX_QUERY = 60;

    @Inject
    StopFinder finder;

    @Inject
    MotisPlaces places;

    @Inject
    MotisShapes shapes;

    /** HTL Leonding, Limesstraße 12-14 (#127). */
    @ConfigProperty(name = "leoway.school.latitude", defaultValue = "48.2687001")
    double schoolLatitude;

    @ConfigProperty(name = "leoway.school.longitude", defaultValue = "14.2510922")
    double schoolLongitude;

    /** {@code minutes} is null if no walk was found, so the student enters it. */
    @Schema(name = "WalkEstimate")
    public record Walk(Integer minutes) {}

    @GET
    @Path("/walk-to-school")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Estimated walk from a stop to HTL Leonding in minutes (#127)",
            description = "A suggestion for the route editor, computed on our MOTIS server's OpenStreetMap data. "
                    + "minutes is null if no walk within an hour is found.")
    @APIResponse(responseCode = "200", description = "The estimate")
    @APIResponse(responseCode = "400", description = "stopId is missing or longer than 60 characters",
            content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = Errors.class)))
    @APIResponse(responseCode = "404", description = "The stop is unknown or has no position")
    @APIResponse(responseCode = "429", description = "Too many new stop lookups right now; see Retry-After (seconds)")
    @APIResponse(responseCode = "503", description = "The stop finder or our MOTIS server can't be reached")
    public Walk walkToSchool(@Parameter(description = "A stop id from the search") @QueryParam("stopId") String stopId) {
        String id = stopId == null ? "" : stopId.strip();
        if (id.isEmpty() || id.length() > MAX_QUERY) throw Errors.badRequest("stopId must have 1 to " + MAX_QUERY + " characters");
        try {
            Optional<Stop> stop = finder.search(id).stream().filter(s -> s.id().equals(id)).findFirst();
            if (stop.isEmpty() || stop.get().latitude() == null || stop.get().longitude() == null) {
                throw new jakarta.ws.rs.NotFoundException();
            }
            return new Walk(places.walkMinutes(stop.get().latitude(), stop.get().longitude(), schoolLatitude,
                    schoolLongitude).orElse(null));
        } catch (StopFinder.Busy e) {
            long seconds = Math.max(1, (e.retryAfter.toMillis() + 999) / 1000);
            throw new WebApplicationException(Response.status(429).header("Retry-After", seconds).build());
        } catch (IOException e) {
            LOG.warnf("Walk estimate failed: %s", e.getMessage());
            throw new ServiceUnavailableException("walk estimate unavailable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("walk estimate unavailable");
        }
    }

    /**
     * @param walking true for a walk (shown dotted), false for a ride
     * @param line the line, e.g. "3" or "11"; empty for walks
     * @param points [latitude, longitude] pairs along the way
     */
    @Schema(name = "TripShapeLeg")
    public record ShapeLeg(String mode, boolean walking, String line, String from, String to,
            java.time.OffsetDateTime departure, java.time.OffsetDateTime arrival,
            @Schema(description = "[latitude, longitude] pairs") List<double[]> points) {}

    /** {@code legs} is empty if MOTIS finds no trip; the map then shows a straight line. */
    @Schema(name = "TripShape")
    public record Shape(List<ShapeLeg> legs) {}

    @GET
    @Path("/trip-shape")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "The way a typical morning trip between two stops takes, for the route map (#141)",
            description = "Lines, changes and the path of each leg of the trip that arrives by 07:55 on the next "
                    + "weekday, from our MOTIS server. Stops only, no addresses. Times in Vienna time.")
    @APIResponse(responseCode = "200", description = "The legs; empty if no trip was found")
    @APIResponse(responseCode = "400", description = "from or to is missing or longer than 60 characters",
            content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = Errors.class)))
    @APIResponse(responseCode = "503", description = "Our MOTIS server can't be reached or doesn't know a stop")
    public Shape tripShape(@Parameter(description = "Home stop id") @QueryParam("from") String from,
            @Parameter(description = "School stop id") @QueryParam("to") String to) {
        String a = from == null ? "" : from.strip();
        String b = to == null ? "" : to.strip();
        if (a.isEmpty() || a.length() > MAX_QUERY || b.isEmpty() || b.length() > MAX_QUERY) {
            throw Errors.badRequest("from and to must have 1 to " + MAX_QUERY + " characters");
        }
        try {
            return new Shape(shapes.trip(a, b).stream().map(l -> new ShapeLeg(l.mode(), l.walking(), l.line(),
                    l.from(), l.to(), vienna(l.departure()), vienna(l.arrival()), l.points())).toList());
        } catch (IOException e) {
            LOG.warnf("Trip shape failed: %s", e.getMessage());
            throw new ServiceUnavailableException("trip shape unavailable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("trip shape unavailable");
        }
    }

    private static java.time.OffsetDateTime vienna(java.time.Instant time) {
        return time.atZone(at.leoway.api.leaveby.LeaveBy.VIENNA).toOffsetDateTime();
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Search stops by name, best matches first (at most 10)")
    @APIResponse(responseCode = "200", description = "Matching stops; empty if none match")
    @APIResponse(responseCode = "400", description = "q is missing, shorter than 2 or longer than 60 characters",
            content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = Errors.class)))
    @APIResponse(responseCode = "429", description = "Too many new searches right now; see Retry-After (seconds)")
    @APIResponse(responseCode = "503", description = "Neither the selected stop finder nor its backup can be reached")
    public List<Stop> search(@Parameter(description = "Part of the stop name, e.g. Meixnerkr") @QueryParam("q") String q) {
        String query = q == null ? "" : q.strip();
        if (query.length() < MIN_QUERY || query.length() > MAX_QUERY) {
            throw Errors.badRequest("q must have " + MIN_QUERY + " to " + MAX_QUERY + " characters");
        }
        try {
            return finder.search(query);
        } catch (StopFinder.Busy e) {
            long seconds = Math.max(1, (e.retryAfter.toMillis() + 999) / 1000);
            throw new WebApplicationException(Response.status(429).header("Retry-After", seconds).build());
        } catch (IOException e) {
            LOG.warnf("Stop search failed: %s", e.getMessage());
            throw new ServiceUnavailableException("stop search unavailable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("stop search unavailable");
        }
    }
}
