package org.tzi.use.tla.shell;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.AssumptionFalse;
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.util.Log;

/** The one module that writes to the console. Every refusal goes through Log.error, so a -q run exits 2. */
final class Reporter {
	private static final String NEXT = "Next == ";
	private static final Pattern EXISTS = Pattern.compile("^\\(\\\\E \\w+ \\\\in .+ : (\\w+)\\(\\w+\\)\\)$");

	private Reporter() {
	}

	static void refusals(List<Refusal> refusals) {
		for (Refusal r : refusals) {
			Log.error("tla: " + r.code() + " " + r.site().element() + ": " + r.message());
		}
	}

	static void internal(String stage, PluginError error) {
		Log.error("tla: INTERNAL_ERROR " + stage + ": " + error.getMessage());
	}

	/** A TLC verdict other than "no error" fails the run, so a -q run exits 2. */
	static void verdict(TlcVerdict verdict) {
		if (verdict instanceof InvariantViolated v) {
			Log.error("tla: INVARIANT_VIOLATED " + v.name() + " after " + Math.max(0, v.trace().size() - 1) + " steps");
		} else if (verdict instanceof AssumptionFalse a) {
			Log.error("tla: ASSUMPTION_FALSE " + a.name());
		} else if (verdict instanceof org.tzi.use.tla.api.PropertyViolated p) {
			Log.error("tla: PROPERTY_VIOLATED " + p.name() + " after " + Math.max(0, p.trace().size() - 1) + " steps");
		} else if (verdict instanceof org.tzi.use.tla.api.Deadlock d) {
			Log.error("tla: DEADLOCK after " + Math.max(0, d.trace().size() - 1) + " steps");
		} else if (verdict instanceof EvaluationError e) {
			Log.error("tla: EVALUATION_ERROR " + e.message());
		}
	}

	/**
	 * The scope line of a run with no error. The names come from the generated Next, the cfg and the lowered model,
	 * never from TLC's output, and the counts from TLC.
	 */
	static void scope(NoError done, List<String> actions, LoweredModel lowered, GeneratedSpec spec) {
		System.out.println("tla: scope actions=" + names(actions)
				+ " left_alone=" + names(lowered.leftAlone().stream().map(OpRef::toString).sorted().toList())
				+ " invariants=" + names(cfgEntries(spec.cfg(), "INVARIANT ")) + " properties=" + names(cfgEntries(spec.cfg(), "PROPERTY "))
				+ " distinct_states=" + done.distinct() + " initial_states=" + done.initial());
	}

	/** The name of each disjunct of Next in the main module: an action name, or the operator under an \E over a pool. */
	static List<String> actions(GeneratedSpec spec) {
		String next = spec.main().tla().lines().filter(l -> l.startsWith(NEXT)).findFirst().orElse(NEXT + "FALSE").substring(NEXT.length());
		if (next.equals("FALSE")) {
			return List.of();
		}
		return Arrays.stream(next.split(" \\\\/ ")).map(d -> {
			Matcher m = EXISTS.matcher(d);
			return m.matches() ? m.group(1) : d;
		}).toList();
	}

	private static List<String> cfgEntries(String cfg, String keyword) {
		return cfg.lines().filter(l -> l.startsWith(keyword)).map(l -> l.substring(keyword.length()).strip()).toList();
	}

	private static String names(List<String> names) {
		return names.isEmpty() ? "none" : String.join(",", names);
	}

	static void deleted(List<Path> files) {
		for (Path file : files) {
			System.out.println("tla: deleted " + file);
		}
	}
}
