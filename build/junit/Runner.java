package build.junit;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;
import org.junit.platform.reporting.legacy.xml.LegacyXmlReportGeneratingListener;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

/** Runs one test class. Exit 1: a test failed. Exit 2: no test found. Exit 3: a skip not in allowed_skips. */
public final class Runner {
    public static void main(String[] args) throws Exception {
        String cls = args[0];
        Set<String> allowed = new HashSet<>(Arrays.asList(System.getProperty("junit.allowed_skips", "").split(",")));
        Path reports = Files.createTempDirectory(Path.of(System.getenv("TEST_TMPDIR")), "reports");
        List<String> unlisted = new ArrayList<>();
        TestExecutionListener skips = new TestExecutionListener() {
            @Override public void executionSkipped(TestIdentifier t, String reason) { note(t); }
            @Override public void executionFinished(TestIdentifier t, TestExecutionResult r) {
                if (r.getStatus() == TestExecutionResult.Status.ABORTED) note(t);
            }
            private void note(TestIdentifier t) {
                String name = t.getSource().map(s -> s instanceof MethodSource
                        ? ((MethodSource) s).getClassName() + "#" + ((MethodSource) s).getMethodName()
                        : s instanceof ClassSource ? ((ClassSource) s).getClassName() + "#*" : t.getDisplayName())
                        .orElse(t.getDisplayName());
                if (!allowed.contains(name)) unlisted.add(name);
            }
        };
        SummaryGeneratingListener summary = new SummaryGeneratingListener();
        PrintWriter out = new PrintWriter(System.out, true);
        Launcher launcher = LauncherFactory.create();
        launcher.execute(LauncherDiscoveryRequestBuilder.request().selectors(selectClass(cls)).build(),
                summary, skips, new LegacyXmlReportGeneratingListener(reports, out));
        TestExecutionSummary s = summary.getSummary();
        s.printTo(out);
        s.printFailuresTo(out);
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<testsuites>\n");
        try (DirectoryStream<Path> files = Files.newDirectoryStream(reports, "TEST-*.xml")) {
            for (Path f : files) {
                xml.append(Files.readString(f, StandardCharsets.UTF_8).replaceFirst("<\\?xml[^>]*\\?>", "")).append('\n');
            }
        }
        String target = System.getenv("XML_OUTPUT_FILE");
        if (target != null) {
            Files.writeString(Path.of(target), xml.append("</testsuites>\n"), StandardCharsets.UTF_8);
        }
        if (s.getTotalFailureCount() > 0) {
            System.exit(1);
        }
        if (s.getTestsFoundCount() == 0) {
            out.println("junit5_test: no test found in " + cls);
            System.exit(2);
        }
        if (!unlisted.isEmpty()) {
            out.println("junit5_test: skipped and not in allowed_skips: " + unlisted);
            System.exit(3);
        }
    }
}
