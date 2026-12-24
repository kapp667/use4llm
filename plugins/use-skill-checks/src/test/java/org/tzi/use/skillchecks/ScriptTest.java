package org.tzi.use.skillchecks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Surefire maps an AssertionError to a failure and any other exception to an error. */
class ScriptTest {
	@TempDir
	Path dir;

	private String run(String script) throws Exception {
		return Script.check(List.of("bash", "-c", script), dir, Map.of(), dir.resolve("out.log"));
	}

	@Test
	void exitZeroReturnsTheOutput() throws Exception {
		assertEquals("PASS 3 cases\n", run("echo 'PASS 3 cases'"));
	}

	@Test
	void exitOneIsAFailureThatHoldsTheOutput() {
		AssertionError e = assertThrows(AssertionError.class, () -> run("echo '-> 8 : Integer'; exit 1"));
		assertTrue(e.getMessage().contains("-> 8 : Integer"), e.getMessage());
	}

	@Test
	void exitTwoIsAnError() {
		IllegalStateException e = assertThrows(IllegalStateException.class,
				() -> run("echo 'missing input: use-gui.jar' >&2; exit 2"));
		assertTrue(e.getMessage().contains("missing input: use-gui.jar"), e.getMessage());
	}

	@Test
	void anyOtherStatusIsAnError() {
		assertThrows(IllegalStateException.class, () -> run("exit 3"));
	}

	@Test
	void casesReadsTheLastPassLine() {
		assertEquals(150, Script.cases("seed 1\nPASS 150 seeds from 1, 12 labels\n"));
	}

	@Test
	void zeroCasesFail() {
		assertThrows(AssertionError.class, () -> Script.cases("PASS 0 sets over 0..4\n"));
	}

	@Test
	void noPassLineFails() {
		assertThrows(AssertionError.class, () -> Script.cases("ALL PASS\n"));
	}

	@Test
	void aMissingInputIsAnError() {
		IllegalStateException e = assertThrows(IllegalStateException.class, () -> Script.input(dir.resolve("none")));
		assertEquals("missing input: " + dir.resolve("none"), e.getMessage());
	}
}
