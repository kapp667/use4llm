package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;

/**
 * Claim P13 of spec 15: {@code GeneratedSpec.actions()} lists the names that {@code Next} joins, in order, and is empty
 * when {@code Next} is {@code FALSE}. The judge is the {@code Next} line of the module text.
 */
class GeneratedActionsTest {
	private static GeneratedSpec spec(String useText) {
		return ClaimModels.spec(ClaimModels.lowered(useText, new NoConstants()));
	}

	private static String nextLine(GeneratedSpec spec) {
		return spec.main().tla().lines().filter(l -> l.startsWith("Next == ")).findFirst().orElseThrow();
	}

	/** The disjuncts that the Next line joins. */
	private static List<String> disjuncts(GeneratedSpec spec) {
		return Arrays.asList(nextLine(spec).substring("Next == ".length()).split(" \\\\/ "));
	}

	@Test
	void P13_theActionsAreTheNamesThatNextJoinsInOrder() {
		GeneratedSpec spec = spec(Env.resource("verdict/fire.use"));
		assertEquals("Next == Counter_new \\/ Counter_tick", nextLine(spec));
		assertEquals(List.of("Counter_new", "Counter_tick"), spec.actions());
	}

	@Test
	void P13_aModelWithNoActionHasNoActionsAndANextOfFalse() {
		GeneratedSpec spec = spec(Env.resource("verdict/onlyinit.use"));
		assertEquals("Next == FALSE", nextLine(spec));
		assertEquals(List.of(), spec.actions());
	}

	@Test
	void P13_terminatingIsListedLastAndEveryDisjunctOfNextHasOneName() {
		GeneratedSpec spec = spec(ClaimModels.handoverText("b/u9a-await.use"));
		assertTrue(spec.main().tla().contains("\nTerminating == "), spec.main().tla());
		List<String> actions = spec.actions();
		assertEquals("Terminating", actions.get(actions.size() - 1));
		assertEquals(disjuncts(spec).size(), actions.size(), nextLine(spec));
		int from = 0;
		for (String name : actions) {
			int at = nextLine(spec).indexOf(name, from);
			assertTrue(at >= from, name + " follows the names before it in " + nextLine(spec));
			from = at + name.length();
		}
	}
}
