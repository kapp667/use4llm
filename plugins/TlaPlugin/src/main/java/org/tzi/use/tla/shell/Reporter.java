package org.tzi.use.tla.shell;

import java.nio.file.Path;
import java.util.List;
import org.tzi.use.tla.api.AssumptionFalse;
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.api.VerdictOutcome;
import org.tzi.use.util.Log;

/**
 * The one module that writes to the console. Every refusal and every TLC verdict but "no error" goes through
 * Log.error with the exit status of its outcome, so a -q run exits with the status of the table in VerdictOutcome.
 */
final class Reporter {
	private Reporter() {
	}

	static void refusals(List<Refusal> refusals) {
		for (Refusal r : refusals) {
			VerdictOutcome outcome = r.code() == RefusalCode.TLC_TIMEOUT ? VerdictOutcome.TIMEOUT : VerdictOutcome.REFUSED;
			Log.error("tla: " + r.code() + " " + r.site().element() + ": " + r.message(), outcome.status());
		}
	}

	static void internal(String stage, PluginError error) {
		Log.error("tla: INTERNAL_ERROR " + stage + ": " + error.getMessage());
	}

	/** A TLC verdict other than "no error" fails the run with the status of its outcome. */
	static void verdict(TlcVerdict verdict, VerdictOutcome outcome) {
		int status = outcome.status();
		if (verdict instanceof InvariantViolated v) {
			Log.error("tla: INVARIANT_VIOLATED " + v.name() + " after " + Math.max(0, v.trace().size() - 1) + " steps", status);
		} else if (verdict instanceof AssumptionFalse a) {
			Log.error("tla: ASSUMPTION_FALSE " + a.name(), status);
		} else if (verdict instanceof org.tzi.use.tla.api.PropertyViolated p) {
			Log.error("tla: PROPERTY_VIOLATED " + String.join(", ", p.names()) + " after " + Math.max(0, p.trace().size() - 1) + " steps", status);
		} else if (verdict instanceof org.tzi.use.tla.api.Deadlock d) {
			Log.error("tla: DEADLOCK after " + Math.max(0, d.trace().size() - 1) + " steps", status);
		} else if (verdict instanceof EvaluationError e) {
			Log.error("tla: EVALUATION_ERROR " + e.message(), status);
		}
	}

	static void scope(NoError done, List<String> actions, LoweredModel lowered, GeneratedSpec spec) {
		System.out.println("tla: scope actions=" + names(actions)
				+ " left_alone=" + names(lowered.leftAlone().stream().map(OpRef::toString).sorted().toList())
				+ " invariants=" + names(cfgEntries(spec.cfg(), "INVARIANT ")) + " properties=" + names(cfgEntries(spec.cfg(), "PROPERTY "))
				+ " distinct_states=" + done.distinct() + " initial_states=" + done.initial());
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
