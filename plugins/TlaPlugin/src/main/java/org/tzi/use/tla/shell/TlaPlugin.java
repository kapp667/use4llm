package org.tzi.use.tla.shell;

import org.tzi.use.runtime.IPlugin;
import org.tzi.use.runtime.IPluginRuntime;

/** The plugin's entry point. USE's runtime needs a main class that implements IPlugin. The command is in TlaCommand. */
public final class TlaPlugin implements IPlugin {
	@Override
	public String getName() {
		return "TLA+ plugin";
	}

	@Override
	public void run(IPluginRuntime runtime) {
	}
}
