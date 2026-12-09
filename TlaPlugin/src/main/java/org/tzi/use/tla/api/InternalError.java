package org.tzi.use.tla.api;

/**
 * The plugin broke its own contract. The entry point reports it and fails the run. The name is the one the shape and
 * the tests fix, so the clash with java.lang.InternalError is accepted: no code in this package reads the java.lang one.
 */
@SuppressWarnings("JavaLangClash")
public final class InternalError extends RuntimeException {
	private static final long serialVersionUID = 1L;

	public InternalError(String message) {
		super(message);
	}
}
