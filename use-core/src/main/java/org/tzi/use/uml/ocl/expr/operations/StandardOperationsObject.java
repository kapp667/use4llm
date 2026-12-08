package org.tzi.use.uml.ocl.expr.operations;

import org.tzi.use.uml.ocl.expr.EvalContext;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.ocl.type.TypeFactory;
import org.tzi.use.uml.ocl.value.BooleanValue;
import org.tzi.use.uml.ocl.value.ObjectValue;
import org.tzi.use.uml.ocl.value.StringValue;
import org.tzi.use.uml.ocl.value.UndefinedValue;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.MObject;
import org.tzi.use.uml.sys.MObjectState;

import com.google.common.collect.Multimap;

public class StandardOperationsObject {
	public static void registerTypeOperations(Multimap<String, OpGeneric> opmap) {
		OpGeneric.registerOperation(new Op_oclIsNew(), opmap);
		OpGeneric.registerOperation(new Op_oclIsEnabled(), opmap);
		OpGeneric.registerOperation(new Op_useToId(), opmap);
	}
}

// --------------------------------------------------------
//
// Generic operations on all object types.
//
// --------------------------------------------------------

/* oclIsEnabled : T -> Boolean, for a process object: TLA+'s ENABLED of its process action */
final class Op_oclIsEnabled extends OpGeneric {
	public String name() {
		return "oclIsEnabled";
	}

	public int kind() {
		return OPERATION;
	}

	public boolean isInfixOrPrefix() {
		return false;
	}

	public Type matches(Type params[]) {
		if (params.length == 1 && params[0].isTypeOfClass()
				&& org.tzi.use.uml.sys.MSystem.processOperation((org.tzi.use.uml.mm.MClass) params[0]) != null)
			return TypeFactory.mkBoolean();
		else
			return null;
	}

	public Value eval(EvalContext ctx, Value[] args, Type resultType) {
		if (args[0].isUndefined())
			return UndefinedValue.instance;
		org.tzi.use.uml.sys.MSystem system = ctx.postState().system();
		if (ctx.postState() != system.state())
			throw new org.tzi.use.uml.ocl.expr.MultiplicityViolationException(
					"oclIsEnabled() is evaluated only on the current state of the system.");
		return BooleanValue.get(system.isEnabled(((ObjectValue) args[0]).value()));
	}
}

/* oclIsNew : T -> Boolean */
final class Op_oclIsNew extends OpGeneric {
	public String name() {
		return "oclIsNew";
	}

	public int kind() {
		return OPERATION;
	}

	public boolean isInfixOrPrefix() {
		return false;
	}

	public Type matches(Type params[]) {
		if (params.length == 1 && params[0].isTypeOfClass())
			return TypeFactory.mkBoolean();
		else
			return null;
	}

	public Value eval(EvalContext ctx, Value[] args, Type resultType) {
		Value res;
		if (args[0].isUndefined())
			res = UndefinedValue.instance;
		else {
			// get object
			ObjectValue objVal = (ObjectValue) args[0];
			MObject obj = objVal.value();
			MObjectState objPreState = obj.state(ctx.preState());
			res = BooleanValue.get(objPreState == null);
		}
		return res;
	}
}

/* useToId : T -> String */
final class Op_useToId extends OpGeneric {
	public String name() {
		return "useToId";
	}

	public int kind() {
		return OPERATION;
	}

	public boolean isInfixOrPrefix() {
		return false;
	}

	public Type matches(Type params[]) {
		if (params.length == 1 && params[0].isTypeOfClass())
			return TypeFactory.mkString();
		else
			return null;
	}

	public Value eval(EvalContext ctx, Value[] args, Type resultType) {
		Value res;
		if (args[0].isUndefined())
			res = UndefinedValue.instance;
		else {
			// get object
			ObjectValue objVal = (ObjectValue) args[0];
			MObject obj = objVal.value();
			res = new StringValue(obj.name());
		}
		return res;
	}
}
