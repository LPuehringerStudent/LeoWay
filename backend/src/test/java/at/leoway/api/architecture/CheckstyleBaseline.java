package at.leoway.api.architecture;

import com.puppycrawl.tools.checkstyle.Checker;
import com.puppycrawl.tools.checkstyle.ConfigurationLoader;
import com.puppycrawl.tools.checkstyle.PropertiesExpander;
import com.puppycrawl.tools.checkstyle.api.AuditEvent;
import com.puppycrawl.tools.checkstyle.api.AuditListener;
import com.puppycrawl.tools.checkstyle.api.CheckstyleException;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Finds entries in a Checkstyle suppressions file that no longer hide any violation. */
final class CheckstyleBaseline {

    private CheckstyleBaseline() {}

    /**
     * Runs Checkstyle with {@code config} (no suppressions) over the Java files in {@code
     * sourceRoot} and returns every suppressed check, as {@code "<check> in <files pattern>"}, that
     * fires in none of the matching files.
     */
    static List<String> findStaleSuppressions(Path config, Path suppressions, Path sourceRoot) {
        Map<String, Set<String>> violatedChecksByFile =
                runCheckstyle(config, javaFilesIn(sourceRoot));
        List<String> stale = new ArrayList<>();
        for (Suppression suppression : readSuppressions(suppressions)) {
            Pattern files = Pattern.compile(suppression.filesPattern());
            Set<String> violatedChecks = new HashSet<>();
            violatedChecksByFile.forEach((file, checks) -> {
                if (files.matcher(file).find()) {
                    violatedChecks.addAll(checks);
                }
            });
            for (String check : suppression.checks()) {
                if (!violatedChecks.contains(check)) {
                    stale.add(check + " in " + suppression.filesPattern());
                }
            }
        }
        return stale.stream().distinct().sorted().toList();
    }

    private record Suppression(List<String> checks, String filesPattern) {}

    private static List<Suppression> readSuppressions(Path suppressions) {
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(
                    "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            NodeList entries =
                    factory.newDocumentBuilder()
                            .parse(suppressions.toFile())
                            .getElementsByTagName("suppress");
            List<Suppression> result = new ArrayList<>();
            for (int i = 0; i < entries.getLength(); i++) {
                Element entry = (Element) entries.item(i);
                result.add(
                        new Suppression(
                                List.of(entry.getAttribute("checks").split("\\|")),
                                entry.getAttribute("files")));
            }
            return result;
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot read " + suppressions, ex);
        }
    }

    private static List<File> javaFilesIn(Path sourceRoot) {
        try (Stream<Path> paths = Files.walk(sourceRoot)) {
            return paths.filter(path -> path.toString().endsWith(".java"))
                    .map(Path::toFile)
                    .toList();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Returns, per file path, the short names of the checks that reported a violation. */
    private static Map<String, Set<String>> runCheckstyle(Path config, List<File> files) {
        Map<String, Set<String>> violatedChecksByFile = new HashMap<>();
        Checker checker = new Checker();
        try {
            checker.setModuleClassLoader(Checker.class.getClassLoader());
            checker.configure(
                    ConfigurationLoader.loadConfiguration(
                            config.toString(), new PropertiesExpander(new Properties())));
            checker.addListener(
                    new ViolationCollector((file, check) ->
                            violatedChecksByFile
                                    .computeIfAbsent(file, ignored -> new HashSet<>())
                                    .add(check)));
            checker.process(files);
        } catch (CheckstyleException ex) {
            throw new IllegalStateException("Checkstyle failed", ex);
        } finally {
            checker.destroy();
        }
        return violatedChecksByFile;
    }

    private interface ViolationSink {
        void record(String file, String check);
    }

    private record ViolationCollector(ViolationSink sink) implements AuditListener {

        @Override
        public void addError(AuditEvent event) {
            String sourceClass = event.getSourceName();
            String simpleName = sourceClass.substring(sourceClass.lastIndexOf('.') + 1);
            sink.record(event.getFileName(), simpleName.replaceFirst("Check$", ""));
        }

        @Override
        public void addException(AuditEvent event, Throwable throwable) {
            throw new IllegalStateException(
                    "Checkstyle could not parse " + event.getFileName(), throwable);
        }

        @Override
        public void auditStarted(AuditEvent event) {}

        @Override
        public void auditFinished(AuditEvent event) {}

        @Override
        public void fileStarted(AuditEvent event) {}

        @Override
        public void fileFinished(AuditEvent event) {}
    }
}
