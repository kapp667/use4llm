package org.tzi.use.tla.shell;

import java.nio.file.Path;
import java.util.List;
import org.tzi.use.tla.api.AssumptionFalse;
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.api.VerdictOutcome;
import org.tzi.use.util.Log;
import org.tzi.use.util.USEWriter;

/** The one module that writes to the console. */
final class Reporter {
	private Reporter() {
	}

	/**
	 * Prints one error line, also in a -q run, which drops everything written to System.err. The exit status alone
	 * does not tell a CI job what went wrong, and a usage error writes no verdict file.
	 */
	private static void visible(Runnable line) {
		USEWriter writer = USEWriter.getInstance();
		boolean quiet = writer.isQuietMode();
		writer.setQuietMode(false);
		try {
			line.run();
		} finally {
			writer.setQuietMode(quiet);
		}
	}

	private static void error(String line, int status) {
		visible(() -> Log.error(line, status));
	}

	static void refusals(List<Refusal> refusals) {
		for (Refusal r : refusals) {
			VerdictOutcome outcome = r.code() == RefusalCode.TLC_TIMEOUT ? VerdictOutcome.TIMEOUT : VerdictOutcome.REFUSED;
			error("tla: " + r.code() + " " + r.site().element() + ": " + r.message(), outcome.status());
		}
	}

	static void internal(String stage, Throwable error) {
		visible(() -> Log.error("tla: INTERNAL_ERROR " + stage + ": " + (error instanceof PluginError ? error.getMessage() : error.toString())));
	}

	static void verdict(TlcVerdict verdict, VerdictOutcome outcome) {
		int status = outcome.status();
		if (verdict instanceof InvariantViolated v) {
			error("tla: INVARIANT_VIOLATED " + v.name() + " after " + Math.max(0, v.trace().size() - 1) + " steps", status);
		} else if (verdict instanceof AssumptionFalse a) {
			error("tla: ASSUMPTION_FALSE " + a.name(), status);
		} else if (verdict instanceof org.tzi.use.tla.api.PropertyViolated p) {
			error("tla: PROPERTY_VIOLATED " + String.join(", ", p.names()) + " after " + Math.max(0, p.trace().size() - 1) + " steps", status);
		} else if (verdict instanceof org.tzi.use.tla.api.Deadlock d) {
			error("tla: DEADLOCK after " + Math.max(0, d.trace().size() - 1) + " steps", status);
		} else if (verdict instanceof EvaluationError e) {
			error("tla: EVALUATION_ERROR " + e.message(), status);
		}
	}

	static void scope(NoError done, List<String> actions, List<org.tzi.use.tla.api.ElementRef> neverEnabled, GeneratedSpec spec) {
		System.out.println("tla: scope actions=" + names(actions)
				+ " invariants=" + names(cfgEntries(spec.cfg(), "INVARIANT ")) + " properties=" + names(cfgEntries(spec.cfg(), "PROPERTY "))
				+ " never_enabled=" + names(neverEnabled.stream().map(Object::toString).toList())
				+ " distinct_states=" + done.distinct() + " initial_states=" + done.initial());
	}

	static void slice(org.tzi.use.tla.api.Slice slice) {
		System.out.println("tla: slice " + slice.text());
	}

	/** The annotations of other tools, so that a reader sees each annotation that the plugin did not read. */
	static void otherAnnotations(List<String> annotations) {
		if (!annotations.isEmpty()) {
			System.out.println("tla: other annotations " + names(annotations));
		}
	}

	/** A spec written for a slice that is not whole: status 3. */
	static void generatedPartial(org.tzi.use.tla.api.Slice slice) {
		error("tla: GENERATED_PARTIAL the spec leaves out " + names(outside(slice)), VerdictOutcome.GENERATED_PARTIAL.status());
	}

	/** A partial pass: status 3, naming each element that the run did not cover and that -expect, if given, does not name. */
	static void partialPass(org.tzi.use.tla.api.RunScope scope, org.tzi.use.tla.api.Slice slice, boolean expect) {
		List<String> left = new java.util.ArrayList<>();
		if (expect) {
			scope.unexpected().forEach(e -> left.add(e.toString()));
		} else {
			left.addAll(outside(slice));
			scope.neverEnabled().stream().map(Object::toString).filter(e -> !left.contains(e)).forEach(left::add);
		}
		error("tla: PARTIAL_PASS the run did not cover " + names(left), VerdictOutcome.PARTIAL_PASS.status());
	}

	/** An entry of the -expect file that the run covers: a plain line, which sets no status. */
	static void expectedButTranslated(List<String> entries) {
		entries.forEach(e -> System.out.println("tla: expected " + e + " is translated"));
	}

	private static List<String> outside(org.tzi.use.tla.api.Slice slice) {
		return slice.entries().stream().filter(e -> !(e.status() instanceof org.tzi.use.tla.api.Translated)).map(e -> e.element().toString()).toList();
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
