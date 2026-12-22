package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C1 to C7 and C9 of issue #299: a long or nested expression translates to a spec that grows with the expression,
 * and TLC computes for it the value that USE computes. All run through the real USE shell.
 */
class NestedExprClaimsTest {
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";
	/** The fixed spec needs little memory. The bound makes a spec that doubles per level fail soon. */
	private static final List<String> SMALL_HEAP = List.of("-Xmx1g");

	private static Path write(Path cwd, String name, String text) throws IOException {
		return Files.writeString(cwd.resolve(name + ".use"), text);
	}

	/**
	 * A check that passes: no error line, exit status 0 under -q, and the fields of the scope line, returned here. The shell
	 * commands, if any, run before the check.
	 */
	private static Map<String, String> pass(Path model, List<String> flags, String... commands) {
		List<String> script = new ArrayList<>(Arrays.asList(commands));
		script.add(CHECK);
		String[] all = script.toArray(String[]::new);
		Path cwd = model.getParent();
		UseShell.Run run = UseShell.run(cwd, Optional.of(model), false, flags, all);
		assertTrue(run.matching("Error:").isEmpty(), run.transcript());
		List<String> scope = run.matching("tla: scope ");
		assertEquals(1, scope.size(), run.transcript());
		assertEquals(0, UseShell.run(cwd, Optional.of(model), true, flags, all).exit(), "exit status under -q\n" + run.transcript());
		return Arrays.stream(scope.get(0).substring(scope.get(0).indexOf("tla: scope ") + "tla: scope ".length()).split(" "))
				.map(f -> f.split("=", 2)).collect(Collectors.toMap(f -> f[0], f -> f[1], (a, b) -> a, HashMap::new));
	}

	private static Set<String> names(String commaList) {
		return new TreeSet<>(Arrays.asList(commaList.split(",")));
	}

	/** {@code first + more + more ...}, with {@code terms} terms. */
	private static String sum(String first, String more, int terms) {
		return first + (" + " + more).repeat(terms - 1);
	}

	/** One object with n = 0 that the step inc takes to 2: three states. */
	private static String oneCounter(String constraints) {
		return """
				@tla(init="World::setup", invariants="every-state")
				model Deep
				@tla(objects="1")
				class World
				operations
				  setup()
				  begin
				    declare c : C;
				    c := new C;
				    c.n := 0
				  end
				end
				@tla(objects="1")
				class C
				attributes
				  n : Integer
				operations
				  @tla(step="call")
				  inc()
				  begin
				    self.n := self.n + 1
				  end
				  pre below: self.n < 2
				end
				constraints
				""" + constraints;
	}

	/** A sum of T terms against {@code factor * self.n}, and ten sums of T/10 terms joined with and. */
	private static String sums(int t, int factor) {
		String part = "(" + sum("self.n", "self.n", t / 10) + " = " + t / 10 + " * self.n)";
		return oneCounter("context C inv total: " + sum("self.n", "self.n", t) + " = " + factor + " * self.n\n"
				+ "context C inv parts: " + String.join(" and ", java.util.Collections.nCopies(10, part)) + "\n");
	}

	private static long checkedSize(int terms, List<String> flags) throws IOException {
		Path cwd = Env.tempDir("nested-c1");
		Map<String, String> scope = pass(write(cwd, "Deep", sums(terms, terms)), flags);
		assertEquals("3", scope.get("distinct_states"), scope.toString());
		assertEquals(Set.of("total", "parts"), names(scope.get("invariants")));
		long size = Files.size(cwd.resolve("out/Deep.tla"));
		assertTrue(size <= 3000 + 160L * terms, "a spec of " + size + " bytes for " + terms + " terms, over " + (3000 + 160L * terms));
		return size;
	}

	@Test
	void C1_theSpecOfASumGrowsLinearlyWithItsTerms() throws IOException {
		long ten = checkedSize(10, List.of());
		checkedSize(20, List.of());
		long forty = checkedSize(40, List.of());
		long twoHundred = checkedSize(200, List.of());
		assertTrue(twoHundred - forty <= 6 * (forty - ten), "sizes at 10, 40 and 200 terms: " + ten + ", " + forty + ", " + twoHundred);
	}

	@Test
	void C2_tlcParsesAndEvaluatesTheSpecOfTwoHundredTerms() throws IOException {
		Path model = write(Env.tempDir("nested-c2"), "Deep", sums(200, 200));
		assertEquals("3", pass(model, SMALL_HEAP).get("distinct_states"));
	}

