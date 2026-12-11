package at.leoway.api.architecture;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.jboss.resteasy.reactive.RestQuery;
import org.junit.jupiter.api.Test;

/** Each rule from {@link ArchitectureRules} flags the bad example and accepts the good one. */
class ArchitectureRulesTest {

    @Test
    void readingTheSystemClockIsFlagged() {
        assertViolated(
                ArchitectureRules.CURRENT_TIME_COMES_FROM_INJECTED_CLOCK, ReadsSystemClock.class);
        assertViolated(
                ArchitectureRules.CURRENT_TIME_COMES_FROM_INJECTED_CLOCK, CallsInstantNow.class);
    }

    @Test
    void readingAnInjectedClockIsAccepted() {
        assertAccepted(
                ArchitectureRules.CURRENT_TIME_COMES_FROM_INJECTED_CLOCK, UsesInjectedClock.class);
    }

    @Test
    void handWrittenHttpClientIsFlagged() {
        assertViolated(ArchitectureRules.HTTP_GOES_THROUGH_REST_CLIENTS, BuildsHttpClient.class);
    }

    @Test
    void resourceCallingAnotherResourceIsFlagged() {
        assertViolated(
                ArchitectureRules.RESOURCES_DO_NOT_CALL_OTHER_RESOURCES,
                CallingResource.class,
                CalledResource.class);
    }

    @Test
    void resourceOnItsOwnIsAccepted() {
        assertAccepted(
                ArchitectureRules.RESOURCES_DO_NOT_CALL_OTHER_RESOURCES, CalledResource.class);
    }

    @Test
    void stringQueryParameterWithoutConstraintIsFlagged() {
        assertViolated(
                ArchitectureRules.QUERY_PARAMETERS_ARE_TYPED_OR_VALIDATED,
                StringDateResource.class);
    }

    @Test
    void typedQueryParameterIsAccepted() {
        assertAccepted(
                ArchitectureRules.QUERY_PARAMETERS_ARE_TYPED_OR_VALIDATED, TypedDateResource.class);
    }

    @Test
    void stringRestQueryParameterWithoutConstraintIsFlagged() {
        assertViolated(
                ArchitectureRules.QUERY_PARAMETERS_ARE_TYPED_OR_VALIDATED,
                StringRestQueryResource.class);
    }

    @Test
    void typedRestQueryParameterIsAccepted() {
        assertAccepted(
                ArchitectureRules.QUERY_PARAMETERS_ARE_TYPED_OR_VALIDATED,
                TypedRestQueryResource.class);
    }

    @Test
    void stringQueryFieldOfABeanParamIsFlagged() {
        assertViolated(
                ArchitectureRules.QUERY_PARAMETERS_ARE_TYPED_OR_VALIDATED, StringQueryBean.class);
    }

    @Test
    void typedQueryFieldOfABeanParamIsAccepted() {
        assertAccepted(
                ArchitectureRules.QUERY_PARAMETERS_ARE_TYPED_OR_VALIDATED, TypedQueryBean.class);
    }

    @Test
    void vagueMethodNameIsFlagged() {
        assertViolated(ArchitectureRules.METHOD_NAMES_SAY_WHAT_THEY_DO, VagueNames.class);
    }

    @Test
    void descriptiveMethodNameAndRecordAccessorAreAccepted() {
        assertAccepted(
                ArchitectureRules.METHOD_NAMES_SAY_WHAT_THEY_DO,
                DescriptiveNames.class,
                Trip.class);
    }

    private static void assertViolated(ArchRule rule, Class<?>... examples) {
        assertTrue(
                rule.evaluate(importClasses(examples)).hasViolation(),
                () -> rule + " should flag the example");
    }

    private static void assertAccepted(ArchRule rule, Class<?>... examples) {
        var result = rule.evaluate(importClasses(examples));
        assertFalse(
                result.hasViolation(),
                () -> String.join("\n", result.getFailureReport().getDetails()));
    }

    private static JavaClasses importClasses(Class<?>... examples) {
        return new ClassFileImporter().importClasses(examples);
    }

    static class ReadsSystemClock {
        Instant now() {
            return Clock.systemUTC().instant();
        }
    }

    static class CallsInstantNow {
        Instant now() {
            return Instant.now();
        }
    }

    static class UsesInjectedClock {
        private final Clock clock;

        UsesInjectedClock(Clock clock) {
            this.clock = clock;
        }

        Instant now() {
            return Instant.now(clock);
        }
    }

    static class BuildsHttpClient {
        Object fetch() {
            return HttpClient.newHttpClient().sendAsync(null, null);
        }

        URI target() {
            return URI.create("https://example.org");
        }
    }

    @Path("/called")
    static class CalledResource {
        @GET
        public String answer() {
            return "ok";
        }
    }

    @Path("/calling")
    static class CallingResource {
        @GET
        public String answer() {
            return new CalledResource().answer();
        }
    }

    @Path("/string-date")
    static class StringDateResource {
        @GET
        public String list(@QueryParam("from") String from) {
            return from;
        }
    }

    @Path("/typed-date")
    static class TypedDateResource {
        @GET
        public String list(@QueryParam("from") LocalDate from) {
            return String.valueOf(from);
        }
    }

    @Path("/string-rest-query")
    static class StringRestQueryResource {
        @GET
        public String list(@RestQuery String from) {
            return from;
        }
    }

    @Path("/typed-rest-query")
    static class TypedRestQueryResource {
        @GET
        public String list(@RestQuery LocalDate from) {
            return String.valueOf(from);
        }
    }

    static class StringQueryBean {
        @RestQuery String from;
    }

    static class TypedQueryBean {
        @RestQuery LocalDate from;
    }

    static class VagueNames {
        String cell(String value) {
            return value;
        }
    }

    static class DescriptiveNames {
        String escapeCsvCell(String value) {
            return value;
        }
    }

    record Trip(LocalDate date) {}
}
