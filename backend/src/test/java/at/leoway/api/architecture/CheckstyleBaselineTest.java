package at.leoway.api.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The Checkstyle baseline ({@code checkstyle-suppressions.xml}) only shrinks: an entry whose file
 * no longer has that violation must be deleted. Checkstyle itself ignores unused suppressions, so
 * this test enforces it (#183).
 */
class CheckstyleBaselineTest {

    private static final Path CONFIG = Path.of("checkstyle.xml");
    private static final Path FIXTURES = Path.of("src/test/resources/checkstyle-baseline");

    @Test
    void reportsSuppressionsThatNoLongerMatchAViolation() {
        List<String> stale =
                CheckstyleBaseline.findStaleSuppressions(
                        CONFIG, FIXTURES.resolve("suppressions.xml"), FIXTURES.resolve("src"));

        assertEquals(
                List.of(
                        "NeedBraces in src[\\\\/]Dirty\\.java$",
                        "ParameterName in src[\\\\/]Clean\\.java$",
                        "ParameterName in src[\\\\/]Missing\\.java$"),
                stale);
    }

    @Test
    void productionBaselineHasNoStaleSuppressions() {
        List<String> stale =
                CheckstyleBaseline.findStaleSuppressions(
                        CONFIG, Path.of("checkstyle-suppressions.xml"), Path.of("src"));

        assertEquals(
                List.of(),
                stale,
                "Delete these entries from checkstyle-suppressions.xml; the files are clean now");
    }
}
