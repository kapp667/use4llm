package org.tzi.use.uml.ocl.expr;

import java.util.LinkedHashMap;
import java.util.Map;

import org.tzi.use.uml.ocl.type.MapType;
import org.tzi.use.uml.ocl.value.MapValue;
import org.tzi.use.uml.ocl.value.UndefinedValue;
import org.tzi.use.uml.ocl.value.Value;

/**
 * A map literal {@code Map{k1 |-> v1, ..., kn |-> vn}}. It means
 * {@code Map{k1 |-> v1}->put(k2, v2)...->put(kn, vn)}: a repeated key keeps its last
 * value, and an undefined key or value makes the whole map undefined.
 */
public final class ExpMapLiteral extends Expression {
	private final Expression[] keys;
	private final Expression[] values;

	public ExpMapLiteral(MapType type, Expression[] keys, Expression[] values) {
		super(type);
		this.keys = keys;
		this.values = values;
	}

	public Expression[] getKeys() {
		return keys;
	}

	public Expression[] getValues() {
		return values;
	}

	@Override
	public Value eval(EvalContext ctx) {
		ctx.enter(this);
		Map<Value, Value> pairs = new LinkedHashMap<Value, Value>();
		Value res = null;
		for (int i = 0; i < keys.length && res == null; i++) {
			Value k = keys[i].eval(ctx);
			Value v = values[i].eval(ctx);
			if (k.isUndefined() || v.isUndefined())
				res = UndefinedValue.instance;
			else
				pairs.put(k, v);
		}
		if (res == null)
			res = new MapValue((MapType) type(), pairs);
		ctx.exit(this, res);
		return res;
	}

	@Override
	public StringBuilder toString(StringBuilder sb) {
		sb.append("Map{");
		for (int i = 0; i < keys.length; i++) {
			if (i > 0)
				sb.append(", ");
			keys[i].toString(sb);
			sb.append(" |-> ");
			values[i].toString(sb);
		}
		return sb.append("}");
	}

	@Override
	public void processWithVisitor(ExpressionVisitor visitor) {
		visitor.visitMapLiteral(this);
	}

	@Override
	protected boolean childExpressionRequiresPreState() {
		for (int i = 0; i < keys.length; i++)
			if (keys[i].requiresPreState() || values[i].requiresPreState())
				return true;
		return false;
	}
}
