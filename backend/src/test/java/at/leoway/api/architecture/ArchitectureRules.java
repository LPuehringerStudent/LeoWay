package at.leoway.api.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.properties.CanBeAnnotated;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Set;

/**
 * Code conventions from CONTRIBUTING.md that a machine can check. {@link ArchitectureTest} runs
 * them against the production code with the existing violations frozen; {@link
 * ArchitectureRulesTest} proves each rule catches what it should.
 */
final class ArchitectureRules {

    static final String TIME_PACKAGE = "at.leoway.api.time..";

    /**
     * Method names that say nothing about what the method does (see the code scan for Sprint 4).
     */
    static final Set<String> VAGUE_METHOD_NAMES =
            Set.of(
                    "about", "calc", "cell", "data", "date", "do", "doIt", "handle", "helper",
                    "info", "item", "number", "process", "stuff", "thing", "time", "tmp", "util",
                    "value");

    static final ArchRule CURRENT_TIME_COMES_FROM_INJECTED_CLOCK =
            noClasses()
                    .that()
                    .resideOutsideOfPackage(TIME_PACKAGE)
                    .should()
                    .callMethod(Clock.class, "systemUTC")
                    .orShould()
                    .callMethod(Clock.class, "systemDefaultZone")
                    .orShould()
                    .callMethod(Instant.class, "now")
                    .orShould()
                    .callMethod(LocalDate.class, "now")
                    .orShould()
                    .callMethod(LocalTime.class, "now")
                    .orShould()
                    .callMethod(LocalDateTime.class, "now")
                    .orShould()
                    .callMethod(ZonedDateTime.class, "now")
                    .because(
                            "the current time comes from the injected CDI Clock, so tests swap it"
                                    + " with QuarkusMock instead of a useClock() setter");

    static final ArchRule HTTP_GOES_THROUGH_REST_CLIENTS =
            noClasses()
                    .should()
                    .dependOnClassesThat()
                    .belongToAnyOf(HttpClient.class)
                    .because(
                            "outgoing HTTP uses a Quarkus REST client (@RegisterRestClient) with"
                                    + " typed records");

    static final ArchRule RESOURCES_DO_NOT_CALL_OTHER_RESOURCES =
            noClasses()
                    .that()
                    .areAnnotatedWith(Path.class)
                    .should()
                    .dependOnClassesThat()
                    .areAnnotatedWith(Path.class)
                    .because("shared logic belongs in a service that both resources inject");

    static final ArchRule FEATURE_PACKAGES_ARE_FREE_OF_CYCLES =
            slices().matching("at.leoway.api.(*)..")
                    .should()
                    .beFreeOfCycles()
                    .because("feature packages depend on each other in one direction only");

    static final ArchRule QUERY_PARAMETERS_ARE_TYPED_OR_VALIDATED =
            classes()
                    .should(bindQueryParametersToTypesOrValidateThem())
                    .because(
                            "Quarkus REST binds LocalDate, enums and numbers itself; a plain String"
                                + " needs a Bean Validation constraint such as @Pattern or @Size");

    static final ArchRule METHOD_NAMES_SAY_WHAT_THEY_DO =
            methods()
                    .should(notHaveAVagueName())
                    .because(
                            "a method name is a verb phrase that says what it does, e.g."
                                    + " parseDate() or escapeCsvCell()");

    private ArchitectureRules() {}

    private static ArchCondition<JavaClass> bindQueryParametersToTypesOrValidateThem() {
        return new ArchCondition<>("bind query parameters to typed values or validate them") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                for (JavaMethod method : javaClass.getMethods()) {
                    method.getParameters().stream()
                            .filter(parameter ->
                                    isUnvalidatedStringQuery(parameter, parameter.getRawType()))
                            .forEach(parameter ->
                                    events.add(
                                            SimpleConditionEvent.violated(
                                                    method,
                                                    "Parameter %d of %s is an unvalidated String query parameter"
                                                            .formatted(
                                                                    parameter.getIndex(),
                                                                    method.getFullName()))));
                }
                for (JavaField field : javaClass.getFields()) {
                    if (isUnvalidatedStringQuery(field, field.getRawType())) {
                        events.add(
                                SimpleConditionEvent.violated(
                                        field,
                                        "Field %s is an unvalidated String query parameter"
                                                .formatted(field.getFullName())));
                    }
                }
            }
        };
    }

    private static boolean isUnvalidatedStringQuery(CanBeAnnotated element, JavaClass type) {
        boolean query =
                element.isAnnotatedWith(QueryParam.class)
                        || element.isAnnotatedWith("org.jboss.resteasy.reactive.RestQuery");
        return query && type.isEquivalentTo(String.class) && !hasBeanValidationConstraint(element);
    }

    private static boolean hasBeanValidationConstraint(CanBeAnnotated element) {
        return element.isAnnotatedWith(
                DescribedPredicate.describe(
                        "a Bean Validation constraint",
                        annotation ->
                                annotation
                                        .getRawType()
                                        .getPackageName()
                                        .equals("jakarta.validation.constraints")));
    }

    private static ArchCondition<JavaMethod> notHaveAVagueName() {
        return new ArchCondition<>("not have a vague name like date(), cell() or number()") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                if (VAGUE_METHOD_NAMES.contains(method.getName()) && !isRecordAccessor(method)) {
                    events.add(
                            SimpleConditionEvent.violated(
                                    method, "%s has a vague name".formatted(method.getFullName())));
                }
            }
        };
    }

    /**
     * {@code date()} on a record with a {@code date} component is fine: the name comes from the
     * data.
     */
    private static boolean isRecordAccessor(JavaMethod method) {
        JavaClass owner = method.getOwner();
        return owner.isRecord()
                && method.getRawParameterTypes().isEmpty()
                && owner.tryGetField(method.getName()).isPresent();
    }
}
