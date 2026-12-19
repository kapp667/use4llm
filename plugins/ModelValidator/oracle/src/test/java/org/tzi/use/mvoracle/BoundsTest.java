package org.tzi.use.mvoracle;

import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The tests of the oracle's bounds check, ci/oracle/bounds-tests/run.sh. They need no build input. */
class BoundsTest {
	private static final Path REPO = Path.of(System.getProperty("repo")).toAbsolutePath().normalize();
	private static final Path EVIDENCE = Path.of(System.getProperty("evidence"));

	/** Every case passes, and at least one case ran. */
	@Test
	void boundsTests() throws Exception {
		String output = Script.check(List.of("bash", REPO.resolve("ci/oracle/bounds-tests/run.sh").toString()),
				REPO, Map.of(), EVIDENCE.resolve("bounds-tests.log"));
		if (!Pattern.compile("(?m)^PASS ").matcher(output).find()) {
			fail("verified zero cases, no PASS line:\n" + output);
		}
	}
}
