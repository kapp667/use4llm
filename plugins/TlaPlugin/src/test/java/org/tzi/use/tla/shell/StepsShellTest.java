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

/** Claims T3, T4 and L12, through the real USE shell with the plugin jar. */
class StepsShellTest {
	@Test
	void T3_aRefusedModelPrintsItsRefusalAndLeavesNoFileOfTheModel() throws IOException {
		Path cwd = Env.tempDir("t3");
		var run = UseShell.run(cwd, Optional.of(Env.model("b/probe-soil.use")), false, "tla out");
		assertFalse(run.matching("tla: OUTPUT_STATEMENT C::op_print: ").isEmpty(), run.transcript());
		try (Stream<Path> files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : Stream.<Path>empty()) {
			assertEquals(0, files.filter(p -> p.toString().endsWith(".tla") || p.toString().endsWith(".cfg")).count());
		}
	}

	@Test
	void T4_theUndefinedAssertModelFailsTheRunWithTheAssertMessageAndExitCode14() {
		String check = "tla -check -tlc " + Env.tlcJar() + " out";
		var loud = UseShell.run(Env.tempDir("t4a"), Optional.of(Env.model("b/u3a-undef.use")), false, check);
		assertFalse(loud.matching("Counter::probe: assertion").isEmpty(), loud.transcript());
		assertEquals(14, UseShell.exitCode(Env.tempDir("t4b"), Env.model("b/u3a-undef.use"), check));
	}

	@Test
	void L12_anInvariantLoadedByConstraintsLoadIsCheckedByTheGeneratedSpec() throws IOException {
		Path cwd = Env.tempDir("l12");
		Path loaded = cwd.resolve("extra.inv");
		Files.writeString(loaded, "context Counter inv loadedBound: self.n <= 3\n");
		var run = UseShell.run(cwd, Optional.of(Env.model("b/u3a-assert-holds.use")), false, "constraints -load " + loaded, "tla out");
		assertTrue(run.matching("tla: ").isEmpty(), run.transcript());
		String cfg = Files.readString(cwd.resolve("out/AssertU3a.cfg"));
		assertTrue(cfg.contains("INVARIANT loadedBound"), cfg);
	}
}
