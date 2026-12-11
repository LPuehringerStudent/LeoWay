package at.leoway.api.appeals;

import at.leoway.api.domain.DelayAppeal;
import at.leoway.api.security.CurrentStudent;
import at.leoway.api.security.Roles;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * Revoking a delay appeal's verification link (#136, F07). Drafting is {@code POST
 * /api/me/lateness/{id}/appeal} ({@link AppealService}). Only the student's own appeals (S02);
 * anything else looks missing (404).
 */
@Path("/me/appeals")
@RolesAllowed(Roles.STUDENT)
@ApplicationScoped
@Tag(
        name = "Appeals",
        description = "Delay appeals to the form teacher with a verification link (F07).")
public class AppealResource {
    @Inject CurrentStudent current;

    @Inject AppealService appeals;

    @DELETE
    @Path("/{id}")
    @Transactional
    @Operation(
            summary = "Revoke one of my appeals",
            description =
                    "Its verification link shows \"Link not valid\" "
                            + "from now on. Revoking twice is fine.")
    @APIResponse(responseCode = "204", description = "Revoked")
    @APIResponse(responseCode = "404", description = "No such appeal of this student")
    public void revoke(@PathParam("id") long id) {
        DelayAppeal a = DelayAppeal.findById(id);
        if (a == null || a.studentId != current.id()) {
            throw new NotFoundException();
        }
        appeals.revoke(a);
    }
}
