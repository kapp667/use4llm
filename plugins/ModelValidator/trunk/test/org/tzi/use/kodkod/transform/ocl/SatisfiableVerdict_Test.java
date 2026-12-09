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
import org.tzi.use.kodkod.plugin.KodkodValidateCmd;

/**
 * Tests that mv -validate reports SATISFIABLE only for a state USE accepted: the verdict line
 * comes once, after USE built and checked the state it shows, and a run in which USE refused
 * every solution has no verdict line.
 */
public class SatisfiableVerdict_Test {

	/** Two compositions between A and B that point at each other: a link in each makes a part-whole cycle. */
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

	/** USE refuses the first two solutions of these bounds (a cycle); the third one has an A and two Bs. */
	private static final String CYCLE_THEN_ACCEPTED = "[default]\n"
			+ "Integer_min = -10\nInteger_max = 10\nString_max = 10\n"
			+ "Real_min = -2.0\nReal_max = 2.0\nReal_step = 0.5\n"
			+ "A_min = 1\nA_max = 1\nB_min = 1\nB_max = 2\n"
			+ "AC1_min = 1\nAC1_max = 1\nAC2_min = 1\nAC2_max = 1\n";

	/** The only solution of these bounds is a cycle, which USE refuses; the search then finds no other. */
	private static final String CYCLE_ONLY = "[default]\n"
			+ "Integer_min = -10\nInteger_max = 10\nString_max = 10\n"
			+ "Real_min = -2.0\nReal_max = 2.0\nReal_step = 0.5\n"
			+ "A_min = 1\nA_max = 1\nB_min = 1\nB_max = 1\n"
			+ "AC1_min = 1\nAC1_max = 1\nAC2_min = 1\nAC2_max = 1\n";

	/** The one solution has a second link object that USE cannot create. */
	private static final String LINK_OBJECTS = "model AssocClass\n"
			+ "class A\n"
			+ "end\n"
			+ "class B\n"
			+ "end\n"
			+ "associationclass abG between\n"
			+ "  A[0..*] role raG\n"
			+ "  B[0..*] role rbG\n"
			+ "end\n"
			+ "associationclass abS < abG between\n"
			+ "  A[0..*] role raS\n"
			+ "  B[0..*] role rbS\n"
			+ "end\n";

	private static final String LINK_OBJECTS_ONE_EACH = "[default]\n"
			+ "Integer_min = -10\nInteger_max = 10\nString_max = 10\n"
			+ "Real_min = -2.0\nReal_max = 2.0\nReal_step = 0.5\n"
			+ "A_min = 1\nA_max = 1\nabG_min = 1\nabG_max = 1\nabS_min = 1\nabS_max = 1\nB_min = 1\nB_max = 1\n";

	/** One A, one B, no cycle possible with at most one link of AC2: USE accepts the first solution. */
	private static final String ACCEPTED_AT_ONCE = "[default]\n"
			+ "Integer_min = -10\nInteger_max = 10\nString_max = 10\n"
			+ "Real_min = -2.0\nReal_max = 2.0\nReal_step = 0.5\n"
			+ "A_min = 1\nA_max = 1\nB_min = 1\nB_max = 1\n"
			+ "AC1_min = 1\nAC1_max = 1\nAC2_min = 0\nAC2_max = 1\n";

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private PluginShell shell;

	@After
	public void tearDown() {
		shell.close();
	}

	@Test
	public void oneVerdictLineAfterUseAcceptedTheThirdSolution() throws Exception {
		shell = new PluginShell(CYCLE);
		List<String> lines = lines(shell.run(new KodkodValidateCmd(), file("m3.properties", CYCLE_THEN_ACCEPTED)));
		String output = String.join("\n", lines);

		// the premise of the run: USE refused two solutions and accepted the third
		assertEquals(output, 2, countContaining(lines, "Trying to find a new solution!"));
		assertEquals(output, 3, countEqual(lines, "INFO Create object diagram"));

		List<Integer> verdicts = verdictLines(lines);
		assertEquals(output, 1, verdicts.size());
		assertEquals(output, "INFO SATISFIABLE", lines.get(verdicts.get(0)));
		assertTrue(output, verdicts.get(0) > lastIndexContaining(lines, "Trying to find a new solution!"));
		assertTrue(output, verdicts.get(0) > lastIndexEqual(lines, "INFO Create object diagram"));
		assertEquals(output, 3, shell.system().state().allObjects().size());
		assertTrue(output, useCheckPasses());
	}

	@Test
	public void noVerdictLineWhenUseRefusedTheOnlySolution() throws Exception {
		shell = new PluginShell(CYCLE);
		List<String> lines = lines(shell.run(new KodkodValidateCmd(), file("nocycle03.properties", CYCLE_ONLY)));
		String output = String.join("\n", lines);

		assertEquals(output, 1, countContaining(lines, "Trying to find a new solution!"));
		assertEquals(output, Collections.<Integer>emptyList(), verdictLines(lines));
		assertEquals(output, 1, countContaining(lines, "ERROR No verdict."));
		assertEquals(output, 0, shell.system().state().allObjects().size());
	}

	@Test
	public void noVerdictLineWhenUseCannotCreateTheLinkObjects() throws Exception {
		shell = new PluginShell(LINK_OBJECTS);
		List<String> lines = lines(shell.run(new KodkodValidateCmd(), file("t117.properties", LINK_OBJECTS_ONE_EACH)));
		String output = String.join("\n", lines);

		assertEquals(output, 1, countContaining(lines, "Link object creation failed!"));
		assertEquals(output, Collections.<Integer>emptyList(), verdictLines(lines));
		assertEquals(output, 1, countContaining(lines, "ERROR No verdict."));
		assertEquals(output, 0, shell.system().state().allObjects().size());
	}

	@Test
	public void oneVerdictLineForAStateUseAcceptedAtOnce() throws Exception {
		shell = new PluginShell(CYCLE);
		List<String> lines = lines(shell.run(new KodkodValidateCmd(), file("m1.properties", ACCEPTED_AT_ONCE)));
		String output = String.join("\n", lines);

		assertEquals(output, 0, countContaining(lines, "Trying to find a new solution!"));
		assertEquals(output, 1, verdictLines(lines).size());
		assertEquals(output, "INFO SATISFIABLE", lines.get(verdictLines(lines).get(0)));
		assertEquals(output, 2, shell.system().state().allObjects().size());
		assertTrue(output, useCheckPasses());
	}

	/** The indexes of the lines that are a verdict, alone on their line. */
	static List<Integer> verdictLines(List<String> lines) {
		List<Integer> found = new ArrayList<Integer>();
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).matches("INFO (TRIVIALLY_)?(UN)?SATISFIABLE")) {
				found.add(i);
			}
		}
		return found;
	}

	static List<String> lines(String output) {
		List<String> lines = new ArrayList<String>();
		for (String line : output.split("\n")) {
			lines.add(line.replace("\r", ""));
		}
		return lines;
	}

	private static int countContaining(List<String> lines, String text) {
		int count = 0;
		for (String line : lines) {
			if (line.contains(text)) {
				count++;
			}
		}
		return count;
	}

	private static int countEqual(List<String> lines, String text) {
		return Collections.frequency(lines, text);
	}

	private static int lastIndexContaining(List<String> lines, String text) {
		for (int i = lines.size() - 1; i >= 0; i--) {
			if (lines.get(i).contains(text)) {
				return i;
			}
		}
		return -1;
	}

	private static int lastIndexEqual(List<String> lines, String text) {
		return lines.lastIndexOf(text);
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
