package org.tzi.use.tla.shell;

import java.nio.file.Path;
import java.util.List;
import org.tzi.use.tla.api.InternalError;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.util.Log;

/** The one module that writes to the console. Every refusal goes through Log.error, so a -q run exits 2. */
final class Reporter {
	private Reporter() {
	}

	static void refusals(List<Refusal> refusals) {
		for (Refusal r : refusals) {
			Log.error("tla: " + r.code() + " " + r.site().element() + ": " + r.message());
		}
	}

	static void internal(String stage, InternalError error) {
		Log.error("tla: INTERNAL_ERROR " + stage + ": " + error.getMessage());
	}

	static void deleted(List<Path> files) {
		for (Path file : files) {
			System.out.println("tla: deleted " + file);
		}
	}
}
