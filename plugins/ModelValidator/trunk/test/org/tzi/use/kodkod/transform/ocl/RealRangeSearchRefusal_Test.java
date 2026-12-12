package org.tzi.use.kodkod.transform.ocl;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * mv -validate must not search with a Real_min above Real_max: mv -vc calls such a
 * configuration invalid, so the search refuses it with the rule named, as it does for
 * Integer_min above Integer_max, and gives no verdict. A step that is too large for the
 * range only is reported by mv -vc and does not stop the search.
 */
public class RealRangeSearchRefusal_Test extends MvCommandSession {

	private static final String SPEC = "model R2\n"
			+ "class A\n"
			+ "attributes\n"
			+ "  r : Real\n"
			+ "end\n"
			+ "constraints\n"
			+ "context A inv t: true\n";

	private static final String HEAD = "[default]\nA_min = 1\nA_max = 1\nA_r_min = -1\n";

	private static final String MIN_ABOVE_MAX = "REAL_SETTINGS_MIN_LESS_THAN_OR_EQUAL_MAX";

	private static boolean hasVerdict(String output) {
		return output.contains("SATISFIABLE");
	}

	// claim 3.2.1
	@Test
	public void validateRefusesARealMinAboveRealMax() throws Exception {
		open(SPEC);
		String output = validate(file("bad2.properties", HEAD + "Real_min = 5\nReal_max = 1\nReal_step = 0.5\n"));
		assertTrue(output, output.contains("ERROR The configuration breaks these rules."));
		assertTrue(output, output.contains("Rule " + MIN_ABOVE_MAX + " is violated."));
		assertTrue(output, output.contains("ERROR Error while reading .properties file. "
				+ "The model validator does not search with this configuration."));
		assertFalse(output, hasVerdict(output));
	}

	// claim 3.2.2, must keep working
	@Test
	public void configCheckCallsARealMinAboveRealMaxInvalid() throws Exception {
		open(SPEC);
		String output = configCheck(file("bad2.properties", HEAD + "Real_min = 5\nReal_max = 1\nReal_step = 0.5\n"));
		assertTrue(output, output.contains("Config default is invalid."));
		assertTrue(output, output.contains("Rule " + MIN_ABOVE_MAX + " is violated."));
	}

	// claim 3.2.3, must keep working
	@Test
	public void validateSearchesARealMinBelowRealMax() throws Exception {
		open(SPEC);
		String path = file("good2.properties", HEAD + "Real_min = 1\nReal_max = 5\nReal_step = 0.5\n");
		String vc = configCheck(path);
		assertTrue(vc, vc.contains("Config default is valid."));
		log.getBuffer().setLength(0);
		String output = validate(path);
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, output.contains("INFO SATISFIABLE"));
		assertFalse(output, output.contains("UNSATISFIABLE"));
		assertTrue(useCheckPasses());
	}

	// claim 3.2.4, must keep working
	@Test
	public void aStepLargerThanTheRangeDoesNotStopTheSearch() throws Exception {
		open(SPEC);
		String path = file("one.properties", HEAD + "Real_min = 1\nReal_max = 1\nReal_step = 0.5\n");
		String vc = configCheck(path);
		assertTrue(vc, vc.contains("REAL_SETTINGS_STEP_GREATER_THAN_ZERO_AND_LESS_THAN_OR_EQUAL_MAX_MINUS_MIN"));
		log.getBuffer().setLength(0);
		String output = validate(path);
		assertFalse(output, output.contains("ERROR"));
		assertTrue(output, output.contains("INFO SATISFIABLE"));
		assertFalse(output, output.contains("UNSATISFIABLE"));
		assertTrue(useCheckPasses());
	}

	// claim 3.2.5, must keep working
	@Test
	public void validateStillRefusesAnIntegerMinAboveIntegerMax() throws Exception {
		open(SPEC);
		String output = validate(file("int.properties", "[default]\nA_min = 1\nA_max = 1\nInteger_min = 5\nInteger_max = 1\n"));
		assertTrue(output, output.contains("Rule INTEGER_SETTINGS_MIN_LESS_THAN_OR_EQUAL_MAX is violated."));
		assertFalse(output, hasVerdict(output));
	}
}
