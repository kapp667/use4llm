import os
B='$SCRATCH/u2/work/use/'
J=B+'use-core/src/main/java/org/tzi/use/'
def edit(path, pairs):
    s=open(path,newline='').read()
    nl='\r\n' if '\r\n' in s else '\n'
    for old,new in pairs:
        old=old.replace('\n',nl); new=new.replace('\n',nl)
        assert old in s, (path, old)
        s=s.replace(old,new,1)
    open(path,'w',newline='').write(s)

# ASTModel: collect declarations, generate them
edit(J+'parser/use/ASTModel.java', [
("import java.io.IOException;\n",
 "import org.tzi.use.parser.ocl.ASTExpression;\nimport org.tzi.use.parser.ocl.ASTType;\nimport org.tzi.use.uml.ocl.expr.Expression;\nimport org.tzi.use.uml.ocl.type.CollectionType;\nimport org.tzi.use.uml.ocl.type.Type;\n\nimport java.io.IOException;\n"),
("    public void addEnumTypeDef(ASTEnumTypeDefinition etd) {",
 """    private record ConstantDecl(Token name, ASTType type) {}
    private record AssumptionDecl(Token name, ASTExpression expr) {}
    private final List<ConstantDecl> fConstants = new ArrayList<>();
    private final List<AssumptionDecl> fAssumptions = new ArrayList<>();

    public void addConstant(Token name, ASTType type) {
        fConstants.add(new ConstantDecl(name, type));
    }

    public void addAssumption(Token name, ASTExpression expr) {
        fAssumptions.add(new AssumptionDecl(name, expr));
    }

    private static boolean isConstantType(Type t) {
        if (t.isTypeOfSet()) {
            t = ((CollectionType) t).elemType();
        }
        return t.isTypeOfInteger() || t.isTypeOfBoolean() || t.isTypeOfString();
    }

    private void genConstants(Context ctx, MModel model) {
        for (ConstantDecl c : fConstants) {
            String name = c.name().getText();
            try {
                Type t = c.type().gen(ctx);
                if (!isConstantType(t)) {
                    throw new SemanticException(c.name(), "Constant `" + name + "' has type `" + t
                            + "'. A constant has type Integer, Boolean, String, or a Set of one of them.");
                }
                if (model.constantType(name) != null) {
                    throw new SemanticException(c.name(), "Constant `" + name + "' is already declared.");
                }
                model.addConstant(name, t);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            }
        }
    }

    private void genAssumptions(Context ctx, MModel model) {
        for (ConstantDecl c : fConstants) {
            String name = c.name().getText();
            for (MClass cls : model.classes()) {
                if (cls.attribute(name, true) != null || cls.navigableEnd(name) != null) {
                    ctx.reportError(c.name(), "Constant `" + name + "' has the name of an attribute or role of class `"
                            + cls.name() + "'.");
                }
            }
        }
        for (AssumptionDecl a : fAssumptions) {
            String name = a.name().getText();
            try {
                Expression e = a.expr().gen(ctx);
                if (!e.type().isTypeOfBoolean()) {
                    throw new SemanticException(a.name(), "Assumption `" + name + "' has type `" + e.type()
                            + "'. An assumption must be of type Boolean.");
                }
                if (!model.addAssumption(name, e)) {
                    throw new SemanticException(a.name(), "Assumption `" + name + "' is already declared.");
                }
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            }
        }
    }

    public void addEnumTypeDef(ASTEnumTypeDefinition etd) {"""),
("        // (1b) add empty data types to model\n",
 "        // (1a') add model constants. Their types are built-in types.\n        genConstants(ctx, model);\n\n        // (1b) add empty data types to model\n"),
("        // (5b) generate pre-/postconditions.\n",
 "        // (5a') check constant names and generate assumptions\n        genAssumptions(ctx, model);\n\n        // (5b) generate pre-/postconditions.\n"),
])

