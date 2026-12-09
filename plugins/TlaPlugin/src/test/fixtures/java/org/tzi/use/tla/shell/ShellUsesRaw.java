package org.tzi.use.tla.shell;

import org.tzi.use.tla.store.FixturePort;

/** Depends on a nested type of a port, which the port's own row does not allow. */
public final class ShellUsesRaw {
	public Class<?> raw() {
		return FixturePort.Raw.class;
	}

	public Class<?> port() {
		return FixturePort.class;
	}
}
