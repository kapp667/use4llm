package org.tzi.use.tla.read;

import java.util.List;
import java.util.stream.IntStream;
import org.tzi.use.uml.ocl.type.CollectionType;
import org.tzi.use.uml.ocl.type.MapType;
import org.tzi.use.uml.ocl.type.TupleType;
import org.tzi.use.uml.ocl.type.Type;

/**
 * What the static types say about an equality. USE never finds values of two kinds equal. TLA+ writes a Sequence, a Bag,
 * a Map and a Tuple as functions and every empty collection of Sets as {}, so its = can hold between two kinds.
 */
final class Kinds {
	private Kinds() {
	}

	/** The = of TLA+ gives the value of USE's = for every pair of values of the types. */
	static boolean comparable(Type a, Type b) {
		return alike(a, b) && (!deep(a) || !deep(b) || a.conformsTo(b) || b.conformsTo(a));
	}

	/** No value of one type is equal to a value of the other, except when both are undefined. */
	static boolean apart(Type a, Type b) {
		String x = kind(a);
		String y = kind(b);
		return !x.equals(y) && !x.isEmpty() && !y.isEmpty();
	}

	/** The = of TLA+ between two elements of these types is the one that USE uses inside a collection, which reads no element type. */
	static boolean alike(Type a, Type b) {
		// Undef and an object are model values, which TLC finds unequal to every other value.
		if (model(a) || model(b)) {
			return true;
		}
		if (a.isTypeOfOclAny() || b.isTypeOfOclAny()) {
			// TLC stops at a comparison of two basic kinds.
			return !deep(a) && !deep(b) && !(a.isTypeOfOclAny() && b.isTypeOfOclAny());
		}
		if (kind(a).isEmpty() || !kind(a).equals(kind(b))) {
			return false;
		}
		List<Type> x = parts(a);
		List<Type> y = parts(b);
		return IntStream.range(0, x.size()).allMatch(i -> alike(x.get(i), y.get(i)));
	}

	private static boolean model(Type t) {
		return t.isTypeOfVoidType() || t.isTypeOfClass();
	}

	private static boolean deep(Type t) {
		return !parts(t).isEmpty() || t.isTypeOfCollection();
	}

	/** The kind of every defined value of the type, or empty when the type does not say it. */
	private static String kind(Type t) {
		if (t.isTypeOfOclAny() || t.isTypeOfCollection()) {
			return "";
		}
		return t instanceof CollectionType ? t.getClass().getSimpleName()
				: t instanceof MapType ? "Map" : t instanceof TupleType u ? "Tuple" + new java.util.TreeSet<>(u.getParts().keySet()) : t.toString();
	}

	/** The types of the elements, of the keys and the values, or of the parts in the order of their names. */
	private static List<Type> parts(Type t) {
		return t instanceof CollectionType c ? List.of(c.elemType())
				: t instanceof MapType m ? List.of(m.keyType(), m.valueType())
				: t instanceof TupleType u ? new java.util.TreeMap<>(u.getParts()).values().stream().map(TupleType.Part::type).toList() : List.of();
	}
}
