package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;

/**
 * The judges of the U7 claims, on their own: they do not run the plugin, so they hold before and after U7. The states of C2
 * are the seven that the spec lists. The judge of C1 reaches its eight states with deadlock checking on. USE's own search
 * through the shell reaches the judges' states, so a claim that compares the plugin to them compares it to USE.
 */
class ChoiceJudgesTest {
	private static final String NO_ERROR = "Model checking completed. No error has been found.";

	private static final Set<String> C2_STATES = Set.of(
			"x=0 held={} pc=A,A",
			"x=2 held={1} pc=A,Done",
			"x=2 held={1} pc=Done,A",
			"x=2 held={2} pc=A,Done",
			"x=2 held={2} pc=Done,A",
			"x=1 held={1,2} pc=Done,Done",
			"x=4 held={1,2} pc=Done,Done");

	@Test
	void theChoiceJudgeHasTheSevenStatesOfTheSpecWithDeadlockCheckingOn() {
		var judge = ChoiceJudges.judge("ChoiceJudge");
		assertTrue(judge.output().stream().anyMatch(l -> l.contains(NO_ERROR)), String.join("\n", judge.output()));
		assertTrue(judge.output().stream().anyMatch(l -> l.contains("7 distinct states found")), String.join("\n", judge.output()));
		assertEquals(C2_STATES, ChoiceJudges.choiceRows(judge));
	}

	@Test
	void useReachesTheSameSevenStatesByStepWithItsChoices() {
		assertEquals(C2_STATES, ChoiceJudges.useRows(ChoiceJudges.modelFile("models/u4a-choice.use")));
	}

	@Test
	void thePickJudgeHasEightStatesWithTheTerminalStutterAndDeadlockCheckingOn() {
		var judge = ChoiceJudges.judge("Pick");
		assertTrue(judge.output().stream().anyMatch(l -> l.contains(NO_ERROR)), String.join("\n", judge.output()));
		assertTrue(judge.output().stream().anyMatch(l -> l.contains("8 distinct states found")), String.join("\n", judge.output()));
		assertEquals(8, ChoiceJudges.pickRows(judge).size());
	}

	@Test
	void theNestedJudgeAndUseReachTheSameStates() {
		var judge = ChoiceJudges.judge("NestedJudge");
		assertTrue(judge.output().stream().anyMatch(l -> l.contains(NO_ERROR)), String.join("\n", judge.output()));
		Set<String> rows = ChoiceJudges.choiceRows(judge);
		assertTrue(rows.contains("x=0 held={} pc=A,A"), rows.toString());
		assertEquals(rows, ChoiceJudges.useRows(ChoiceJudges.modelFile("models/nested-with-in-either.use")));
	}
}
