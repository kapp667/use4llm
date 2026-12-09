package org.tzi.use.tla.tlc;

/** The tlc component has the process effect, so it may start a thread. */
public final class TlcThread {
	public Thread start(Runnable task) {
		Thread thread = new Thread(task);
		thread.start();
		return thread;
	}
}
