package at.leoway.api.security;

import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.IdentityProvider;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.TrustedAuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.Set;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Restores the identity from the encrypted session cookie on every request, without calling
 * WebUntis. Roles are derived again from config, so removing someone from {@code leoway.admins}
 * takes effect at once. A deleted account keeps a valid cookie until it expires, but {@link
 * CurrentStudent} then answers 403.
 */
@ApplicationScoped
public class SessionIdentityProvider implements IdentityProvider<TrustedAuthenticationRequest> {
    // Empty or unset LEOWAY_ADMINS means no admins.
    @ConfigProperty(name = "leoway.admins")
    Optional<Set<String>> admins;

    @Override
    public Class<TrustedAuthenticationRequest> getRequestType() {
        return TrustedAuthenticationRequest.class;
    }

    @Override
    public Uni<SecurityIdentity> authenticate(
            TrustedAuthenticationRequest request, AuthenticationRequestContext context) {
        String username = request.getPrincipal();
        var identity =
                QuarkusSecurityIdentity.builder()
                        .setPrincipal(new QuarkusPrincipal(username))
                        .addRole(Roles.STUDENT);
        if (admins.orElse(Set.of()).contains(username)) {
            identity.addRole(Roles.ADMIN);
        }
        return Uni.createFrom().item(identity.build());
    }
}
