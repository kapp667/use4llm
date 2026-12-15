package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.ocl.expr.ExpAllInstances;
import org.tzi.use.uml.ocl.expr.ExpAny;
import org.tzi.use.uml.ocl.expr.ExpAttrOp;
import org.tzi.use.uml.ocl.expr.ExpBagLiteral;
import org.tzi.use.uml.ocl.expr.ExpCollectionLiteral;
import org.tzi.use.uml.ocl.expr.ExpConstBoolean;
import org.tzi.use.uml.ocl.expr.ExpConstInteger;
import org.tzi.use.uml.ocl.expr.ExpConstString;
import org.tzi.use.uml.ocl.expr.ExpConstant;
import org.tzi.use.uml.ocl.expr.ExpEmptyCollection;
import org.tzi.use.uml.ocl.expr.ExpExists;
import org.tzi.use.uml.ocl.expr.ExpForAll;
import org.tzi.use.uml.ocl.expr.ExpQuery;
import org.tzi.use.uml.ocl.expr.ExpSequenceLiteral;
import org.tzi.use.uml.ocl.expr.ExpSetLiteral;
import org.tzi.use.uml.ocl.expr.ExpStdOp;
import org.tzi.use.uml.ocl.expr.ExpUndefined;
import org.tzi.use.uml.ocl.expr.ExpVariable;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.sys.MSystem;

/**
 * Lowers an OCL expression into the intermediate model. The U3 rows of the standard operations are the cases of
 * {@link #stdOp}: each row has its claim in the spec, and every other operation is refused with UNKNOWN_OPERATION.
 */
final class ExprLowering {
	private final Refusals refusals;
	private final String element;

	ExprLowering(Refusals refusals, String element) {
		this.refusals = refusals;
		this.element = element;
	}

	/** The lowered expression, or empty after a refusal. */
	Optional<Ir.Expr> lower(Expression e) {
		return switch (e) {
			case ExpConstInteger i -> Optional.of(new Ir.IntLit(i.value()));
			case ExpConstBoolean b -> Optional.of(new Ir.BoolLit(b.value()));
			case ExpConstString s -> Optional.of(new Ir.StrLit(s.value()));
			case ExpUndefined u -> Optional.of(new Ir.UndefLit());
			case ExpVariable v -> Optional.of(new Ir.VarRead(v.getVarname()));
			case ExpConstant c -> Optional.of(new Ir.ConstRef(c.getName()));
			case ExpAttrOp a -> attr(a);
			case ExpSetLiteral s -> literal(s, true);
			case ExpSequenceLiteral s -> literal(s, false);
			case ExpEmptyCollection c -> Optional.of(c.type().isTypeOfSequence() ? new Ir.SeqLit(List.of()) : new Ir.SetLit(List.of()));
			case ExpStdOp s -> stdOp(s);
			case ExpForAll f -> forAll(f);
			case ExpExists x -> exists(x);
			case ExpAny a -> any(a);
			default -> {
				refusals.refuse(RefusalCode.UNKNOWN_EXPRESSION, element, "expression " + e.getClass().getSimpleName());
				yield Optional.empty();
			}
		};
	}

	private Optional<Ir.Expr> attr(ExpAttrOp a) {
		MAttribute attr = a.attr();
		return lower(a.objExp()).map(r -> new Ir.AttrRead(r, new Ir.AttrRef(new ClassRef(attr.owner().name()), attr.name())));
	}

	private Optional<Ir.Expr> literal(ExpCollectionLiteral lit, boolean set) {
		List<Ir.Expr> elements = new ArrayList<>();
		for (Expression x : lit.getElemExpr()) {
			Optional<Ir.Expr> one = lower(x);
			if (one.isEmpty()) {
				return Optional.empty();
			}
			elements.add(one.get());
		}
		return Optional.of(set ? new Ir.SetLit(elements) : new Ir.SeqLit(elements));
	}

	private Optional<Ir.Expr> forAll(ExpForAll f) {
		if (f.getVariableDeclarations().size() != 1 || !f.getRangeExpression().type().isTypeOfSet()) {
			refusals.refuse(RefusalCode.UNKNOWN_EXPRESSION, element, "expression forAll over more than one variable or a non-Set range");
			return Optional.empty();
		}
		Optional<Ir.Expr> range = lower(f.getRangeExpression());
		Optional<Ir.Expr> body = lower(f.getQueryExpression());
		if (range.isEmpty() || body.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new Ir.Quant(Ir.QuantKind.FORALL, new Ir.LocalRef(f.getVariableDeclarations().varDecl(0).name()),
				range.get(), body.get()));
	}