# MModel: constant types and assumptions
edit(J+'uml/mm/MModel.java', [
("	private final Map<String, EnumType> fEnumTypes;\n",
 """	private final Map<String, EnumType> fEnumTypes;

	/** Model constants (name to type), in declaration order. */
	private final Map<String, org.tzi.use.uml.ocl.type.Type> fConstants = new LinkedHashMap<>();

	/** Assumptions over the constants (name to Boolean expression), in declaration order. */
	private final Map<String, org.tzi.use.uml.ocl.expr.Expression> fAssumptions = new LinkedHashMap<>();

	public void addConstant(String name, org.tzi.use.uml.ocl.type.Type type) {
		fConstants.put(name, type);
	}

	/** @return the type of constant <code>name</code>, or <code>null</code> if there is none. */
	public org.tzi.use.uml.ocl.type.Type constantType(String name) {
		return fConstants.get(name);
	}

	public Map<String, org.tzi.use.uml.ocl.type.Type> constants() {
		return Collections.unmodifiableMap(fConstants);
	}

	/** @return <code>false</code> if an assumption of this name exists. */
	public boolean addAssumption(String name, org.tzi.use.uml.ocl.expr.Expression expr) {
		return fAssumptions.putIfAbsent(name, expr) == null;
	}

	public Map<String, org.tzi.use.uml.ocl.expr.Expression> assumptions() {
		return Collections.unmodifiableMap(fAssumptions);
	}
"""),
])

# ExpConstant
open(J+'uml/ocl/expr/ExpConstant.java','w').write('''package org.tzi.use.uml.ocl.expr;

import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.ocl.value.Value;

/**
 * A read of a model constant (TLA+ <code>CONSTANT</code>). Its value is the
 * one given to the system by the shell command <code>constants</code>.
 */
public final class ExpConstant extends Expression {
    private final String fName;

    public ExpConstant(String name, Type t) {
        super(t);
        fName = name;
    }

    public String getName() {
        return fName;
    }

    @Override
    public Value eval(EvalContext ctx) {
        ctx.enter(this);
        Value res = ctx.postState().system().constantValue(fName);
        if (res == null) {
            throw new RuntimeException("Constant `" + fName
                    + "' has no value. Give the values of all constants with the command `constants'.");
        }
        ctx.exit(this, res);
        return res;
    }

    @Override
    public StringBuilder toString(StringBuilder sb) {
        return sb.append(fName);
    }

    @Override
    public String name() {
        return "constant";
    }

    @Override
    public void processWithVisitor(ExpressionVisitor visitor) {
        visitor.visitConstant(this);
    }

    @Override
    protected boolean childExpressionRequiresPreState() {
        return false;
    }
}
''')

edit(J+'uml/ocl/expr/ExpressionVisitor.java', [
("	void visitVariable (ExpVariable exp);",
 "	void visitVariable (ExpVariable exp);\n\n	default void visitConstant (ExpConstant exp) {\n		throw new UnsupportedOperationException(\"Model constant `\" + exp.getName() + \"' is not supported here.\");\n	}"),
])
edit(J+'uml/ocl/expr/ExpressionPrintVisitor.java', [
("	public void visitVariable(ExpVariable exp) {",
 "	public void visitConstant(ExpConstant exp) {\n		writer.write(exp.getName());\n	}\n\n	@Override\n	public void visitVariable(ExpVariable exp) {"),
])
edit(J+'analysis/coverage/AbstractCoverageVisitor.java', [
("	public void visitVariable(ExpVariable exp) {",
 "	public void visitConstant(org.tzi.use.uml.ocl.expr.ExpConstant exp) {\n	}\n\n	@Override\n	public void visitVariable(ExpVariable exp) {"),
])

# Name resolution: variable, then constant, then implicit self
edit(J+'parser/ocl/ASTOperationExpression.java', [
("""                if (type != null )
                    res = new ExpVariable(opname, type);
            }
""","""                if (type != null )
                    res = new ExpVariable(opname, type);
                // (7a) check for model constant
                if (res == null && fModelQualifier == null && ctx.model() != null) {
                    Type ct = ctx.model().constantType(opname);
                    if (ct != null)
                        res = new ExpConstant(opname, ct);
                }
            }
"""),
])

