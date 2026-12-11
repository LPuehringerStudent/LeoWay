package at.leoway.api.me;

import at.leoway.api.domain.DeletedAccount;
import at.leoway.api.domain.Student;
import at.leoway.api.security.CurrentStudent;
import at.leoway.api.security.Roles;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import java.time.Instant;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.logging.Logger;

@Path("/me")
@RolesAllowed(Roles.STUDENT)
@Tag(name = "Account", description = "The logged-in student's own account.")
public class MeResource {
    private static final Logger LOG = Logger.getLogger(MeResource.class);

    public record Me(String username, Instant createdAt) {}

    @Inject CurrentStudent current;

    @GET
    @Operation(summary = "Show the logged-in student")
    @APIResponse(responseCode = "200", description = "The student")
    @APIResponse(responseCode = "401", description = "Not logged in")
    @APIResponse(responseCode = "403", description = "No student account")
    public Me me() {
        Student s = current.get();
        return new Me(s.username, s.createdAt);
    }

    /**
     * Deletes the account and its private data through foreign-key cascades (L02, L03). Public
     * transit delay records stay. The id is kept in {@code deleted_account}, so a backup restore
     * deletes the account again (#55, A13).
     */
    @DELETE
    @Operation(
            summary = "Delete the account and all private data",
            description =
                    "Removes the WebUntis key, cached timetable, saved routes, alert channels,"
                            + " lateness entries, appeals and warnings. Recorded public transport"
                            + " delays stay (L02, L03).")
    @APIResponse(responseCode = "204", description = "Deleted")
    @APIResponse(responseCode = "401", description = "Not logged in")
    @APIResponse(responseCode = "403", description = "No student account")
    @Transactional
    public void delete() {
        long id = current.id();
        Student.deleteById(id);
        DeletedAccount gone = new DeletedAccount();
        gone.studentId = id;
        gone.persist();
        // Id only: usernames are personal data and stay out of the log.
        LOG.infof("account %d deleted", id);
    }
}
