package org.tzi.use.tla.shell;

import java.nio.file.Path;
import java.util.List;
import org.tzi.use.tla.api.AssumptionFalse;
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.util.Log;

/** The one module that writes to the console. Every refusal goes through Log.error, so a -q run exits 2. */
final class Reporter {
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

	static void deleted(List<Path> files) {
		for (Path file : files) {
			System.out.println("tla: deleted " + file);
		}
	}
}
