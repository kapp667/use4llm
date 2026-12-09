package org.tzi.use.tla.core;

/** Route 8, claim P26: a core class that drops the result of a method of the plugin. The gate step planted-errorprone compiles it. */
public final class DropsResult {
	public void run() {
		TlaGenerator.generate(null);
	}
}
