package org.tzi.use.tla.shell;

import org.tzi.use.runtime.shell.IPluginShellCmdDelegate;
import org.tzi.use.main.shell.runtime.IPluginShellCmd;

/** Route 6: a second shell command that the self-model does not declare. */
public final class ShellDebugCommand implements IPluginShellCmdDelegate {
	@Override
	public void performCommand(IPluginShellCmd cmd) {
		// nothing to do
	}
}
