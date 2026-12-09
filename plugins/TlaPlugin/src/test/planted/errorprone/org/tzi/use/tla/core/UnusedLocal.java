package org.tzi.use.tla.core;

/** Claim P31: a core class that keeps a result in a local variable and never reads it. The gate step planted-errorprone compiles it. */
public final class UnusedLocal {
	public void run() {
		var x = TlaGenerator.generate(null);
	}
}
