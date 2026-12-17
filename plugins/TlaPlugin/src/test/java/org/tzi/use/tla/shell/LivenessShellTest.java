package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/** What the `tla -check` command prints and exits with for the models of claims C1 to C7 and C10, through the real USE shell. */
class LivenessShellTest {
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";

	private static Path model(String resource) throws IOException {
		Path file = Env.tempDir("liveness").resolve("model.use");
		Files.writeString(file, Env.resource("models/" + resource));
		return file;
	}

	private static UseShell.Run run(Path model) {
		return UseShell.run(Env.tempDir("live"), Optional.of(model), false, CHECK, "exit");
	}

	private static void assertReports(String resource, String line, int status) throws IOException {
		var loud = run(model(resource));
		assertEquals(1, loud.matching("Error:").size(), loud.transcript());
		assertEquals(1, loud.matching(line).size(), loud.transcript());
		assertEquals(status, UseShell.exitCode(Env.tempDir("liveq"), model(resource), CHECK, "exit"));
	}

	@Test
	void C1_aSatisfiedAngleModelPrintsNoError() throws IOException {
		var run = run(model("s5-flip-angle-flip.use"));
		assertTrue(run.matching("Error:").isEmpty(), run.transcript());
		assertEquals(0, UseShell.exitCode(Env.tempDir("c1q"), model("s5-flip-angle-flip.use"), CHECK, "exit"));
	}

	@Test
	void C2_aViolatedAngleIsReportedWithItsName() throws IOException {
		assertReports("s5-flip-angle-noop.use", "Error: tla: PROPERTY_VIOLATED Angle_C_noop after 1 steps", 13);
	}

	@Test
	void C3_theAngleOfTickIsReportedAfterFourSteps() throws IOException {
		assertReports("s5-s5-angle.use", "Error: tla: PROPERTY_VIOLATED Angle_C_tick after 4 steps", 13);
	}

	@Test
	void C5_aDeadlockIsReportedAfterFourSteps() throws IOException {
		assertReports("s5-s5-deadlock.use", "Error: tla: DEADLOCK after 4 steps", 11);
	}

	@Test
	void C7_anEventuallyThatFailsIsReportedAfterThreeSteps() throws IOException {
		assertReports("e1-counter-three.use", "Error: tla: PROPERTY_VIOLATED Eventually_Counter_isThree after 3 steps", 13);
	}

	@Test
	void C4_withoutCheckDeadlockTheHandoverModelPrintsNoError() {
		var run = UseShell.run(Env.tempDir("c4"), Optional.of(Env.model("b/s5-s5.use")), false, CHECK, "exit");
		assertTrue(run.matching("Error:").isEmpty(), run.transcript());
	}

	@Test
	void C10_anInfinitelyOftenPropertyIsRefusedAndLeavesNoFile() throws IOException {
		Path cwd = Env.tempDir("c10");
		Path file = cwd.resolve("model.use");
		Files.writeString(file, Env.resource("models/e1-counter-three.use").replace("@tla(property=\"eventually\")", "@tla(property=\"infinitelyOften\")"));
		var run = UseShell.run(cwd, Optional.of(file), false, CHECK, "exit");
		assertFalse(run.matching("setting 'property=infinitelyOften' of ").stream().filter(l -> l.contains("UNKNOWN_MODEL_ELEMENT") && l.contains("is not lowered yet")).toList().isEmpty(), run.transcript());
		assertTrue(run.matching("PROPERTY_VIOLATED").isEmpty(), run.transcript());
		assertEquals(4, UseShell.exitCode(Env.tempDir("c10q"), file, CHECK, "exit"));
		try (Stream<Path> files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : Stream.<Path>empty()) {
			assertEquals(0, files.count());
		}
	}
}