# MSystem: values
edit(J+'uml/sys/MSystem.java', [
("	public void reset() {\n		init();\n	}\n",
 """	public void reset() {
		init();
		fConstantValues.clear();
	}

	/** Values of the model constants. Empty until {@link #setConstantValues(Map)} succeeds. */
	private final Map<String, Value> fConstantValues = new HashMap<>();

	/** @return the value of constant <code>name</code>, or <code>null</code> if it has none. */
	public Value constantValue(String name) {
		return fConstantValues.get(name);
	}

	/**
	 * Gives every model constant its value, once, in the empty state, and
	 * checks the assumptions. On any error no value is kept.
	 */
	public void setConstantValues(Map<String, Value> values) throws MSystemException {
		Map<String, Type> decl = fModel.constants();
		if (decl.isEmpty())
			throw new MSystemException("The model declares no constants.");
		if (!fConstantValues.isEmpty())
			throw new MSystemException("The constants already have values. Use `reset' to give new values.");
		if (!state().allObjects().isEmpty() || !state().allLinks().isEmpty())
			throw new MSystemException("Constants can only be given values in the empty state.");
		for (String name : values.keySet()) {
			if (!decl.containsKey(name))
				throw new MSystemException("`" + name + "' is not a constant of the model.");
		}
		for (Map.Entry<String, Type> c : decl.entrySet()) {
			Value v = values.get(c.getKey());
			if (v == null)
				throw new MSystemException("No value for constant `" + c.getKey() + "'.");
			if (v.isUndefined())
				throw new MSystemException("The value of constant `" + c.getKey() + "' is undefined.");
			if (!v.type().conformsTo(c.getValue()))
				throw new MSystemException("The value of constant `" + c.getKey() + "' has type `" + v.type()
						+ "', expected `" + c.getValue() + "'.");
		}
		fConstantValues.putAll(values);
		for (Map.Entry<String, org.tzi.use.uml.ocl.expr.Expression> a : fModel.assumptions().entrySet()) {
			Value r;
			try {
				r = new Evaluator().eval(a.getValue(), state(), new VarBindings());
			} catch (RuntimeException ex) {
				fConstantValues.clear();
				throw new MSystemException("Assumption `" + a.getKey() + "' cannot be evaluated: " + ex.getMessage());
			}
			if (!(r instanceof BooleanValue b && b.isTrue())) {
				fConstantValues.clear();
				throw new MSystemException("Assumption `" + a.getKey() + "' is "
						+ (r.isUndefined() ? "undefined" : "false") + ": " + a.getValue());
			}
		}
	}
"""),
])

# info model prints constants and assumptions
edit(J+'uml/mm/MMPrintVisitor.java', [
("""        for (EnumType t : enumTypes) {
        	visitEnum(t);
        }
        println();
""","""        for (EnumType t : enumTypes) {
        	visitEnum(t);
        }
        println();

        // print model constants and assumptions
        if (!e.constants().isEmpty()) {
            indent();
            println(keyword("constants"));
            incIndent();
            for (Map.Entry<String, org.tzi.use.uml.ocl.type.Type> c : e.constants().entrySet()) {
                indent();
                println(id(c.getKey()) + ws() + other(":") + ws() + other(c.getValue().toString()));
            }
            decIndent();
            println();
        }
        for (Map.Entry<String, Expression> a : e.assumptions().entrySet()) {
            indent();
            println(keyword("assume") + ws() + id(a.getKey()) + ws() + other(":"));
            incIndent();
            indent();
            a.getValue().processWithVisitor(createExpressionVisitor());
            decIndent();
            println();
            println();
        }
"""),
])

# Shell command `constants N = 3, K = Set{1, 2}`
SH=B+'use-gui/src/main/java/org/tzi/use/main/shell/Shell.java'
edit(SH, [
("		} else if (line.equals(\"check\") || line.startsWith(\"check \")) {",
 "		} else if (line.startsWith(\"constants \")) {\n			cmdConstants(line.substring(10).trim());\n		} else if (line.equals(\"check\") || line.startsWith(\"check \")) {"),
("	private void cmdQuery(String line, boolean verboseEval)",
 """	/**
	 * Gives the model constants their values: <code>constants N = 3, K = Set{1, 2}</code>.
	 */
	private void cmdConstants(String line) throws NoSystemException {
		MSystem system = system();
		Expression expr = OCLCompiler.compileExpression(system.model(), system.state(),
				new ByteArrayInputStream(("Tuple{" + line + "}").getBytes()), "<input>",
				new PrintWriter(System.err, true), new org.tzi.use.uml.ocl.value.VarBindings());
		if (expr == null) {
			return;
		}
		try {
			org.tzi.use.uml.ocl.value.TupleValue tv = (org.tzi.use.uml.ocl.value.TupleValue)
					new Evaluator().eval(expr, system.state(), new org.tzi.use.uml.ocl.value.VarBindings());
			java.util.Map<String, Value> values = new java.util.HashMap<>();
			for (String name : ((org.tzi.use.uml.ocl.type.TupleType) expr.type()).getParts().keySet()) {
				values.put(name, tv.getElementValue(name));
			}
			system.setConstantValues(values);
		} catch (MSystemException | RuntimeException e) {
			Log.error("Error: " + e.getMessage());
		}
	}

	private void cmdQuery(String line, boolean verboseEval)"""),
])
print("ok")
