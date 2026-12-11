package at.leoway.api.stops;

import at.leoway.api.Errors;
import at.leoway.api.motis.MotisPlaces;
import at.leoway.api.security.Roles;
import at.leoway.api.stops.StopFinder.Stop;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.ServiceUnavailableException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * Stop and address search for the route editor (#126) and the stops near an address with the walk
 * to them (#127).
 *
 * <p>L02: an address is only used for the search. Both endpoints are POST so the address text and
 * coordinates are in the body, never in a URL that nginx or a proxy writes to its access log;
 * nothing here stores, caches or logs them. Only the stop the student picks is saved.
 */
@Path("/places")
@RolesAllowed(Roles.STUDENT)
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@Tag(
        name = "Places",
        description = "Stops and addresses for the route editor. Addresses are never stored (L02).")
public class PlaceResource {
    public enum Kind {
        STOP,
        ADDRESS
    }

    /** A search result. {@code id} is the stop id for a stop and null for an address. */
    @Schema(name = "Place")
    public record Place(Kind kind, String id, String name, Double latitude, Double longitude) {}

    @Schema(name = "PlaceSearch")
    public record Search(
            @Schema(
                            description = "Part of a stop name or an address, 2 to 60 characters",
                            examples = "Limesstraße 12")
                    String q) {}

    @Schema(name = "Point")
    public record Point(Double latitude, Double longitude) {}

    @Inject StopFinder stops;
    @Inject MotisPlaces places;

    @POST
    @Path("/search")
    @Operation(
            summary = "Search stops and addresses, stops first",
            description =
                    "At most 10 stops, then at most 5 addresses. Addresses come from our MOTIS"
                            + " server; if it can't be reached only stops are returned.")
    @APIResponse(
            responseCode = "200",
            description = "Stops first, then addresses; empty if nothing matches")
    @APIResponse(
            responseCode = "400",
            description = "q is missing, shorter than 2 or longer than 60 characters",
            content =
                    @Content(
                            mediaType = MediaType.APPLICATION_JSON,
                            schema = @Schema(implementation = Errors.class)))
    @APIResponse(
            responseCode = "429",
            description = "Too many new searches right now; see Retry-After (seconds)")
    @APIResponse(
            responseCode = "503",
            description = "Neither stops nor addresses can be searched right now")
    public List<Place> search(Search body) {
        String query = body == null || body.q() == null ? "" : body.q().strip();
        if (query.length() < StopResource.MIN_QUERY || query.length() > StopResource.MAX_QUERY) {
            throw Errors.badRequest(
                    "q must have "
                            + StopResource.MIN_QUERY
                            + " to "
                            + StopResource.MAX_QUERY
                            + " characters");
        }
        List<Place> result = new ArrayList<>();
        boolean stopsFailed = false;
        try {
            for (Stop s : stops.search(query)) {
                result.add(new Place(Kind.STOP, s.id(), s.name(), s.latitude(), s.longitude()));
            }
        } catch (StopFinder.Busy e) {
            long seconds = Math.max(1, (e.retryAfter.toMillis() + 999) / 1000);
            throw new WebApplicationException(
                    Response.status(429).header("Retry-After", seconds).build());
        } catch (IOException e) {
            stopsFailed = true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("search unavailable");
        }
        try {
            for (MotisPlaces.Address a : places.addresses(query)) {
                result.add(new Place(Kind.ADDRESS, null, a.name(), a.latitude(), a.longitude()));
            }
        } catch (IOException e) {
            // Addresses are an extra; stops alone are still a useful answer.
            if (stopsFailed) {
                throw new ServiceUnavailableException("search unavailable");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("search unavailable");
        }
        return result;
    }

    @POST
    @Path("/nearby-stops")
    @Operation(
            summary = "Stops near a point with the walk to them, nearest first",
            description =
                    "For an address picked in the search: at most 5 stops within 20 minutes on"
                        + " foot, one per station. The point is used for this answer only and is"
                        + " not stored.")
    @APIResponse(
            responseCode = "200",
            description = "Nearby stops; empty if none is within 20 minutes on foot")
    @APIResponse(
            responseCode = "400",
            description = "latitude or longitude missing or out of range",
            content =
                    @Content(
                            mediaType = MediaType.APPLICATION_JSON,
                            schema = @Schema(implementation = Errors.class)))
    @APIResponse(responseCode = "503", description = "Our MOTIS server can't be reached")
    public List<MotisPlaces.NearbyStop> nearbyStops(Point point) {
        if (point == null
                || point.latitude() == null
                || point.longitude() == null
                || !Double.isFinite(point.latitude())
                || !Double.isFinite(point.longitude())
                || Math.abs(point.latitude()) > 90
                || Math.abs(point.longitude()) > 180) {
            throw Errors.badRequest("latitude must be -90 to 90 and longitude -180 to 180");
        }
        try {
            return places.nearbyStops(point.latitude(), point.longitude());
        } catch (IOException e) {
            throw new ServiceUnavailableException("nearby stops unavailable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("nearby stops unavailable");
        }
    }
}
