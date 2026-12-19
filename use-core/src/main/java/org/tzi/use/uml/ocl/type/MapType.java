package org.tzi.use.uml.ocl.type;

import java.util.HashSet;
import java.util.Set;

/**
 * The type {@code Map(K, V)} of finite maps from keys of type K to values of type V,
 * the counterpart of a TLA+ function. It conforms covariantly, like the collection types.
 */
public final class MapType extends TypeImpl {
	private final Type keyType;
	private final Type valueType;

	MapType(Type keyType, Type valueType) {
		this.keyType = keyType;
		this.valueType = valueType;
	}

	public Type keyType() {
		return keyType;
	}

	public Type valueType() {
		return valueType;
	}

	@Override
	public boolean isKindOfOclAny(VoidHandling h) {
		return true;
	}

	@Override
	public boolean conformsTo(Type other) {
		if (other.isTypeOfOclAny())
			return true;
		if (!(other instanceof MapType))
			return false;
		MapType m = (MapType) other;
		return keyType.conformsTo(m.keyType) && valueType.conformsTo(m.valueType);
	}

	@Override
	public Type getLeastCommonSupertype(Type other) {
		if (other.isTypeOfVoidType())
			return this;
		if (!(other instanceof MapType))
			return TypeFactory.mkOclAny();
		MapType m = (MapType) other;
		Type k = keyType.getLeastCommonSupertype(m.keyType);
		Type v = valueType.getLeastCommonSupertype(m.valueType);
		if (k == null || v == null)
			return TypeFactory.mkOclAny();
		return TypeFactory.mkMap(k, v);
	}

	@Override
	public Set<Type> allSupertypes() {
		Set<Type> res = new HashSet<Type>();
		for (Type k : keyType.allSupertypes())
			for (Type v : valueType.allSupertypes())
				res.add(TypeFactory.mkMap(k, v));
		res.add(TypeFactory.mkOclAny());
		return res;
	}

	@Override
	public StringBuilder toString(StringBuilder sb) {
		sb.append("Map(");
		keyType.toString(sb);
		sb.append(", ");
		valueType.toString(sb);
		return sb.append(")");
	}

	@Override
	public boolean equals(Object obj) {
		if (obj == this)
			return true;
		if (!(obj instanceof MapType))
			return false;
		MapType m = (MapType) obj;
		return keyType.equals(m.keyType) && valueType.equals(m.valueType);
	}

	@Override
	public int hashCode() {
		return 31 * keyType.hashCode() + valueType.hashCode() + 7;
	}
}
