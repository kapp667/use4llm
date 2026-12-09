package org.tzi.use.tla.harness;

/** The harness result. line() is the last line of the gate. */
public record Summary(int live, int pending, int failed, int survivingMutants) {
	public String line() {
		return "claims live=" + live + " pending=" + pending + " failed=" + failed + " surviving-mutants=" + survivingMutants;
	}

	public boolean ok() {
		return failed == 0 && survivingMutants == 0;
	}
}
