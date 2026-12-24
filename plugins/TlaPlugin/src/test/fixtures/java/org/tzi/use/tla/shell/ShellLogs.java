package org.tzi.use.tla.shell;

import org.tzi.use.util.Log;

/** A shell class other than the owner of the console effect writes to the log. */
public final class ShellLogs {
	public void log() {
		Log.error("x");
	}
}
