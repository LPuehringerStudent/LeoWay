package at.leoway.api.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.freeze.FreezingArchRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Runs the code conventions against the production code (CONTRIBUTING.md, "Code conventions").
 *
 * <p>Violations that existed when a rule was added are frozen in {@code
 * src/test/resources/archunit_store}: they do not fail the build, every new one does. Fixing a
 * frozen violation removes it from the store; commit the smaller store with the fix (CI checks that
 * it is committed). Never add entries to the store by hand.
 */
class ArchitectureTest {

    private static JavaClasses productionClasses;

    @BeforeAll
    static void importProductionClasses() {
        productionClasses =
                new ClassFileImporter()
                        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                        .importPackages("at.leoway.api");
    }

    @Test
    void currentTimeComesFromInjectedClock() {
        check(ArchitectureRules.CURRENT_TIME_COMES_FROM_INJECTED_CLOCK);
    }

    @Test
    void httpGoesThroughRestClients() {
        check(ArchitectureRules.HTTP_GOES_THROUGH_REST_CLIENTS);
    }

    @Test
    void resourcesDoNotCallOtherResources() {
        check(ArchitectureRules.RESOURCES_DO_NOT_CALL_OTHER_RESOURCES);
    }

    @Test
    void featurePackagesAreFreeOfCycles() {
        check(ArchitectureRules.FEATURE_PACKAGES_ARE_FREE_OF_CYCLES);
    }

    @Test
    void queryParametersAreTypedOrValidated() {
        check(ArchitectureRules.QUERY_PARAMETERS_ARE_TYPED_OR_VALIDATED);
    }

    @Test
    void methodNamesSayWhatTheyDo() {
        check(ArchitectureRules.METHOD_NAMES_SAY_WHAT_THEY_DO);
    }

    private static void check(ArchRule rule) {
        FreezingArchRule.freeze(rule).check(productionClasses);
    }
}
