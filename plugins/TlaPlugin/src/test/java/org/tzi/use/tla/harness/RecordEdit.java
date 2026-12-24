package org.tzi.use.tla.harness;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.util.function.UnaryOperator;

/**
 * Rebuilds a record with one component changed, found by name. The mutations of U4 use it so that they name the plan's
 * parts and not the plan's constructor.
 */
public final class RecordEdit {
	private RecordEdit() {
	}

	public static <R extends Record> R with(R record, String component, UnaryOperator<Object> change) {
		RecordComponent[] components = record.getClass().getRecordComponents();
		Object[] values = new Object[components.length];
		Class<?>[] types = new Class<?>[components.length];
		boolean found = false;
		try {
			for (int i = 0; i < components.length; i++) {
				types[i] = components[i].getType();
				values[i] = components[i].getAccessor().invoke(record);
				if (components[i].getName().equals(component)) {
					values[i] = change.apply(values[i]);
					found = true;
				}
			}
			if (!found) {
				throw new IllegalStateException(record.getClass().getSimpleName() + " has no component " + component);
			}
			@SuppressWarnings("unchecked")
			R rebuilt = (R) record.getClass().getDeclaredConstructor(types).newInstance(values);
			return rebuilt;
		} catch (InvocationTargetException | IllegalAccessException | InstantiationException | NoSuchMethodException e) {
			throw new IllegalStateException(e);
		}
	}
}
