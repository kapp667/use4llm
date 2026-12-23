package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.Module;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Json;
import org.tzi.use.tla.support.UseShell;

/**
 * One run of a claim's model. The model's script walks states, where USE's own check is the judge, and then
 * {@code tla -check} runs in the same session. A model is a test resource {@code <name>.use} with its script
 * {@code <name>.cmd}. The exit status is the one that the verdict file records; {@link #withExitCode} also runs
 * {@code tla -check} alone with -q and takes the exit code of that process.
 */
record ClaimScript(String model, UseShell.Run run, Optional<Integer> exit, Path cwd) {
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";
	private static final Pattern INVARIANT = Pattern.compile("checking invariant \\(\\d+\\) `\\w+::(\\w+)': (.*)");
	private static final Pattern MULTIPLICITY = Pattern.compile("Multiplicity constraint violation in association `(\\w+)':");
	private static final Pattern MULTIPLICITY_END = Pattern.compile("\\s*at association end `(\\w+)' but .*");
	private static final Pattern SUBSETS = Pattern.compile("Constraint 'subsets [\\w:]+' on association end (\\w+):\\w+ is violated .*");
	private static final Pattern CONTRACT = Pattern.compile("\\[Error\\] \\d+ (precondition|postcondition)s? in operation call `(\\w+::\\w+)\\(.*\\)' does not hold:");
	private static final Pattern CONDITION = Pattern.compile("  (\\w+): .*");

	static ClaimScript of(String name) {
		return of(name, false);
	}

	static ClaimScript withExitCode(String name) {
		return of(name, true);
	}

