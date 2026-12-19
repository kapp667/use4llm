package org.tzi.use.tla.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;

/** The self-model in the real USE shell: its invariants, its Run steps, a forbidden edge and the plugin's own refusal. */
class SelfModelUseTest {
	private static final List<String> NAMED = List.of("SETTING_UNSUPPORTED", "UNKNOWN_MODEL_ELEMENT", "UNKNOWN_TYPE", "UNKNOWN_EXPRESSION",
			"UNKNOWN_OPERATION");
	private static final String RUN = "Run.allInstances()->any(true)";

	private static Path model() {
		return Generated.modelDir().resolve("tla-plugin.use");
	}

	private static Run use(String... commands) {
		return UseShell.run(Env.tempDir("self-model"), Optional.of(model()), false, commands);
	}

	private static String step(String call) {
		return "!" + RUN + "." + call;
	}

	private static String[] withBuild(String... commands) {
		List<String> all = new ArrayList<>(List.of("!create p : Plugin", "!p.build()"));
		all.addAll(List.of(commands));
		all.add("exit");
		return all.toArray(String[]::new);
	}

	/** The invariants of the model, counted as the lines that start with "context " and contain " inv ". */
	private static int invariants() {
		try {
			return (int) Files.readAllLines(model()).stream().filter(l -> l.startsWith("context ") && l.contains(" inv ")).count();
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static String checked() {
		return "checked " + invariants() + " invariants";
	}

	private static void assertCleanCheck(Run run) {
		assertEquals(0, run.exit(), run.transcript());
		assertEquals(1, run.matching(checked()).size(), run.transcript());
		assertTrue(run.matching(checked()).get(0).endsWith(", 0 failures."), run.transcript());
		assertEquals(List.of(), run.matching("N/A"));
		assertEquals(List.of(), run.matching("Error"));
	}

	@Test
	void afterInitTheModelChecksItsInvariantsWithoutFailureAndHasTheSizesOfItsTables() {
		Run run = use(withBuild("check", "? Component.allInstances()->size()", "? Refusal.allInstances()->size()",
				"? Method.allInstances()->size()"));
		assertCleanCheck(run);
		List<String> answers = run.lines().stream().filter(l -> l.startsWith("-> ")).toList();
		long components = Env.resource("components.tsv").lines().skip(1).count();
		long methods = Env.resource("port-signatures.tsv").lines().skip(1).count();
		assertEquals(List.of("-> " + components + " : Integer", "-> " + RefusalCode.values().length + " : Integer", "-> " + methods + " : Integer"),
				answers);
	}

	@Test
	void afterInitTheModelHoldsTheTwelveOutcomesOfTheVerdictFileAndTheMethodsOfSpecWriter() {
		Run run = use(withBuild("check", "? VerdictOutcome.allInstances()->size()",
				"? VerdictOutcome.allInstances()->sortedBy(o | o.name)->sortedBy(o | o.status)->iterate(o; acc : String = '' | acc.concat(o.name).concat('=').concat(o.status.toString()).concat(';'))",
				"? Method.allInstances()->select(m | m.name = 'writeVerdict' or m.name = 'deleteVerdict')->collect(m | m.port.name.concat(' ').concat(m.name).concat(' ').concat(m.returns).concat(' ').concat(m.params))->sortedBy(s | s)->iterate(s; acc : String = '' | acc.concat(s).concat(';'))"));
		assertCleanCheck(run);
		assertEquals(List.of("-> 12 : Integer",
				"-> 'generated=0;pass=0;internal_error=2;generated_partial=3;partial_pass=3;refused=4;timeout=5;assumption_false=10;deadlock=11;invariant_violated=12;property_violated=13;evaluation_error=14;' : String",
				"-> 'org.tzi.use.tla.store.SpecWriter deleteVerdict org.tzi.use.tla.api.Outcome<java.util.List<java.nio.file.Path>> java.nio.file.Path;"
						+ "org.tzi.use.tla.store.SpecWriter writeVerdict org.tzi.use.tla.api.Outcome<java.nio.file.Path> org.tzi.use.tla.api.RunVerdict,java.nio.file.Path;' : String"),
				run.lines().stream().filter(l -> l.startsWith("-> ")).toList());
	}

	@Test
	void aRunThatCannotWriteIsRefusedWithoutASpecAndExitCodeFour() {
		Run run = use(withBuild(step("start(true, true, false, true)"), step("readOk()"), step("generateOk()"), step("refuse()"),
				"check", "? " + RUN + ".stage", "? " + RUN + ".files", "? " + RUN + ".reported", "? " + RUN + ".exitCode"));
		assertCleanCheck(run);
		assertEquals(List.of("-> 'refused' : String", "-> false : Boolean", "-> true : Boolean", "-> 4 : Integer"),
				run.lines().stream().filter(l -> l.startsWith("-> ")).toList());
	}

	@Test
	void aRunThatWritesIsDoneWithSpecFilesAndExitCodeZero() {
		Run run = use(withBuild(step("start(true, true, true, true)"), step("readOk()"), step("generateOk()"), step("writeOk()"),
				"check", "? " + RUN + ".stage", "? " + RUN + ".files", "? " + RUN + ".reported", "? " + RUN + ".exitCode"));
		assertCleanCheck(run);
		assertEquals(List.of("-> 'done' : String", "-> true : Boolean", "-> false : Boolean", "-> 0 : Integer"),
				run.lines().stream().filter(l -> l.startsWith("-> ")).toList());
	}

	@Test
	void writeOkOnAnUnwritableRunIsRefusedByItsPrecondition() {
		Run run = use(withBuild(step("start(true, true, false, true)"), step("readOk()"), step("generateOk()"), step("writeOk()")));
		assertFalse(run.matching("canWrite").isEmpty(), run.transcript());
		assertFalse(run.matching("precondition").isEmpty(), run.transcript());
	}

	@Test
	void aForbiddenEdgeFromCoreToTheReaderFailsExactlyTheOnlyShellInvariant() {
		Run run = use(withBuild("!insert (Component.allInstances()->any(c | c.name = 'core'), "
				+ "Port.allInstances()->any(q | q.name = 'org.tzi.use.tla.read.ModelReader')) into Uses", "check"));
		assertEquals(1, run.matching("`Component::R2_OnlyShellUsesPorts': FAILED.").size(), run.transcript());
		assertEquals(1, run.matching(checked()).size(), run.transcript());
		assertTrue(run.matching(checked()).get(0).endsWith(", 1 failure."), run.transcript());
	}

	@Test
	void thePluginSlicesItsOwnModelAndNamesEachRemovedElementInTheSliceLine() throws IOException {
		Path out = Env.tempDir("tla-out").resolve("tla-out");
		Run run = use(withBuild("tla " + out));
		List<String> slice = run.matching("tla: slice removed=");
		assertEquals(1, slice.size(), "one slice line: " + run.transcript());
		assertFalse(slice.get(0).startsWith("tla: slice removed=none"), "the self-model keeps a construct that U3 cannot lower: " + slice.get(0));
		assertEquals(1, run.matching("Error: tla: GENERATED_PARTIAL ").size(), run.transcript());
		assertTrue(run.matching("Error: ").stream().allMatch(l -> l.startsWith("Error: tla: GENERATED_PARTIAL ")
				|| NAMED.stream().anyMatch(code -> l.startsWith("Error: tla: " + code + " "))), run.matching("Error: ").toString());
		assertTrue(Files.exists(out), "a slice writes its spec");
		try (Stream<Path> files = Files.list(out)) {
			List<String> names = files.map(p -> p.getFileName().toString()).toList();
			assertTrue(names.stream().anyMatch(n -> n.endsWith(".tla")) && names.contains("tla-verdict.json"), names.toString());
		}
	}
}
