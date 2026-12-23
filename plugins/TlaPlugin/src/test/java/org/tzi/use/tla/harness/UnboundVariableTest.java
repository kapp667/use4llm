package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Json;
import org.tzi.use.tla.support.UseShell;

/**
 * A variable that the generated spec does not bind must not turn into Undef in silence. Each claim runs USE's own check on
 * the state that the script of the model builds, then {@code tla -check} on the same model, and compares the two verdicts.
 */
class UnboundVariableTest {
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";
	private static final Pattern USE_VERDICT = Pattern.compile("checking invariant \\(\\d+\\) `\\w+::(\\w+)': (.*)\\.");
	private static final Pattern VIOLATED = Pattern.compile("Error: tla: INVARIANT_VIOLATED (\\w+) after (\\d+) steps");

	/** The non-quiet run of {@code tla -check}, the exit status of the same run with -q, and the folder it ran in. */
	private record Checked(int exit, UseShell.Run run, Path cwd) {
		List<String> errors() {
			return run.matching("Error:");
		}

		List<String> violated() {
			return errors().stream().map(VIOLATED::matcher).filter(Matcher::matches).map(m -> m.group(1)).toList();
		}

		String module() throws IOException {
			return Files.readString(cwd.resolve("out/M.tla"));
		}

		/** The slice entry of one element in the verdict file of the run. */
		@SuppressWarnings("unchecked")
		Map<String, Object> sliceEntry(String element) throws IOException {
			Map<String, Object> verdict = Json.object(Files.readString(cwd.resolve("out/tla-verdict.json")));
			return ((List<Map<String, Object>>) verdict.get("slice")).stream().filter(e -> element.equals(e.get("element"))).findFirst()
					.orElseThrow(() -> new AssertionError(element + " is not in the slice: " + verdict));
		}
	}

	private static String model(String name) {
		return Env.resource("unbound/" + name + ".use");
	}

	private static Path write(String text) throws IOException {
		Path file = Env.tempDir("unbound-model").resolve("m.use");
		Files.writeString(file, text);
		return file;
	}

	/** The invariants that USE's check rejects, at the last check of the model's script. */
	private static List<String> rejectedByUse(String name, String text) throws IOException {
		Path spec = write(text);
		var run = UseShell.run(spec.getParent(), Optional.of(spec), false, Env.resource("unbound/" + name + ".cmd").split("\n"));
		Map<String, String> verdicts = new LinkedHashMap<>();
		for (String line : run.lines()) {
			Matcher m = USE_VERDICT.matcher(line);
			if (m.matches()) {
				verdicts.put(m.group(1), m.group(2));
			}
		}
		assertFalse(verdicts.isEmpty(), "USE checked no invariant:\n" + run.transcript());
		return verdicts.entrySet().stream().filter(e -> !e.getValue().equals("OK")).map(Map.Entry::getKey).toList();
	}

	private static Checked tla(String text) throws IOException {
		Path spec = write(text);
		Path cwd = Env.tempDir("unbound");
		var run = UseShell.run(cwd, Optional.of(spec), false, CHECK);
		return new Checked(UseShell.exitCode(Env.tempDir("unbound-q"), spec, CHECK), run, cwd);
	}

	/** USE rejects exactly {@code invariant}, and the plugin reports it violated after {@code steps} steps. */
	private static Checked assertViolatedAsInUse(String name, String invariant, int steps) throws IOException {
		List<String> use = rejectedByUse(name, model(name));
		assertEquals(List.of(invariant), use, "USE's check on " + name);
		Checked plugin = tla(model(name));
		assertEquals(use, plugin.violated(), plugin.run().transcript());
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED " + invariant + " after " + steps + " steps"), plugin.errors(), plugin.run().transcript());
		assertEquals(12, plugin.exit(), plugin.run().transcript());
		return plugin;
	}

	@Test
	void V1_anInvariantWithOneNamedVariableRangesOverTheObjects() throws IOException {
		Checked plugin = assertViolatedAsInUse("one", "Lt", 2);
		assertTrue(plugin.module().contains("Lt == \\A c__a \\in C : "), plugin.module());
	}

	@Test
	void V2_anInvariantWithTwoNamedVariablesRangesEachOverTheObjects() throws IOException {
		Checked plugin = assertViolatedAsInUse("two", "Lt", 3);
		assertTrue(plugin.module().contains("\\A c__a, c__b \\in C : "), plugin.module());
	}

	@Test
	void V3_anInvariantWithThreeNamedVariablesBindsThemAll() throws IOException {
		assertViolatedAsInUse("three", "Lt", 2);
	}

	@Test
	void V4_twoVariablesMayBeTheSameObject() throws IOException {
		assertViolatedAsInUse("same", "Lt", 0);
	}

