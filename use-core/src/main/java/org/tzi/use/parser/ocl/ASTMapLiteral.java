package org.tzi.use.parser.ocl;

import java.util.List;
import java.util.Set;

import org.antlr.runtime.Token;
import org.tzi.use.parser.Context;
import org.tzi.use.parser.SemanticException;
import org.tzi.use.uml.ocl.expr.ExpMapLiteral;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.ocl.type.TypeFactory;

/** A map literal {@code Map{k1 |-> v1, ...}} with at least one pair. */
public class ASTMapLiteral extends ASTExpression {
	private final Token name;
	private final List<ASTExpression> keys;
	private final List<ASTExpression> values;

	public ASTMapLiteral(Token name, List<ASTExpression> keys, List<ASTExpression> values) {
		this.name = name;
		this.keys = keys;
		this.values = values;
	}

	public Expression gen(Context ctx) throws SemanticException {
		if (!"Map".equals(name.getText()))
			throw new SemanticException(name, "Unknown literal `" + name.getText()
					+ "{...}'. Only Map{k |-> v, ...} is a literal of this form.");
		int n = keys.size();
		Expression[] k = new Expression[n];
		Expression[] v = new Expression[n];
		Type kt = null;
		Type vt = null;
		for (int i = 0; i < n; i++) {
			k[i] = keys.get(i).gen(ctx);
			v[i] = values.get(i).gen(ctx);
			kt = kt == null ? k[i].type() : kt.getLeastCommonSupertype(k[i].type());
			vt = vt == null ? v[i].type() : vt.getLeastCommonSupertype(v[i].type());
			if (kt == null || vt == null)
				throw new SemanticException(name, "The keys or the values of this map literal have no common type.");
		}
		return new ExpMapLiteral(TypeFactory.mkMap(kt, vt), k, v);
	}

	@Override
	public void getFreeVariables(Set<String> freeVars) {
		for (ASTExpression e : keys)
			e.getFreeVariables(freeVars);
		for (ASTExpression e : values)
			e.getFreeVariables(freeVars);
	}
}