	/** The judge is USE's check, run in the three states that inc reaches. */
	@Test
	void C3_anUndefinedOperandAtAnyDepthHasTheValueUseComputes() throws IOException {
		String text = Env.resource("models/nested-deep.use");
		Set<String> invariants = Pattern.compile("inv (\\w+):").matcher(text).results().map(m -> m.group(1)).collect(Collectors.toCollection(TreeSet::new));
		assertEquals(25, invariants.size());
		Path model = write(Env.tempDir("nested-c3"), "Deep", text);
		String inc = "!C.allInstances()->any(c | true).inc()";
		UseShell.Run use = UseShell.run(model.getParent(), Optional.of(model), false, "!new World('w')", "!w.setup()", "check", inc, "check", inc,
				"check", "?C.allInstances()->collect(n)");
		assertTrue(use.matching("Error").isEmpty(), use.transcript());
		assertEquals(3, use.matching("checked 25 invariants").stream().filter(l -> l.contains(" 0 failures.")).count(), use.transcript());
		assertEquals(1, use.matching("Bag{2} : Bag(Integer)").size(), use.transcript());

		Map<String, String> scope = pass(model, SMALL_HEAP);
		assertEquals("3", scope.get("distinct_states"), scope.toString());
		assertEquals(invariants, names(scope.get("invariants")));
	}

	@Test
	@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
	void C4_aLongExpressionKeepsItsValueInEveryContextWhereThePluginPrintsOne() throws IOException {
		Path model = write(Env.tempDir("nested-c4"), "Contexts", Env.resource("models/nested-contexts.use"));
		Map<String, String> scope = pass(model, SMALL_HEAP);
		assertEquals("9", scope.get("distinct_states"), scope.toString());
		assertEquals(Set.of("C_inc", "P_run", "Terminating"), names(scope.get("actions")));
		assertEquals(8, names(scope.get("invariants")).size(), scope.toString());
		assertEquals(3, names(scope.get("properties")).size(), scope.toString());
	}

	@Test
	void C5_aNameOfTheSpecNeverClashesWithANameOfTheModel() throws IOException {
		Path model = write(Env.tempDir("nested-c5"), "Capture", Env.resource("models/nested-capture.use"));
		assertEquals("5", pass(model, SMALL_HEAP, "constants v2 = 3").get("distinct_states"));
	}

	@Test
	void C6_aSortOfASortedSequenceIsParsedByTlc() throws IOException {
		Path model = write(Env.tempDir("nested-c6"), "Deep",
				oneCounter("context C inv sorted: Sequence{3, 1, 2}->sortedBy(x | x)->sortedBy(y | -y)->first() = 3\n"));
		assertEquals("3", pass(model, SMALL_HEAP).get("distinct_states"));
	}

	/** An init operation that adds 1 to n, k times. */
	private static String increments(int k) {
		return """
				@tla(init="World::setup", invariants="every-state")
				model Start
				@tla(objects="1")
				class World
				operations
				  setup()
				  begin
				    declare c : C;
				    c := new C;
				    c.n := 0%s
				  end
				end
				@tla(objects="1")
				class C
				attributes
				  n : Integer
				operations
				  @tla(step="call")
				  inc()
				  begin
				    self.n := self.n + 1
				  end
				  pre below: self.n < %d
				end
				constraints
				context C inv value: self.n >= %d and self.n <= %d
				""".formatted(";\n    c.n := c.n + 1".repeat(k), k + 1, k, k + 1);
	}

	/** USE computes n = k after setup. TLC has one initial state, and the invariant and the step fix its value to k. */
	@Test
	void C7_theStartStateOfRepeatedAssignmentsGrowsLinearlyAndHasTheValueUseComputes() throws IOException {
		int[][] bounds = { { 4, 3094 }, { 8, 3752 }, { 20, 5738 } };
		for (int[] bound : bounds) {
			int k = bound[0];
			Path cwd = Env.tempDir("nested-c7");
			Path model = write(cwd, "Start", increments(k));
			UseShell.Run use = UseShell.run(cwd, Optional.of(model), false, "!new World('w')", "!w.setup()", "?C.allInstances()->collect(n)");
			assertEquals(1, use.matching("Bag{" + k + "} : Bag(Integer)").size(), use.transcript());
			Map<String, String> scope = pass(model, SMALL_HEAP);
			assertEquals("1", scope.get("initial_states"), scope.toString());
			assertEquals("2", scope.get("distinct_states"), scope.toString());
			long size = Files.size(cwd.resolve("out/Start.tla"));
			assertTrue(size <= bound[1], "a spec of " + size + " bytes for " + k + " assignments, over " + bound[1]);
		}
	}

	/** USE's check fails as soon as n is not 0, and the plugin reports the violated invariant with exit status 12. */
	@Test
	void C9_aWrongLongSumIsReportedAsViolated() throws IOException {
		Path cwd = Env.tempDir("nested-c9");
		Path model = write(cwd, "Deep", sums(40, 41));
		UseShell.Run use = UseShell.run(cwd, Optional.of(model), false, "!new World('w')", "!w.setup()", "!C.allInstances()->any(c | true).inc()", "check");
		assertEquals(1, use.matching("checked 2 invariants").stream().filter(l -> l.contains(" 1 failure.")).count(), use.transcript());

		UseShell.Run run = UseShell.run(cwd, Optional.of(model), false, SMALL_HEAP, CHECK);
		assertTrue(run.matching("Error: tla:").stream().anyMatch(l -> l.contains("total")), run.transcript());
		assertEquals(12, UseShell.run(cwd, Optional.of(model), true, SMALL_HEAP, CHECK).exit(), run.transcript());
	}
}
