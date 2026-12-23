package org.tzi.use.tla.shell;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.tzi.use.main.Session;
import org.tzi.use.main.shell.runtime.IPluginShellCmd;
import org.tzi.use.runtime.shell.IPluginShellCmdDelegate;
import org.tzi.use.tla.api.AssumptionFalse;
import org.tzi.use.tla.api.Deadlock;
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.PropertyViolated;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.RunVerdict;
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.SpecFiles;
import org.tzi.use.tla.api.TlcRunOptions;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.api.VerdictOutcome;
import org.tzi.use.tla.core.TlaGenerator;
import org.tzi.use.tla.read.ModelReader;
import org.tzi.use.tla.store.SpecWriter;
import org.tzi.use.tla.tlc.TlcRunner;

/**
 * The shell command {@code tla [-check] [-tlc <jar>] [-timeout <seconds>] [-expect <file>] <outDir>}. It calls the ports
 * in order and stops at the first refusal. On a refusal or an internal error it removes the spec files of the loaded
 * model. Each run that names an output folder ends with tla-verdict.json in it, which names the run's outcome.
 */
public final class TlaCommand implements IPluginShellCmdDelegate {
	private static final int TIMEOUT_SECONDS = 600;

	private VerdictOutcome outcome = VerdictOutcome.INTERNAL_ERROR;
	private Optional<NoError> counts = Optional.empty();
	private List<String> actions = List.of();
	private List<String> violated = List.of();
	private Optional<Integer> steps = Optional.empty();
	private Optional<String> message = Optional.empty();
	private final List<Refusal> refusals = new ArrayList<>();
	private Optional<org.tzi.use.tla.api.Slice> slice = Optional.empty();
	private Optional<List<org.tzi.use.tla.api.ElementRef>> neverEnabled = Optional.empty();
	private Optional<List<org.tzi.use.tla.api.ElementRef>> unexpected = Optional.empty();
	private Optional<List<String>> expectedTranslated = Optional.empty();
	private List<String> otherAnnotations = List.of();

	@Override
	public void performCommand(IPluginShellCmd cmd) {
		Session session = cmd.getSession();
		Optional<String> name = ModelReader.modelName(session);
		Args args;
		try {
			args = Args.parse(cmd.getCmdArgumentList());
		} catch (IllegalArgumentException e) {
			List<Refusal> found = new ArrayList<>(List.of(Refusal.of(RefusalCode.TLA_USAGE, Site.of(e.getMessage()))));
			for (Path folder : Args.folders(cmd.getCmdArgumentList())) {
				if (SpecWriter.deleteVerdict(folder) instanceof Refused<List<Path>> refused) {
					found.addAll(refused.refusals().toList());
				}
			}
			Reporter.refusals(found);
			return;
		}
		reset();
		Outcome<List<Path>> stale = SpecWriter.deleteVerdict(args.outDir());
		if (stale instanceof Refused<List<Path>> refused) {
			Reporter.refusals(refused.refusals().toList());
			return;
		}
		try {
			run(session, name, args);
		} catch (Throwable e) {
			// Any throwable out of a port is a plugin bug. After the stack unwinds to here, even a StackOverflowError or an
			// OutOfMemoryError leaves room to report it, so the run still ends with an outcome and a verdict file.
			Reporter.internal(stageOf(e), e);
			message = Optional.of(e.toString());
			clear(name, args.outDir());
			outcome = VerdictOutcome.INTERNAL_ERROR;
		}
		if (refusals.stream().anyMatch(r -> r.code() == RefusalCode.OUTPUT_UNWRITABLE)) {
			return;
		}
		RunVerdict verdict = new RunVerdict(name, outcome, counts, actions, violated, steps, message, refusals, slice, neverEnabled, unexpected,
				expectedTranslated, otherAnnotations);
		if (SpecWriter.writeVerdict(verdict, args.outDir()) instanceof Refused<Path> refused) {
			Reporter.refusals(refused.refusals().toList());
		}
	}

	private void reset() {
		outcome = VerdictOutcome.INTERNAL_ERROR;
		counts = Optional.empty();
		actions = List.of();
		violated = List.of();
		steps = Optional.empty();
		message = Optional.empty();
		refusals.clear();
		slice = Optional.empty();
		neverEnabled = Optional.empty();
		unexpected = Optional.empty();
		expectedTranslated = Optional.empty();
		otherAnnotations = List.of();
	}

