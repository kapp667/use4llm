package org.tzi.use.kodkod.transform.ocl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.tzi.use.kodkod.plugin.KodkodScrollingValidateCmd;
import org.tzi.use.kodkod.plugin.KodkodValidateCmd;
import org.tzi.use.uml.sys.MObject;
import org.tzi.use.uml.sys.MSystemState;

/**
 * Tests the object diagram USE shows after mv -validate and mv -scrolling: it is the diagram of the last
 * run. A run that accepted no solution leaves no diagram of an earlier run behind, and a scrolling run
 * that ends after showing solutions keeps the last one it showed.
 */
public class StateAfterUnsatisfiable_Test {

	private static final String ACC = "model Acc\n"
			+ "class A\n"
			+ "attributes\n"
			+ "  n : Integer\n"
			+ "end\n"
			+ "constraints\n"
			+ "context A inv pos: self.n > 0\n";

	private static final String CYCLE = "model TestAggregationComposition\n"
			+ "class A\n"
			+ "end\n"
			+ "class B\n"
			+ "end\n"
			+ "composition AC1 between\n"
			+ "  A[0..*] role parent1\n"
			+ "  B[0..*] role child1\n"
			+ "end\n"
			+ "composition AC2 between\n"
			+ "  B[0..*] role parent2\n"
			+ "  A[0..*] role child2\n"
			+ "end\n";

	private static final String DEFAULT_BOUNDS = "[default]\n"
			+ "Integer_min = -10\nInteger_max = 10\nString_max = 10\n"
			+ "Real_min = -2.0\nReal_max = 2.0\nReal_step = 0.5\n";

	/** One or two As with n in -2..3: satisfiable. */
	private static final String ACC_SAT = "A_min = 1\nA_max = 2\nInteger_min = -2\nInteger_max = 3\n";

	/** One or two As with n in -2..0: no n is positive, so unsatisfiable, and nothing was refused. */
	private static final String ACC_UNSAT = "A_min = 1\nA_max = 2\nInteger_min = -2\nInteger_max = 0\n";

	/** One A with n in -2..2: exactly two solutions, n = 2 then n = 1. */
	private static final String ACC_TWO = "A_min = 1\nA_max = 1\nInteger_min = -2\nInteger_max = 2\n";

	/** Three objects: USE accepts the third solution of these bounds. */
	private static final String CYCLE_SAT = DEFAULT_BOUNDS
			+ "A_min = 1\nA_max = 1\nB_min = 1\nB_max = 2\nAC1_min = 1\nAC1_max = 1\nAC2_min = 1\nAC2_max = 1\n";

	/** AC1 needs two links from one A and one B: trivially unsatisfiable. */
	private static final String CYCLE_TRIVIALLY_UNSAT = DEFAULT_BOUNDS
			+ "A_min = 1\nA_max = 1\nB_min = 1\nB_max = 1\nAC1_min = 2\nAC1_max = 2\n";

	/** The only solution is a cycle that USE refuses. */
	private static final String CYCLE_REFUSED = DEFAULT_BOUNDS
			+ "A_min = 1\nA_max = 1\nB_min = 1\nB_max = 1\nAC1_min = 1\nAC1_max = 1\nAC2_min = 1\nAC2_max = 1\n";

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private PluginShell shell;

	@After
	public void tearDown() {
		shell.close();
	}

	@Test
	public void unsatisfiableRunLeavesNoObjectOfTheEarlierRun() throws Exception {
		shell = new PluginShell(ACC);
		String first = shell.run(new KodkodValidateCmd(), file("sat.properties", ACC_SAT));
		assertTrue(first, SatisfiableVerdict_Test.lines(first).contains("INFO SATISFIABLE"));
		assertTrue(first, shell.system().state().allObjects().size() >= 1);

		String second = shell.run(new KodkodValidateCmd(), file("unsat.properties", ACC_UNSAT));

		assertTrue(second, SatisfiableVerdict_Test.lines(second).contains("INFO UNSATISFIABLE"));
		assertEquals(second, 0, shell.system().state().allObjects().size());
	}

	@Test
	public void triviallyUnsatisfiableRunLeavesNoObjectOfTheEarlierRun() throws Exception {
		shell = new PluginShell(CYCLE);
		String first = shell.run(new KodkodValidateCmd(), file("m3.properties", CYCLE_SAT));
		assertTrue(first, SatisfiableVerdict_Test.lines(first).contains("INFO SATISFIABLE"));
		assertEquals(first, 3, shell.system().state().allObjects().size());

		String second = shell.run(new KodkodValidateCmd(), file("unsat.properties", CYCLE_TRIVIALLY_UNSAT));

		assertTrue(second, SatisfiableVerdict_Test.lines(second).contains("INFO TRIVIALLY_UNSATISFIABLE"));
		assertEquals(second, 0, shell.system().state().allObjects().size());
	}

	@Test
	public void scrollingKeepsTheLastSolutionItShowedWhenNoneIsLeft() throws Exception {
		shell = new PluginShell(ACC);
		String first = shell.run(new KodkodScrollingValidateCmd(), file("two.properties", ACC_TWO));
		assertEquals(first, "[2]", attributeN());
		String second = shell.run(new KodkodScrollingValidateCmd(), "next");
		assertEquals(second, "[1]", attributeN());

		String third = shell.run(new KodkodScrollingValidateCmd(), "next");

		List<String> lines = SatisfiableVerdict_Test.lines(third);
		assertTrue(third, lines.contains("INFO UNSATISFIABLE"));
		assertTrue(third, third.contains("`previous'"));
		assertEquals(third, "[1]", attributeN());
		assertTrue(third, useCheckPasses());
	}

	@Test
	public void refusedRunLeavesNoObjectOfTheEarlierRun() throws Exception {
		shell = new PluginShell(CYCLE);
		String first = shell.run(new KodkodValidateCmd(), file("m3.properties", CYCLE_SAT));
		assertEquals(first, 3, shell.system().state().allObjects().size());

		String second = shell.run(new KodkodValidateCmd(), file("refused.properties", CYCLE_REFUSED));

		assertTrue(second, second.contains("ERROR No verdict."));
		assertEquals(second, 0, shell.system().state().allObjects().size());
	}

	/** The n of every A in the state, in USE's notation, sorted. */
	private String attributeN() {
		MSystemState state = shell.system().state();
		List<String> values = new ArrayList<String>();
		for (MObject object : state.allObjects()) {
			values.add(object.state(state).attributeValue("n").toString());
		}
		Collections.sort(values);
		return values.toString();
	}

	/** USE's check command on the current state: true when no invariant fails. */
	private boolean useCheckPasses() {
		return shell.system().state().check(new PrintWriter(new StringWriter()), false, false, false,
				Collections.<String>emptyList());
	}

	private String file(String name, String content) throws Exception {
		File file = folder.newFile(name);
		Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
		return file.getPath();
	}
}
