package org.tzi.use.uml.ocl.expr;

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
        return sb.append(fName).append(atPre());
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
