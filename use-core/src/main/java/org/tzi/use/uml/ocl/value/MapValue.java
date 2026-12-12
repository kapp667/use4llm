package org.tzi.use.uml.ocl.value;

import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

import org.tzi.use.uml.ocl.type.MapType;
import org.tzi.use.util.collections.CollectionComparator;

/**
 * An immutable finite map, the value of a {@link MapType}. Keys are kept in the
 * order of {@link Value#compareTo}, so a map prints the same way whatever order
 * its pairs were added in. No key or value is undefined.
 */
public final class MapValue extends Value {
	private final SortedMap<Value, Value> pairs;

	public MapValue(MapType type, Map<Value, Value> pairs) {
		super(type);
		this.pairs = Collections.unmodifiableSortedMap(new TreeMap<Value, Value>(pairs));
	}

	/** The pairs of this map, sorted by key. */
	public SortedMap<Value, Value> pairs() {
		return pairs;
	}

	@Override
	public StringBuilder toString(StringBuilder sb) {
		sb.append("Map{");
		Iterator<Map.Entry<Value, Value>> it = pairs.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Value, Value> e = it.next();
			e.getKey().toString(sb);
			sb.append(" |-> ");
			e.getValue().toString(sb);
			if (it.hasNext())
				sb.append(", ");
		}
		return sb.append("}");
	}

	@Override
	public boolean equals(Object obj) {
		return obj == this || (obj instanceof MapValue && pairs.equals(((MapValue) obj).pairs));
	}

	@Override
	public int hashCode() {
		return pairs.hashCode();
	}

	@Override
	public int compareTo(Value o) {
		if (o == this)
			return 0;
		if (o instanceof UndefinedValue)
			return +1;
		if (!(o instanceof MapValue))
			return toStringWithType().compareTo(o.toStringWithType());
		MapValue other = (MapValue) o;
		int c = new CollectionComparator<Value>().compare(pairs.keySet(), other.pairs.keySet());
		if (c != 0)
			return c;
		return new CollectionComparator<Value>().compare(pairs.values(), other.pairs.values());
	}
}
