package build.junit;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import org.junit.platform.engine.FilterResult;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.PostDiscoveryFilter;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;
import org.junit.platform.reporting.legacy.xml.LegacyXmlReportGeneratingListener;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

/**
 * Runs one test class. Exit 1: a test failed. Exit 2: no test found, or TESTBRIDGE_TEST_ONLY matches no case. Exit 3: a
 * skip not in allowed_skips.
 *
 * <p>TESTBRIDGE_TEST_ONLY (bazel test --test_filter) is a regular expression searched in "class#method", with a "$"
 * added when it holds a "#" and does not end in one, as contrib_rules_jvm's junit5 PatternFilter does. With
 * TEST_TOTAL_SHARDS the runner touches TEST_SHARD_STATUS_FILE and runs the cases whose unique id hashes to
 * TEST_SHARD_INDEX. See https://bazel.build/versions/8.4.2/reference/test-encyclopedia.
 */
public final class Runner {
    public static void main(String[] args) throws Exception {
        String cls = args[0];
        Set<String> allowed = new HashSet<>(Arrays.asList(System.getProperty("junit.allowed_skips", "").split(",")));
        Path reports = Files.createTempDirectory(Path.of(System.getenv("TEST_TMPDIR")), "reports");
        List<String> unlisted = new ArrayList<>();
        // Legacy XML name of each dynamic test -> the name Maven's Surefire writes for it.
        Map<String, String> renamed = new LinkedHashMap<>();
        TestExecutionListener skips = new TestExecutionListener() {
            @Override public void executionStarted(TestIdentifier t) { rename(t); }
            @Override public void executionSkipped(TestIdentifier t, String reason) { note(t); }
            @Override public void executionFinished(TestIdentifier t, TestExecutionResult r) {
                if (r.getStatus() == TestExecutionResult.Status.ABORTED) note(t);
            }
            private void rename(TestIdentifier t) {
                if (!t.isTest()) return;
                List<UniqueId.Segment> segments = UniqueId.parse(t.getUniqueId()).getSegments();
                int n = segments.size();
                if (n < 2 || !"dynamic-test".equals(segments.get(n - 1).getType())) return;
                // Surefire names a dynamic test "<factory>() <display name>"; the legacy XML names it "<factory>()[<index>]".
                renamed.put(t.getLegacyReportingName(), segments.get(n - 2).getValue() + " " + t.getDisplayName());
            }
            private void note(TestIdentifier t) {
                String name = t.getSource().map(s -> s instanceof MethodSource
                        ? ((MethodSource) s).getClassName() + "#" + ((MethodSource) s).getMethodName()
                        : s instanceof ClassSource ? ((ClassSource) s).getClassName() + "#*" : t.getDisplayName())
                        .orElse(t.getDisplayName());
                if (!allowed.contains(name)) unlisted.add(name);
            }
        };
        AtomicBoolean filterMatched = new AtomicBoolean();
        String only = System.getenv("TESTBRIDGE_TEST_ONLY");
        boolean filtered = only != null && !only.isEmpty();
        boolean sharded = System.getenv("TEST_TOTAL_SHARDS") != null;
        SummaryGeneratingListener summary = new SummaryGeneratingListener();
        PrintWriter out = new PrintWriter(System.out, true);
        Launcher launcher = LauncherFactory.create();
        PostDiscoveryFilter select = selection(only, filterMatched);
        launcher.execute(LauncherDiscoveryRequestBuilder.request().selectors(selectClass(cls)).filters(select).build(),
                summary, skips, new LegacyXmlReportGeneratingListener(reports, out));
        TestExecutionSummary s = summary.getSummary();
        s.printTo(out);
        s.printFailuresTo(out);
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<testsuites>\n");
        try (DirectoryStream<Path> files = Files.newDirectoryStream(reports, "TEST-*.xml")) {
            for (Path f : files) {
                String text = Files.readString(f, StandardCharsets.UTF_8).replaceFirst("<\\?xml[^>]*\\?>", "");
                for (Map.Entry<String, String> e : renamed.entrySet()) {
                    text = text.replace("name=\"" + escape(e.getKey()) + "\"", "name=\"" + escape(e.getValue()) + "\"");
                }
                xml.append(text).append('\n');
            }
        }
        String target = System.getenv("XML_OUTPUT_FILE");
        if (target != null) {
            Files.writeString(Path.of(target), xml.append("</testsuites>\n"), StandardCharsets.UTF_8);
        }
        if (s.getTotalFailureCount() > 0) {
            System.exit(1);
        }
        if (filtered && !filterMatched.get()) {
            out.println("junit5_test: TESTBRIDGE_TEST_ONLY=" + only + " matches no case of " + cls);
            System.exit(2);
        }
        // A shard may hold no case when the class has fewer cases than shards.
        if (s.getTestsFoundCount() == 0 && !sharded) {
            out.println("junit5_test: no test found in " + cls);
            System.exit(2);
        }
        if (!unlisted.isEmpty()) {
            out.println("junit5_test: skipped and not in allowed_skips: " + unlisted);
            System.exit(3);
        }
    }

    /** The cases to run: those that match TESTBRIDGE_TEST_ONLY and that belong to this shard. */
    private static PostDiscoveryFilter selection(String only, AtomicBoolean matched) {
        Predicate<String> name = only == null || only.isEmpty()
                ? n -> true
                : Pattern.compile(only.contains("#") && !only.endsWith("$") ? only + "$" : only).asPredicate();
        String total = System.getenv("TEST_TOTAL_SHARDS");
        int shards = total == null ? 1 : Integer.parseUnsignedInt(total);
        int index = Integer.parseUnsignedInt(System.getenv().getOrDefault("TEST_SHARD_INDEX", "0"));
        String status = System.getenv("TEST_SHARD_STATUS_FILE");
        if (total != null && status != null) {
            try {
                Path file = Path.of(status);
                Files.write(file, new byte[0], StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException("cannot touch TEST_SHARD_STATUS_FILE " + status, e);
            }
        }
        return d -> {
            // A container that registers tests at run time (a dynamic test factory) is selected as a whole; so is a
            // class or a method that holds the cases. Only the nodes that run cases or register them are tested.
            if (!d.isTest() && !d.mayRegisterTests()) return FilterResult.included("a container");
            if (!name.test(caseName(d))) return FilterResult.excluded("TESTBRIDGE_TEST_ONLY does not match");
            matched.set(true);
            return Math.floorMod(d.getUniqueId().toString().hashCode(), shards) == index
                    ? FilterResult.included("in this shard") : FilterResult.excluded("in another shard");
        };
    }

    private static String caseName(TestDescriptor d) {
        return d.getSource().map(s -> s instanceof MethodSource
                ? ((MethodSource) s).getClassName() + "#" + ((MethodSource) s).getMethodName()
                : s instanceof ClassSource ? ((ClassSource) s).getClassName() + "#" : d.getDisplayName())
                .orElse(d.getDisplayName());
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
