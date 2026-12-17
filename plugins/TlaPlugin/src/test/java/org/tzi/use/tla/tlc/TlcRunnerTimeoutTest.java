package org.tzi.use.tla.tlc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.SpecFiles;
import org.tzi.use.tla.api.TlcRunOptions;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Specs;

/**
 * Claim T2 of spec 15: the time bound of TlcRunOptions ends a TLC run whose state space has no end, even when TLC
 * prints nothing before the bound. Needs the pinned tla2tools.jar from the system property tla.tlc.jar.
 */
class TlcRunnerTimeoutTest {
	@Test
	void T2_aSpecWithNoBoundIsRefusedAsATimeoutWithinTenSecondsOfAFiveSecondBound() {
		SpecFiles files = Specs.fromResource(Env.tempDir("t2"), "Unbounded");
		long start = System.nanoTime();
		// The runner of the parent waits for the end of TLC's output before it looks at the clock, so it never returns.
		Outcome<TlcVerdict> outcome = assertTimeoutPreemptively(Duration.ofSeconds(15),
				() -> TlcRunner.check(files, Env.tlcJar(), new TlcRunOptions(false, 5)));
		long seconds = Duration.ofNanos(System.nanoTime() - start).toSeconds();
		assertEquals(RefusalCode.TLC_TIMEOUT, Out.onlyRefusal(outcome).code());
		org.junit.jupiter.api.Assertions.assertTrue(seconds >= 5 && seconds < 10, "the bound is the option itself, not more: " + seconds + " s");
	}

	@Test
	void T2_noTlcProcessOfTheRunIsLeftAfterTheTimeout() {
		SpecFiles files = Specs.fromResource(Env.tempDir("t2-process"), "Unbounded");
		assertTimeoutPreemptively(Duration.ofSeconds(15), () -> TlcRunner.check(files, Env.tlcJar(), new TlcRunOptions(false, 5)));
		String folder = files.main().getParent().toString();
		List<String> left = ProcessHandle.allProcesses().map(p -> p.info().commandLine().orElse("")).filter(c -> c.contains(folder))
				.collect(Collectors.toList());
		assertEquals(List.of(), left, "TLC processes that still read " + folder);
	}
}