	private void run(Session session, Optional<String> name, Args args) {
		Outcome<LoweredModel> read = ModelReader.read(session);
		if (read instanceof Refused<LoweredModel> refused) {
			slice = refused.slice();
			refuse(refused.refusals().toList(), name, args.outDir());
			return;
		}
		LoweredModel lowered = ((Ok<LoweredModel>) read).value();
		slice = Optional.of(lowered.slice());
		Reporter.slice(lowered.slice());
		otherAnnotations = lowered.settings().otherAnnotations();
		Reporter.otherAnnotations(otherAnnotations);
		Outcome<GeneratedSpec> generated = TlaGenerator.generate(lowered);
		if (generated instanceof Refused<GeneratedSpec> refused) {
			refuse(refused.refusals().toList(), name, args.outDir());
			return;
		}
		GeneratedSpec spec = ((Ok<GeneratedSpec>) generated).value();
		Outcome<SpecFiles> written = SpecWriter.write(spec, args.outDir());
		if (written instanceof Refused<SpecFiles> refused) {
			refuse(refused.refusals().toList(), name, args.outDir());
			return;
		}
		SpecFiles files = ((Ok<SpecFiles>) written).value();
		if (args.check()) {
			outcome = VerdictOutcome.GENERATED;
			checkWith(files, args, name, lowered, spec);
		} else if (lowered.slice().whole()) {
			outcome = VerdictOutcome.GENERATED;
		} else {
			outcome = VerdictOutcome.GENERATED_PARTIAL;
			Reporter.generatedPartial(lowered.slice());
		}
	}

	private void checkWith(SpecFiles files, Args args, Optional<String> name, LoweredModel lowered, GeneratedSpec spec) {
		Path jar = args.tlcJar().orElse(null);
		if (jar == null) {
			refuse(List.of(Refusal.of(RefusalCode.TLC_JAR_MISMATCH, Site.of("no -tlc <jar> given"))), name, args.outDir());
			return;
		}
		Outcome<TlcVerdict> verdict = TlcRunner.check(files, jar, new TlcRunOptions(true, args.timeout()));
		List<org.tzi.use.tla.api.ElementRef> removedSteps = lowered.slice().removedSteps();
		String removedText = String.join(", ", removedSteps.stream().map(Object::toString).toList());
		if (verdict instanceof Refused<TlcVerdict> refused) {
			refuse(refused.refusals().toList(), name, args.outDir());
		} else if (verdict instanceof Ok<TlcVerdict> ok && ok.value() instanceof NoError done) {
			org.tzi.use.tla.api.StateGraph graph = done.graph().orElseThrow(() -> new PluginError("TlcRunner returned no state graph"));
			org.tzi.use.tla.api.RunScope scope = org.tzi.use.tla.api.RunScope.of(lowered.slice(), spec, graph, args.expected());
			Reporter.scope(done, spec.actions(), scope.neverEnabled(), spec);
			counts = Optional.of(new NoError(done.distinct(), done.initial(), Optional.empty()));
			actions = spec.actions();
			neverEnabled = Optional.of(scope.neverEnabled());
			if (args.expected().isPresent()) {
				unexpected = Optional.of(scope.unexpected());
				expectedTranslated = Optional.of(scope.expectedButTranslated());
				Reporter.expectedButTranslated(scope.expectedButTranslated());
			}
			if (done.distinct() == done.initial()) {
				refuse(List.of(Refusal.of(RefusalCode.ONLY_INITIAL_STATES, Site.of(spec.main().name().value()), done.distinct(),
						actions.isEmpty() ? "Next declares no action" : "no action of Next leads to a new state")), name, args.outDir());
				return;
			}
			outcome = scope.outcome();
			if (outcome == VerdictOutcome.PARTIAL_PASS) {
				Reporter.partialPass(scope, lowered.slice(), args.expected().isPresent());
			}
		} else if (verdict instanceof Ok<TlcVerdict> ok && ok.value() instanceof org.tzi.use.tla.api.Deadlock && !removedSteps.isEmpty()) {
			refuse(List.of(Refusal.of(RefusalCode.DEADLOCK_ON_SLICE, Site.of(spec.main().name().value()), removedText)), name, args.outDir());
		} else if (verdict instanceof Ok<TlcVerdict> ok && ok.value() instanceof PropertyViolated p && !removedSteps.isEmpty()) {
			refuse(List.of(Refusal.of(RefusalCode.PROPERTY_ON_SLICE, Site.of(spec.main().name().value()), String.join(", ", p.names()), removedText)),
					name, args.outDir());
		} else if (verdict instanceof Ok<TlcVerdict> ok) {
			found(ok.value());
			Reporter.verdict(ok.value(), outcome);
		}
	}

	private void found(TlcVerdict verdict) {
		if (verdict instanceof InvariantViolated v) {
			outcome = VerdictOutcome.INVARIANT_VIOLATED;
			violated = List.of(v.name());
			steps = Optional.of(Math.max(0, v.trace().size() - 1));
		} else if (verdict instanceof PropertyViolated p) {
			outcome = VerdictOutcome.PROPERTY_VIOLATED;
			violated = p.names();
			steps = Optional.of(Math.max(0, p.trace().size() - 1));
		} else if (verdict instanceof Deadlock d) {
			outcome = VerdictOutcome.DEADLOCK;
			steps = Optional.of(Math.max(0, d.trace().size() - 1));
		} else if (verdict instanceof AssumptionFalse a) {
			outcome = VerdictOutcome.ASSUMPTION_FALSE;
			violated = List.of(a.name());
		} else if (verdict instanceof EvaluationError e) {
			outcome = VerdictOutcome.EVALUATION_ERROR;
			message = Optional.of(e.message());
		}
	}

