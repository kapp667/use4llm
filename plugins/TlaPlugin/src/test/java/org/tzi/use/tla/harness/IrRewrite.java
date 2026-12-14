package org.tzi.use.tla.harness;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Rebuilds a plugin value bottom-up, applying one change to every node. A node is a record of the plugin or a list, set,
 * map or optional of nodes. The mutants of U5 use it to edit the lowered steps of a call record by the names of their
 * parts, so that they compile on a plugin that does not know those parts yet.
 */
public final class IrRewrite {
	private IrRewrite() {
	}

	public static Object rewrite(Object node, UnaryOperator<Object> change) {
		Object rebuilt;
		if (node instanceof List<?> list) {
			rebuilt = list.stream().map(x -> rewrite(x, change)).toList();
		} else if (node instanceof Set<?> set) {
			rebuilt = set.stream().map(x -> rewrite(x, change)).collect(Collectors.toCollection(LinkedHashSet::new));
		} else if (node instanceof Map<?, ?> map) {
			Map<Object, Object> copy = new LinkedHashMap<>();
			map.forEach((k, v) -> copy.put(k, rewrite(v, change)));
			rebuilt = copy;
		} else if (node instanceof Optional<?> optional) {
			rebuilt = optional.map(x -> rewrite(x, change));
		} else if (node instanceof Record record && record.getClass().getName().startsWith("org.tzi.use.tla")) {
			rebuilt = rebuild(record, change);
		} else {
			rebuilt = node;
		}
		return change.apply(rebuilt);
	}

	/** The value of a record component, found by name. */
	public static Object get(Record record, String component) {
		try {
			return record.getClass().getMethod(component).invoke(record);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(record.getClass().getSimpleName() + " has no component " + component, e);
		}
	}

	private static Record rebuild(Record record, UnaryOperator<Object> change) {
		RecordComponent[] components = record.getClass().getRecordComponents();
		Object[] values = new Object[components.length];
		Class<?>[] types = new Class<?>[components.length];
		try {
			for (int i = 0; i < components.length; i++) {
				types[i] = components[i].getType();
				components[i].getAccessor().setAccessible(true);
				values[i] = rewrite(components[i].getAccessor().invoke(record), change);
			}
			var constructor = record.getClass().getDeclaredConstructor(types);
			constructor.setAccessible(true);
			return (Record) constructor.newInstance(values);
		} catch (InvocationTargetException | IllegalAccessException | InstantiationException | NoSuchMethodException e) {
			throw new IllegalStateException(e);
		}
	}
}
