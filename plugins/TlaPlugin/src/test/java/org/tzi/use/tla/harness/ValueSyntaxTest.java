package org.tzi.use.tla.harness;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.CModel;
import org.tzi.use.tla.support.Judged;

/**
 * A value that the spec or its configuration file writes is the value of USE, and TLC parses it. Each claim runs USE's own
 * check, then {@code tla -check} on the same model, and compares the two verdicts.
 */
class ValueSyntaxTest {
	/** USE sets the constant N, runs the init operation and checks, then runs the given commands; then the plugin's verdict. */
	private static Judged constant(String type, String value, String invariant, String... then) {
		List<String> commands = new ArrayList<>(List.of("constants N = " + value));
		commands.addAll(List.of(CModel.after(then)));
		return Judged.of(CModel.of(invariant).withHead("constants N : " + type).text(), commands.toArray(String[]::new));
	}

	@Test
	void S1_aLineBreakInAStringIsTheStringThatUseCompares() {
		CModel.of("self.t = 'a\\nb'").withBody("self.t := 'a\\nb'; self.x := 1").judged().assertViolatedAsInUse(0);
	}

	@Test
	void S2_aLineBreakAReturnAndATabAreOneCharacterEach() {
		CModel.of("'a\\nb\\r\\t'.size() = 5").judged().assertPassAsInUse();
	}

	@Test
	void S3_aStringConstantWithABackslashAndAQuoteIsWritten() {
		constant("String", "'a\\\\b\"'", "self.t.size() < N.size()").assertPassAsInUse();
	}

	@Test
	void S4_aNegativeIntegerConstantIsWritten() {
		constant("Integer", "-3", "self.x < N").assertViolatedAsInUse(0);
	}

	@Test
	void S5_aSetConstantWithANegativeIntegerIsWritten() {
		constant("Set(Integer)", "Set{-1, 0, 1}", "N->includes(self.x - 1)", "!p.bump()", "check").assertPassAsInUse();
	}
}
