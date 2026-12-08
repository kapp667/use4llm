package org.tzi.use.parser.ocl;

import org.antlr.runtime.Token;
import org.tzi.use.parser.Context;
import org.tzi.use.parser.SemanticException;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.ocl.type.TypeFactory;

/** The type {@code Map(K, V)}. {@code Map} is no keyword, so a class may still be named Map. */
public class ASTMapType extends ASTType {
	private final Token name;
	private final ASTType keyType;
	private final ASTType valueType;

	public ASTMapType(Token name, ASTType keyType, ASTType valueType) {
		this.name = name;
		this.keyType = keyType;
		this.valueType = valueType;
	}

	public Type gen(Context ctx) throws SemanticException {
		if (!"Map".equals(name.getText()))
			throw new SemanticException(name, "Unknown type `" + name.getText()
					+ "' with two type arguments. Only Map(K, V) takes two.");
		return TypeFactory.mkMap(keyType.gen(ctx), valueType.gen(ctx));
	}
}