	@ParameterizedTest(name = "V5 {0}")
	@CsvSource({"one, a.x < 2, a.x < 3", "two, a.x + b.x < 3, a.x + b.x < 5", "three, a.x + b.x + c.x < 5, a.x + b.x + c.x < 7"})
	void V5_anInvariantThatHoldsInUsePasses(String name, String bound, String looser) throws IOException {
		String text = model(name).replace(bound, looser);
		assertTrue(text.contains(looser), text);
		List<String> use = rejectedByUse(name, text);
		assertEquals(List.of(), use, "USE's check on " + name);
		Checked plugin = tla(text);
		assertEquals(use, plugin.violated(), plugin.run().transcript());
		assertEquals(List.of(), plugin.errors(), plugin.run().transcript());
		assertEquals(0, plugin.exit(), plugin.run().transcript());
		assertEquals(1, plugin.run().matching(" distinct_states=9 ").size(), "state count\n" + plugin.run().transcript());
	}

	@Test
	void V6_aNamedInvariantNextToAnUnnamedOneLeavesSelfAsItIs() throws IOException {
		Checked plugin = assertViolatedAsInUse("mixed", "Un", 2);
		assertTrue(plugin.module().lines().anyMatch(l -> l.startsWith("Un == \\A self \\in C")), plugin.module());
	}

	@Test
	void V7_anUndefinedResultOverANamedVariableIsAViolation() throws IOException {
		assertViolatedAsInUse("undefres", "Lt", 1);
	}

	@ParameterizedTest(name = "V8 {0}")
	@CsvSource({"namedself", "bare", "shadow"})
	void V8_aVariableNamedSelfABareAttributeAndAnInnerVariableOfTheSameNameResolveAsInUse(String name) throws IOException {
		assertViolatedAsInUse(name, "Lt", 2);
	}

	@Test
	void V9_oclIsEnabledOnANamedVariableReadsThatObject() throws IOException {
		assertViolatedAsInUse("enabneg", "Lt", 0);
	}

	@ParameterizedTest(name = "V10 {0}")
	@CsvSource({"recnew3, 2", "procnew, 2", "proclocal2, 3"})
	void V10_theObjectThatNewCreatesIsStillThereAfterALabel(String name, int steps) throws IOException {
		assertViolatedAsInUse(name, "Lt", steps);
	}

	@ParameterizedTest(name = "V11 {0}")
	@CsvSource({"initself3", "initall2", "initquery2"})
	void V11_anInitThatReadsStateIsLeftOutAndSaid(String name) throws IOException {
		assertEquals(List.of("Lt"), rejectedByUse(name, model(name)), "USE's check on " + name);
		Checked plugin = tla(model(name));
		assertEquals(3, plugin.exit(), plugin.run().transcript());
		assertEquals(List.of("Error: tla: PARTIAL_PASS the run did not cover C::y,C::Lt"), plugin.errors(), plugin.run().transcript());
		Map<String, Object> attribute = plugin.sliceEntry("C::y");
		assertEquals("removed", attribute.get("status"), attribute.toString());
		assertEquals("INIT_READS_STATE", attribute.get("code"), attribute.toString());
		Map<String, Object> invariant = plugin.sliceEntry("C::Lt");
		assertEquals("removed", invariant.get("status"), invariant.toString());
		assertEquals("C::y", invariant.get("depends"), invariant.toString());
	}

	@Test
	void V11_anInitMadeOfLetsAndLiteralsStillPasses() throws IOException {
		List<String> use = rejectedByUse("initlet", model("initlet"));
		assertEquals(List.of(), use, "USE's check on initlet");
		Checked plugin = tla(model("initlet"));
		assertEquals(List.of(), plugin.errors(), plugin.run().transcript());
		assertEquals(0, plugin.exit(), plugin.run().transcript());
	}

	@Test
	void V12_aParameterOfTheInitOperationIsRefused() throws IOException {
		assertEquals(List.of("Lt"), rejectedByUse("setupparam", model("setupparam")), "USE's check on setupparam");
		Checked plugin = tla(model("setupparam"));
		assertTrue(plugin.errors().contains("Error: tla: UNKNOWN_MODEL_ELEMENT C::setup: a parameter of the init operation, which no caller binds: "
				+ "k of C::setup is not lowered yet"), plugin.run().transcript());
		assertEquals(4, plugin.exit(), plugin.run().transcript());
		assertFalse(Files.exists(plugin.cwd().resolve("out/M.tla")), plugin.run().transcript());
	}

	@Test
	void V14_aDeclaredVariableThatNothingAssignsIsUndefined() throws IOException {
		assertViolatedAsInUse("decl", "Lt", 2);
	}
}