	private static ClaimScript of(String name, boolean quietRun) {
		try {
			String model = Env.resource(name + ".use");
			Path file = Files.writeString(Env.tempDir("claim-model").resolve("m.use"), model);
			Path cwd = Env.tempDir("claim");
			List<String> commands = new ArrayList<>(Arrays.asList(Env.resource(name + ".cmd").split("\n")));
			commands.add(CHECK);
			Path quietDir = Env.tempDir("claim-q");
			Optional<CompletableFuture<Integer>> quiet = quietRun
					? Optional.of(CompletableFuture.supplyAsync(() -> UseShell.exitCode(quietDir, file, CHECK)))
					: Optional.empty();
			UseShell.Run run = UseShell.run(cwd, Optional.of(file), false, commands.toArray(String[]::new));
			return new ClaimScript(model, run, quiet.map(CompletableFuture::join), cwd);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * What USE rejects at each {@code check} of the script, in order: the names of the invariants that are not OK, and
	 * for a violation of the structure the name of the invariant that the plugin gives the same constraint.
	 */
	List<List<String>> judged() {
		List<List<String>> checks = new ArrayList<>();
		boolean structure = false;
		String association = null;
		String pending = null;
		for (String line : run.lines()) {
			if (line.equals("checking structure...")) {
				checks.add(new ArrayList<>());
				structure = true;
				continue;
			}
			if (checks.isEmpty()) {
				continue;
			}
			List<String> rejected = checks.get(checks.size() - 1);
			if (line.startsWith("checked structure")) {
				structure = false;
			} else if (structure) {
				Matcher many = MULTIPLICITY.matcher(line);
				Matcher end = MULTIPLICITY_END.matcher(line);
				Matcher subsets = SUBSETS.matcher(line);
				if (many.matches()) {
					association = many.group(1);
				} else if (end.matches()) {
					rejected.add(association + "_" + end.group(1) + "_mult");
				} else if (subsets.matches()) {
					rejected.add(subsetsName(subsets.group(1)));
				} else {
					assertTrue(line.startsWith("  Object ") || line.startsWith("Missing linked object"), "unread structure line " + line);
				}
			} else {
				Matcher invariant = INVARIANT.matcher(line);
				if (invariant.matches()) {
					pending = invariant.group(1);
					if (!invariant.group(2).isEmpty() && !invariant.group(2).equals("OK.")) {
						rejected.add(pending);
					}
				} else if (line.equals("N/A")) {
					rejected.add(pending);
				}
			}
		}
		assertFalse(checks.isEmpty(), "USE checked nothing:\n" + run.transcript());
		return checks;
	}

	/** The plugin names the invariant of a subsetting end after the association that declares the end. */
	private String subsetsName(String role) {
		Matcher association = Pattern.compile("(?m)^association (\\w+) between\\n(?:.*\\n)?.*\\brole " + role + " subsets ").matcher(model);
		assertTrue(association.find(), "no association declares the subsetting end " + role);
		return association.group(1) + "_" + role + "_subsets";
	}

	/** The lines that USE's own commands of the script report as errors. */
	List<String> useErrors() {
		return run.lines().stream().filter(l -> l.startsWith("Error:") && !l.startsWith("Error: tla:")).toList();
	}

	List<String> errors() {
		return run.matching("Error: tla:");
	}

	/** Each contract that USE reports as failed, once, in the plugin's words: the operation and the condition. */
	List<String> useFailedContracts() {
		Set<String> failed = new LinkedHashSet<>();
		String contract = null;
		for (String line : run.lines()) {
			Matcher header = CONTRACT.matcher(line);
			if (header.find()) {
				contract = header.group(2) + ": " + header.group(1) + " ";
			} else if (line.startsWith("  call stack")) {
				contract = null;
			} else if (contract != null) {
				Matcher condition = CONDITION.matcher(line);
				if (condition.matches()) {
					failed.add(contract + condition.group(1) + " failed");
				}
			}
		}
		return List.copyOf(failed);
	}

	Map<String, Object> verdict() {
		try {
			return Json.object(Files.readString(cwd.resolve("out/tla-verdict.json")));
		} catch (IOException e) {
			throw new AssertionError("no verdict file:\n" + run.transcript(), e);
		}
	}

	@SuppressWarnings("unchecked")
	Map<String, Object> slice(String element) {
		return ((List<Map<String, Object>>) verdict().get("slice")).stream().filter(e -> element.equals(e.get("element"))).findFirst()
				.orElseThrow(() -> new AssertionError(element + " is not in the slice: " + verdict()));
	}

	void assertOutcome(String outcome, int status) {
		assertEquals(outcome, verdict().get("outcome"), run.transcript());
		assertEquals(status, ((Number) verdict().get("exit_status")).intValue(), run.transcript());
		exit.ifPresent(code -> assertEquals(status, code, "exit code with -q\n" + run.transcript()));
	}

	/** USE accepts the state at each check of the script. */
	void assertUseAccepts() {
		List<List<String>> checks = judged();
		assertEquals(checks.stream().map(c -> List.<String>of()).toList(), checks, "USE's check\n" + run.transcript());
	}

	/**
	 * USE accepts every state of the script, refusing only the calls of {@code refused}, and the plugin passes on the full
	 * model with {@code states} states.
	 */
	void assertPass(int states, String... refused) {
		assertUseAccepts();
		assertEquals(List.of(refused), useErrors(), run.transcript());
		assertEquals(List.of(), errors(), run.transcript());
		assertOutcome("pass", 0);
		assertEquals(states, ((Number) verdict().get("distinct_states")).intValue(), run.transcript());
	}

	/**
	 * USE accepts every state of the script but the last and rejects exactly {@code rejected} there, a violation of the
	 * structure first. The plugin reports the first of them violated after {@code steps} steps.
	 */
	void assertViolated(int steps, String... rejected) {
		List<List<String>> checks = judged();
		assertEquals(IntStream.range(0, checks.size()).mapToObj(i -> i < checks.size() - 1 ? List.<String>of() : List.of(rejected)).toList(), checks,
				"USE's check\n" + run.transcript());
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED " + checks.get(checks.size() - 1).get(0) + " after " + steps + " steps"), errors(),
				run.transcript());
		assertOutcome("invariant_violated", 12);
	}

	/** The plugin stops with this evaluation error and reports nothing else. */
	void assertStops(String message) {
		assertEquals(List.of("Error: tla: EVALUATION_ERROR " + message), errors(), run.transcript());
		assertOutcome("evaluation_error", 14);
	}

	/** USE reports one failed contract, and the plugin stops for the same condition of the same operation. */
	void assertStopsForTheContractThatUseReports() {
		List<String> failed = useFailedContracts();
		assertEquals(1, failed.size(), "the contracts that USE reports as failed: " + failed + "\n" + run.transcript());
		assertStops(failed.get(0));
	}

	/** The plugin passes on what it kept, and says that it did not cover the rest. */
	void assertPartialPass() {
		assertEquals(1, errors().size(), run.transcript());
		assertTrue(errors().get(0).startsWith("Error: tla: PARTIAL_PASS "), run.transcript());
		assertOutcome("partial_pass", 3);
	}

	void assertRemoved(String element, String key, String value) {
		Map<String, Object> entry = slice(element);
		assertEquals("removed", entry.get("status"), entry.toString());
		assertEquals(value, entry.get(key), entry.toString());
	}

	/** TLC's verdict on the model's spec with a broken variant applied, or empty when TLC gives none. */
	static Optional<TlcVerdict> broken(String name, Mutation mutant) {
		return StepRun.emit(ClaimModels.lowered(Env.resource(name + ".use"), new NoConstants()), Optional.of(mutant)).flatMap(StepRun::tlc);
	}

	/** The plan of the model with one edit that gives the value a plugin with the defect would compute. */
	static ProgramChange modelEdit(String mutation, String name, String from, String to) {
		String text = ClaimModels.edit(mutation, Env.resource(name + ".use"), from, to);
		return new ProgramChange(program -> StepRun.planOf(ClaimModels.lowered(text, new NoConstants())));
	}

	/** An edit of the module and of the configuration. An edit that leaves both unchanged fails and names the mutation. */
	static SpecChange textEdit(String mutation, String regex, String replacement) {
		Pattern pattern = Pattern.compile(regex);
		return new SpecChange(spec -> {
			String tla = pattern.matcher(spec.main().tla()).replaceAll(replacement);
			String cfg = pattern.matcher(spec.cfg()).replaceAll(replacement);
			if (tla.equals(spec.main().tla()) && cfg.equals(spec.cfg())) {
				throw new IllegalStateException("mutation " + mutation + " leaves the spec unchanged: no text matches " + regex);
			}
			return new GeneratedSpec(new Module(spec.main().name(), tla), spec.atomic(), cfg, spec.actions());
		});
	}
}