	private Optional<Ir.Expr> exists(ExpExists x) {
		if (x.getVariableDeclarations().size() != 1 || !x.getRangeExpression().type().isTypeOfSet()) {
			refusals.refuse(RefusalCode.UNKNOWN_EXPRESSION, element, "expression exists over more than one variable or a non-Set range");
			return Optional.empty();
		}
		Optional<Ir.Expr> range = lower(x.getRangeExpression());
		Optional<Ir.Expr> body = lower(x.getQueryExpression());
		if (range.isEmpty() || body.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new Ir.Quant(Ir.QuantKind.EXISTS, new Ir.LocalRef(x.getVariableDeclarations().varDecl(0).name()),
				range.get(), body.get()));
	}

	/** any over a Set, a Bag literal or an undefined Bag. A Bag literal lowers to the set of its elements: any reads no count. */
	private Optional<Ir.Expr> any(ExpAny a) {
		Expression range = a.getRangeExpression();
		Optional<Ir.Expr> source;
		if (range instanceof ExpBagLiteral bag) {
			source = literal(bag, true);
		} else if (range.type().isTypeOfSet() || (range instanceof ExpUndefined && range.type().isTypeOfBag())) {
			source = lower(range);
		} else {
			refusals.refuse(RefusalCode.UNKNOWN_EXPRESSION, element, "expression any over " + range.type() + " that is not a Set or a Bag literal");
			return Optional.empty();
		}
		Optional<Ir.Expr> body = lower(a.getQueryExpression());
		if (source.isEmpty() || body.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new Ir.AnyOf(new Ir.LocalRef(a.getVariableDeclarations().varDecl(0).name()), source.get(), body.get(),
				element + ": " + a + " has several matches"));
	}

	/**
	 * The formula of an invariant body. oclIsEnabled() on a variable lowers to EnabledOf under and, or, not, implies, and
	 * exists or forAll over allInstances(). A part without oclIsEnabled() lowers to Holds, so an invariant without it
	 * keeps its text. oclIsEnabled() anywhere else reaches lower() and is refused there.
	 */
	Optional<Ir.Formula> formula(Expression e) {
		if (e instanceof ExpStdOp s && s.args().length == 1 && s.opname().equals("oclIsEnabled")) {
			if (!(s.args()[0] instanceof ExpVariable v)) {
				refusals.refuse(RefusalCode.UNKNOWN_EXPRESSION, element, "expression oclIsEnabled() on a receiver that is not a variable");
				return Optional.empty();
			}
			MOperation op = MSystem.processOperation((MClass) v.type());
			return Optional.of(new Ir.EnabledOf(new Ir.VarRead(v.getVarname()), new OpRef(new ClassRef(op.cls().name()), op.name())));
		}
		if (e instanceof ExpStdOp s && s.args().length == 1 && s.opname().equals("not")) {
			return formula(s.args()[0]).map(f -> f instanceof Ir.Holds h ? new Ir.Holds(new Ir.BoolOp(Ir.BoolKind.NOT, List.of(h.expr()))) : new Ir.Not(f));
		}
		if (e instanceof ExpStdOp s && s.args().length == 2 && (s.opname().equals("and") || s.opname().equals("or") || s.opname().equals("implies"))) {
			// As lower(): the second operand is not lowered after the first is refused.
			Optional<Ir.Formula> a = formula(s.args()[0]);
			if (a.isEmpty()) {
				return Optional.empty();
			}
			Optional<Ir.Formula> b = formula(s.args()[1]);
			if (b.isEmpty()) {
				return Optional.empty();
			}
			Ir.BoolKind kind = switch (s.opname()) {
				case "and" -> Ir.BoolKind.AND;
				case "or" -> Ir.BoolKind.OR;
				default -> Ir.BoolKind.IMPLIES;
			};
			if (a.get() instanceof Ir.Holds ha && b.get() instanceof Ir.Holds hb) {
				return Optional.of(new Ir.Holds(new Ir.BoolOp(kind, List.of(ha.expr(), hb.expr()))));
			}
			return Optional.of(switch (kind) {
				case AND -> new Ir.And(a.get(), b.get());
				case OR -> new Ir.Or(a.get(), b.get());
				default -> new Ir.Implies(a.get(), b.get());
			});
		}
		if (e instanceof ExpQuery q && (q instanceof ExpExists || q instanceof ExpForAll) && q.getVariableDeclarations().size() == 1
				&& q.getRangeExpression() instanceof ExpAllInstances all) {
			Ir.LocalRef v = new Ir.LocalRef(q.getVariableDeclarations().varDecl(0).name());
			ClassRef cls = new ClassRef(all.getSourceType().name());
			// A range over allInstances() without oclIsEnabled() in the body stays an Expr, refused as before.
			return formula(q.getQueryExpression()).flatMap(f -> f instanceof Ir.Holds ? lower(e).map(Ir.Holds::new)
					: Optional.of(q instanceof ExpExists ? new Ir.ExistsObj(v, cls, f) : new Ir.ForAllObj(v, cls, f)));
		}
		return lower(e).map(Ir.Holds::new);
	}

