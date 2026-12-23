package org.tzi.use.tla.read;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.tzi.use.uml.ocl.expr.ExpAllInstances;
import org.tzi.use.uml.ocl.expr.ExpCollectionLiteral;
import org.tzi.use.uml.ocl.expr.ExpEmptyCollection;
import org.tzi.use.uml.ocl.expr.ExpIf;
import org.tzi.use.uml.ocl.expr.ExpLet;
import org.tzi.use.uml.ocl.expr.ExpMapLiteral;
import org.tzi.use.uml.ocl.expr.ExpReject;
import org.tzi.use.uml.ocl.expr.ExpSelect;
import org.tzi.use.uml.ocl.expr.ExpTupleLiteral;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.type.CollectionType;
import org.tzi.use.uml.ocl.type.MapType;
import org.tzi.use.uml.ocl.type.TupleType;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.ocl.type.TypeFactory;

/**
 * What the static types say about an equality. USE never finds values of two kinds equal. TLA+ writes a Sequence, a Bag,
 * a Map and a Tuple as functions and every empty collection of Sets as {}, so its = can hold between two kinds.
 */
final class Kinds {
	/** The types of the expressions of the model and the types inside them. A value has the type of the expression that built it. */
	private final Set<Type> built = new HashSet<>();

	void built(Type t) {
		if (built.add(t)) {
			parts(t).forEach(this::built);
		}
	}

	/**
	 * The = of TLA+ gives the value of USE's = for every pair of values of the two expressions. USE's = is false when
	 * neither value has a type that conforms to the type of the other, whatever they hold. Its <> does not read the types.
	 */
	boolean comparable(Expression a, Expression b) {
		return alike(a.type(), b.type()) && (!deep(a.type()) || !deep(b.type())
				|| values(a).stream().allMatch(x -> values(b).stream().allMatch(y -> x.conformsTo(y) || y.conformsTo(x))));
	}

	/** The types that a value of the expression can have. The type of the expression itself hides them behind a supertype. */
	private Set<Type> values(Expression e) {
		return switch (e) {
			case ExpCollectionLiteral x -> Set.of(x.type());
			case ExpTupleLiteral x -> Set.of(x.type());
			case ExpMapLiteral x -> Set.of(x.type());
			case ExpEmptyCollection x -> Set.of(x.type());
			case ExpAllInstances x -> Set.of(x.type());
			case ExpSelect x -> values(x.getRangeExpression());
			case ExpReject x -> values(x.getRangeExpression());
			case ExpLet x -> values(x.getInExpression());
			case ExpIf x -> union(values(x.getThenExpression()), values(x.getElseExpression()));
			default -> under(e.type());
		};
	}

	/**
	 * The type, and each type under it that the model builds. asSet, powerset and product build a type from the types
	 * inside their operand, and no expression has it.
	 */
	private Set<Type> under(Type t) {
		Set<Type> out = new HashSet<>(Set.of(t));
		built.stream().filter(x -> x.conformsTo(t)).forEach(out::add);
		if (t instanceof CollectionType c) {
			under(c.elemType()).forEach(x -> collection(c, x).ifPresent(out::add));
		}
		if (t instanceof TupleType u && u.getParts().keySet().equals(Set.of("first", "second"))) {
			for (Type x : under(u.getParts().get("first").type())) {
				for (Type y : under(u.getParts().get("second").type())) {
					out.add(TypeFactory.mkTuple(new TupleType.Part[] {new TupleType.Part(0, "first", x), new TupleType.Part(1, "second", y)}));
				}
			}
		}
		return out;
	}

	private static Optional<Type> collection(CollectionType kind, Type elem) {
		return kind.isTypeOfSet() ? Optional.of(TypeFactory.mkSet(elem)) : kind.isTypeOfSequence() ? Optional.of(TypeFactory.mkSequence(elem))
				: kind.isTypeOfBag() ? Optional.of(TypeFactory.mkBag(elem)) : Optional.empty();
	}

	private static Set<Type> union(Set<Type> a, Set<Type> b) {
		Set<Type> out = new HashSet<>(a);
		out.addAll(b);
		return out;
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
