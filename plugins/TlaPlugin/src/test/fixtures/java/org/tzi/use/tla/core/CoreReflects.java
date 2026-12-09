package org.tzi.use.tla.core;

/** Route 3: the core reaches any class by reflection. */
public final class CoreReflects {
	public Object call(String type) throws ReflectiveOperationException {
		return Class.forName(type).getMethod("run").invoke(null);
	}
}
