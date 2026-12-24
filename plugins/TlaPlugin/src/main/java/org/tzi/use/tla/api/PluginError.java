package org.tzi.use.tla.api;

/** The plugin broke its own contract. The entry point reports it and fails the run. */
public final class PluginError extends RuntimeException {
	private static final long serialVersionUID = 1L;

	public PluginError(String message) {
		super(message);
	}
}