	private static boolean isInt(Expression e) {
		return e.type().isTypeOfInteger();
	}

	private Optional<Ir.Expr> stdOp(ExpStdOp s) {
		Expression[] args = s.args();
		String name = s.opname();
		Ir.ArithOp arith = switch (name) {
			case "+" -> Ir.ArithOp.ADD;
			case "-" -> Ir.ArithOp.SUB;
			case "*" -> Ir.ArithOp.MUL;
			default -> null;
		};
		Ir.CompareOp cmp = switch (name) {
			case "=" -> Ir.CompareOp.EQ;
			case "<>" -> Ir.CompareOp.NE;
			case "<" -> Ir.CompareOp.LT;
			case "<=" -> Ir.CompareOp.LE;
			case ">" -> Ir.CompareOp.GT;
			case ">=" -> Ir.CompareOp.GE;
			default -> null;
		};
		if (name.equals("oclIsEnabled")) {
			refusals.refuse(RefusalCode.ENABLED_OUTSIDE_INVARIANT, element, "oclIsEnabled()");
			return Optional.empty();
		}
		boolean fits = false;
		boolean setMinus = name.equals("-") && args.length == 2 && args[0].type().isTypeOfSet() && args[1].type().isTypeOfSet();
		if (setMinus) {
			fits = true;
			arith = null;
		} else if (arith != null) {
			fits = args.length == 2 && isInt(args[0]) && isInt(args[1]);
		} else if (cmp != null) {
			boolean equality = cmp == Ir.CompareOp.EQ || cmp == Ir.CompareOp.NE;
			fits = args.length == 2 && (equality || (isInt(args[0]) && isInt(args[1])));
		} else if (name.equals("and") || name.equals("or") || name.equals("implies")) {
			fits = args.length == 2;
		} else if (name.equals("not") || name.equals("isUndefined")) {
			fits = args.length == 1;
		} else if (name.equals("includes")) {
			fits = args.length == 2 && args[0].type().isTypeOfSet() && isInt(args[1]);
		} else if (name.equals("including")) {
			fits = args.length == 2 && args[0].type().isTypeOfSet() && isInt(args[1]);
		}
		if (!fits) {
			return unknownOperation(s);
		}
		List<Ir.Expr> lowered = new ArrayList<>();
		for (Expression a : args) {
			Optional<Ir.Expr> one = lower(a);
			if (one.isEmpty()) {
				return Optional.empty();
			}
			lowered.add(one.get());
		}
		if (arith != null) {
			return Optional.of(new Ir.Arith(arith, lowered.get(0), lowered.get(1)));
		}
		if (cmp != null) {
			return Optional.of(new Ir.Compare(cmp, lowered.get(0), lowered.get(1)));
		}
		return Optional.of(switch (name) {
			case "and" -> new Ir.BoolOp(Ir.BoolKind.AND, lowered);
			case "or" -> new Ir.BoolOp(Ir.BoolKind.OR, lowered);
			case "not" -> new Ir.BoolOp(Ir.BoolKind.NOT, lowered);
			case "implies" -> new Ir.BoolOp(Ir.BoolKind.IMPLIES, lowered);
			case "-" -> new Ir.SetOp(Ir.SetKind.MINUS, lowered.get(1), lowered.get(0));
			case "including" -> new Ir.SetOp(Ir.SetKind.INCLUDING, lowered.get(1), lowered.get(0));
			case "isUndefined" -> new Ir.IsUndef(lowered.get(0));
			default -> new Ir.SetOp(Ir.SetKind.IN, lowered.get(1), lowered.get(0));
		});
	}

	private Optional<Ir.Expr> unknownOperation(ExpStdOp s) {
		StringBuilder text = new StringBuilder(s.opname()).append('(');
		Expression[] args = s.args();
		for (int i = 0; i < args.length; i++) {
			Type t = args[i].type();
			text.append(i == 0 ? "" : ", ").append(t == null ? "?" : t.shortName());
		}
		refusals.refuse(RefusalCode.UNKNOWN_OPERATION, element, "operation " + text.append(')'));
		return Optional.empty();
	}
}
