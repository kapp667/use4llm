package org.tzi.use.uml.ocl.expr.operations;

import java.util.HashMap;
import java.util.Map;

import org.tzi.use.uml.ocl.expr.EvalContext;
import org.tzi.use.uml.ocl.type.MapType;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.ocl.type.TypeFactory;
import org.tzi.use.uml.ocl.value.MapValue;
import org.tzi.use.uml.ocl.value.SetValue;
import org.tzi.use.uml.ocl.value.UndefinedValue;
import org.tzi.use.uml.ocl.value.Value;

import com.google.common.collect.Multimap;

/** Operations on {@code Map(K, V)}: get (TLA+ f[k]), keys (DOMAIN f) and put. */
public class StandardOperationsMap {
	public static void registerTypeOperations(Multimap<String, OpGeneric> opmap) {
		OpGeneric.registerOperation(new Op_map_get(), opmap);
		OpGeneric.registerOperation(new Op_map_keys(), opmap);
		OpGeneric.registerOperation(new Op_map_put(), opmap);
	}
}

/** get : Map(K, V) x K -> V, undefined for a key outside the map. */
final class Op_map_get extends OpGeneric {
	public String name() { return "get"; }
	public int kind() { return OPERATION; }
	public boolean isInfixOrPrefix() { return false; }

	public Type matches(Type params[]) {
		if (params.length == 2 && params[0] instanceof MapType
				&& params[1].conformsTo(((MapType) params[0]).keyType()))
			return ((MapType) params[0]).valueType();
		return null;
	}

	public Value eval(EvalContext ctx, Value[] args, Type resultType) {
		Value v = ((MapValue) args[0]).pairs().get(args[1]);
		return v == null ? UndefinedValue.instance : v;
	}
}

/** keys : Map(K, V) -> Set(K), the domain of the map. */
final class Op_map_keys extends OpGeneric {
	public String name() { return "keys"; }
	public int kind() { return OPERATION; }
	public boolean isInfixOrPrefix() { return false; }

	public Type matches(Type params[]) {
		if (params.length == 1 && params[0] instanceof MapType)
			return TypeFactory.mkSet(((MapType) params[0]).keyType());
		return null;
	}

	public Value eval(EvalContext ctx, Value[] args, Type resultType) {
		return new SetValue(((MapType) args[0].type()).keyType(), ((MapValue) args[0]).pairs().keySet());
	}
}

/** put : Map(K, V) x K x V -> Map(K, V), the map with key k bound to v, added or replaced. */
final class Op_map_put extends OpGeneric {
	public String name() { return "put"; }
	public int kind() { return OPERATION; }
	public boolean isInfixOrPrefix() { return false; }

	public Type matches(Type params[]) {
		if (params.length == 3 && params[0] instanceof MapType) {
			MapType m = (MapType) params[0];
			if (params[1].conformsTo(m.keyType()) && params[2].conformsTo(m.valueType()))
				return m;
		}
		return null;
	}

	public Value eval(EvalContext ctx, Value[] args, Type resultType) {
		Map<Value, Value> pairs = new HashMap<Value, Value>(((MapValue) args[0]).pairs());
		pairs.put(args[1], args[2]);
		return new MapValue((MapType) resultType, pairs);
	}
}