	private void refuse(List<Refusal> found, Optional<String> name, Path outDir) {
		Reporter.refusals(found);
		outcome = found.stream().anyMatch(r -> r.code() == RefusalCode.TLC_TIMEOUT) ? VerdictOutcome.TIMEOUT : VerdictOutcome.REFUSED;
		refusals.addAll(found);
		clear(name, outDir);
	}

	private void clear(Optional<String> name, Path outDir) {
		if (name.isEmpty() || outDir == null) {
			return;
		}
		Outcome<List<Path>> cleared = SpecWriter.clear(name.get(), outDir);
		if (cleared instanceof Ok<List<Path>> ok) {
			Reporter.deleted(ok.value());
		} else if (cleared instanceof Refused<List<Path>> refused) {
			Reporter.refusals(refused.refusals().toList());
			refusals.addAll(refused.refusals().toList());
			if (outcome != VerdictOutcome.TIMEOUT) {
				outcome = VerdictOutcome.REFUSED;
			}
		}
	}

	/** The component whose frame is nearest the throw: read, core, store or tlc, else plugin. */
	private static String stageOf(Throwable error) {
		if (error instanceof PluginError) {
			return error.getMessage() != null && error.getMessage().contains("U3") ? "core" : "plugin";
		}
		for (StackTraceElement frame : error.getStackTrace()) {
			for (String stage : List.of("read", "core", "store", "tlc")) {
				if (frame.getClassName().startsWith("org.tzi.use.tla." + stage + ".")) {
					return stage;
				}
			}
		}
		return "plugin";
	}

	/** The parsed command line: the output folder, whether to check, and the jar path of -tlc. */
	private record Args(Path outDir, boolean check, Optional<Path> tlcJar, int timeout, Optional<org.tzi.use.tla.api.ExpectedSlice> expected) {
		static Args parse(String[] words) {
			boolean check = false;
			Optional<org.tzi.use.tla.api.ExpectedSlice> expected = Optional.empty();
			Optional<Path> jar = Optional.empty();
			Path out = null;
			int timeout = TIMEOUT_SECONDS;
			for (int i = 0; i < words.length; i++) {
				String w = words[i];
				switch (w) {
					case "-check" -> check = true;
					case "-timeout" -> timeout = seconds(value(words, i++));
					case "-expect" -> expected = Optional.of(expectFile(Path.of(value(words, i++))));
					// TLC runs in a folder of its own, so a relative path is resolved here, against the shell's folder.
					case "-tlc" -> jar = Optional.of(Path.of(value(words, i++)).toAbsolutePath());
					default -> {
						if (w.startsWith("-")) {
							throw new IllegalArgumentException("unknown option " + w);
						}
						if (out != null) {
							throw new IllegalArgumentException("second output folder " + w);
						}
						out = Path.of(w);
					}
				}
			}
			if (out == null) {
				throw new IllegalArgumentException("no output folder");
			}
			if (expected.isPresent() && !check) {
				throw new IllegalArgumentException("-expect without -check");
			}
			return new Args(out, check, jar, timeout, expected);
		}

		/** The word after the option at i. An option there means that the value was left out. */
		private static String value(String[] words, int i) {
			if (i + 1 >= words.length) {
				throw new IllegalArgumentException(words[i] + " without a value");
			}
			if (words[i + 1].startsWith("-")) {
				throw new IllegalArgumentException(words[i] + " followed by " + words[i + 1] + ", not by a value");
			}
			return words[i + 1];
		}

		private static int seconds(String word) {
			try {
				int seconds = Integer.parseInt(word);
				if (seconds >= 1) {
					return seconds;
				}
			} catch (NumberFormatException e) {
				// refused below, as a number under 1 is
			}
			throw new IllegalArgumentException("-timeout " + word + " is not an integer of at least 1");
		}

		/** The non-blank lines of the -expect file, stripped, each naming one element as the verdict file names it. */
		private static org.tzi.use.tla.api.ExpectedSlice expectFile(Path file) {
			try {
				return new org.tzi.use.tla.api.ExpectedSlice(java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8).stream()
						.map(String::strip).filter(l -> !l.isEmpty()).toList());
			} catch (java.io.IOException | java.io.UncheckedIOException e) {
				throw new IllegalArgumentException("-expect " + file + " cannot be read", e);
			}
		}

		/**
		 * The words of a line that parse refused and that may name an output folder: every word that is not an option
		 * and not the jar path of -tlc. A usage error deletes the verdict file in each, so no earlier verdict survives.
		 */
		static List<Path> folders(String[] words) {
			List<Path> found = new ArrayList<>();
			for (int i = 0; i < words.length; i++) {
				if ("-tlc".equals(words[i]) || "-expect".equals(words[i])) {
					i++;
				} else if (!words[i].startsWith("-")) {
					found.add(Path.of(words[i]));
				}
			}
			return found;
		}
	}
}
