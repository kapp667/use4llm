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
import org.tzi.use.uml.ocl.expr.ExpBagLiteral;
import org.tzi.use.uml.ocl.expr.ExpAttrOp;
import org.tzi.use.uml.ocl.expr.ExpBagLiteral;
import org.tzi.use.uml.ocl.expr.ExpCollect;
import org.tzi.use.uml.ocl.expr.ExpCollectionLiteral;
import org.tzi.use.uml.ocl.expr.ExpConstBoolean;
import org.tzi.use.uml.ocl.expr.ExpConstInteger;
import org.tzi.use.uml.ocl.expr.ExpConstString;
import org.tzi.use.uml.ocl.expr.ExpConstant;
import org.tzi.use.uml.ocl.expr.ExpEmptyCollection;
import org.tzi.use.uml.ocl.expr.ExpExists;
import org.tzi.use.uml.ocl.expr.ExpForAll;
import org.tzi.use.uml.ocl.expr.ExpIf;
import org.tzi.use.uml.ocl.expr.ExpLet;
import org.tzi.use.uml.ocl.expr.ExpMapLiteral;
import org.tzi.use.uml.ocl.expr.ExpObjOp;
import org.tzi.use.uml.ocl.expr.ExpQuery;
import org.tzi.use.uml.ocl.expr.ExpRange;
import org.tzi.use.uml.ocl.expr.ExpReject;
import org.tzi.use.uml.ocl.expr.ExpSelect;
import org.tzi.use.uml.ocl.expr.ExpSequenceLiteral;
import org.tzi.use.uml.ocl.expr.ExpSetLiteral;
import org.tzi.use.uml.ocl.expr.ExpSortedBy;
import org.tzi.use.uml.ocl.expr.ExpStdOp;
import org.tzi.use.uml.ocl.expr.ExpTupleLiteral;
import org.tzi.use.uml.ocl.expr.ExpTupleSelectOp;
import org.tzi.use.uml.ocl.expr.ExpUndefined;
import org.tzi.use.uml.ocl.expr.ExpVariable;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.type.CollectionType;
import org.tzi.use.uml.ocl.type.MapType;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.sys.MSystem;

/**
 * Lowers an OCL expression into the intermediate model. The rows of the standard operations are the cases of
 * {@link #stdOp}: each row has its claim in the spec, and every other operation is refused with UNKNOWN_OPERATION.
 * A call of a query operation lowers to a QueryCall, and the query is noted in Refusals for StateLowering to lower.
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
		refusals.kinds().built(e.type());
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
			case ExpEmptyCollection c -> Optional.of(c.type().isTypeOfSequence() ? new Ir.SeqLit(List.of())
					: c.type().isTypeOfBag() ? new Ir.Unary(Ir.UnaryOp.BAG_OF, new Ir.SeqLit(List.of())) : new Ir.SetLit(List.of()));
			case ExpStdOp s -> stdOp(s);
			case ExpForAll f -> forAll(f);
			case ExpExists x -> exists(x);
			case ExpAny a -> any(a);
			case ExpIf f -> all(List.of(f.getCondition(), f.getThenExpression(), f.getElseExpression()))
					.map(x -> new Ir.IfThen(x.get(0), x.get(1), x.get(2)));
			case ExpLet l -> all(List.of(l.getVarExpression(), l.getInExpression()))
					.map(x -> new Ir.Let(new Ir.LocalRef(l.getVarname()), x.get(0), x.get(1)));
			case ExpAllInstances a -> Optional.of(new Ir.AllOf(new ClassRef(a.getSourceType().name())));
			case ExpSelect q -> filter(q, false);
			case ExpReject q -> filter(q, true);
			case ExpObjOp o -> query(o);
			case ExpTupleLiteral t -> tuple(t);
			case ExpTupleSelectOp t -> lower(t.getTupleExp()).map(x -> new Ir.FieldRead(x, t.getPart().name()));
			case ExpBagLiteral b -> bag(b);
			case ExpMapLiteral m -> mapLiteral(m);
			case ExpSortedBy q when q.getRangeExpression().type().isTypeOfSequence() && q.getQueryExpression().type().isTypeOfInteger()
					&& q.getVariableDeclarations().size() == 1 -> all(List.of(q.getRangeExpression(), q.getQueryExpression()))
					.map(x -> new Ir.SortBy(new Ir.LocalRef(q.getVariableDeclarations().varDecl(0).name()), x.get(0), x.get(1)));
			case ExpSortedBy q when q.getQueryExpression().type().isTypeOfString() -> {
				refusals.refuse(RefusalCode.SORT_STRING_KEY, element, "sortedBy over " + q.getRangeExpression().type() + " with a String key");
				yield Optional.empty();
			}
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
		Expression[] parts = lit.getElemExpr();
		if (parts.length == 1 && parts[0] instanceof ExpRange r) {
			return all(List.of(r.getStart(), r.getEnd())).map(x -> new Ir.Range(x.get(0), x.get(1), !set));
		}
		if (set && !alike(lit.type(), parts)) {
			return Optional.empty();
		}
		List<Ir.Expr> elements = new ArrayList<>();
		for (Expression x : parts) {
			if (x instanceof ExpRange) {
				refusals.refuse(RefusalCode.UNKNOWN_EXPRESSION, element, "expression range next to other elements of a collection literal");
				return Optional.empty();
			}
			Optional<Ir.Expr> one = lower(x);
			if (one.isEmpty()) {
				return Optional.empty();
			}
			elements.add(one.get());
		}
		return Optional.of(set ? new Ir.SetLit(elements) : new Ir.SeqLit(elements));
	}

	/** The values, which a Set, a Bag or the keys of a Map compare with one another, are alike two by two. If not, a refusal. */
	private boolean alike(Type whole, Expression[] values) {
		List<Type> types = java.util.Arrays.stream(values).map(x -> x instanceof ExpRange r ? r.getStart().type() : x.type()).distinct().toList();
		for (Type a : types) {
			for (Type b : types) {
				if (!Kinds.alike(a, b)) {
					refusals.refuse(RefusalCode.UNKNOWN_EXPRESSION, element, "expression literal of type " + whole + " that compares " + a + " with " + b);
					return false;
				}
			}
		}
		return true;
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

	/** Each expression lowered, in order, or empty after the first refusal. */
	private Optional<List<Ir.Expr>> all(List<Expression> es) {
		List<Ir.Expr> out = new ArrayList<>();
		for (Expression e : es) {
			Optional<Ir.Expr> one = lower(e);
			if (one.isEmpty()) {
				return Optional.empty();
			}
			out.add(one.get());
		}
		return Optional.of(out);
	}

	/** select or reject over a Set or a Sequence. */
	private Optional<Ir.Expr> filter(ExpQuery q, boolean reject) {
		Type range = q.getRangeExpression().type();
		if (q.getVariableDeclarations().size() != 1 || !(range.isTypeOfSet() || range.isTypeOfSequence())) {
			refusals.refuse(RefusalCode.UNKNOWN_EXPRESSION, element, "expression " + q.name() + " over " + range + " that is not a Set or a Sequence");
			return Optional.empty();
		}
		return all(List.of(q.getRangeExpression(), q.getQueryExpression())).map(x -> new Ir.Filter(
				new Ir.LocalRef(q.getVariableDeclarations().varDecl(0).name()), x.get(0), x.get(1), reject, range.isTypeOfSequence()));
	}

	/** A call of a query operation, which StateLowering lowers once as an operator. An operation with a body of statements is refused. */
	private Optional<Ir.Expr> query(ExpObjOp o) {
		MOperation op = o.getOperation();
		if (!op.hasExpression()) {
			refusals.refuse(RefusalCode.UNKNOWN_EXPRESSION, element, "call of the operation " + op.cls().name() + "::" + op.name() + " in an expression");
			return Optional.empty();
		}
		OpRef ref = new OpRef(new ClassRef(op.cls().name()), op.name());
		refusals.noteQuery(ref, op);
		return all(List.of(o.getArguments())).map(x -> new Ir.QueryCall(ref, x.get(0), x.subList(1, x.size())));
	}

	/** any over a Set, a Bag literal or an undefined Bag. A Bag literal lowers to the set of its elements: any reads no count. */
	private Optional<Ir.Expr> any(ExpAny a) {
		Expression range = a.getRangeExpression();
		Optional<Ir.Expr> source;
		if (range.type().isTypeOfSequence()) {
			return all(List.of(range, a.getQueryExpression()))
					.map(x -> new Ir.FirstMatch(new Ir.LocalRef(a.getVariableDeclarations().varDecl(0).name()), x.get(0), x.get(1)));
		}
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
			case "div" -> Ir.ArithOp.DIV;
			case "mod" -> Ir.ArithOp.MOD;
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
		if (name.equals("pow")) {
			return barePow(s);
		}
		if (!comparesAlike(name, args)) {
			return unknownOperation(s);
		}
		if (collectionRow(name, args)) {
			return collection(name, args);
		}
		if (name.equals("asSet") && args.length == 1 && args[0] instanceof ExpCollect c && c.getRangeExpression().type().isTypeOfSet()
				&& c.getVariableDeclarations().size() == 1) {
			return all(List.of(c.getRangeExpression(), c.getQueryExpression()))
					.map(x -> new Ir.SetMap(new Ir.LocalRef(c.getVariableDeclarations().varDecl(0).name()), x.get(0), x.get(1)))
					.map(x -> flattened(c.getQueryExpression().type(), x));
		}
		if (name.equals("-") && args.length == 1 && isInt(args[0])) {
			return lower(args[0]).map(x -> new Ir.Arith(Ir.ArithOp.SUB, new Ir.IntLit(0), x));
		}
		Optional<Ir.UnaryOp> unary = args.length == 1 ? unaryOp(name, args[0].type()) : Optional.empty();
		if (unary.isPresent()) {
			return lower(args[0]).map(x -> new Ir.Unary(unary.get(), x));
		}
		Optional<Ir.BinaryOp> binary = args.length == 2 ? binaryOp(name, args[0].type(), args[1].type()) : Optional.empty();
		if (binary.isPresent()) {
			return all(List.of(args)).map(x -> new Ir.Binary(binary.get(), x.get(0), x.get(1)));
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
			if (equality && args.length == 2 && !(cmp == Ir.CompareOp.EQ ? refusals.kinds().comparable(args[0], args[1]) : Kinds.alike(args[0].type(), args[1].type()))) {
				return Kinds.apart(args[0].type(), args[1].type()) ? bothUndefined(cmp, args) : unknownOperation(s);
			}
			fits = args.length == 2 && (equality || (isInt(args[0]) && isInt(args[1])));
		} else if (name.equals("and") || name.equals("or") || name.equals("implies") || name.equals("xor")) {
			fits = args.length == 2;
		} else if (name.equals("not") || name.equals("isUndefined")) {
			fits = args.length == 1;
		} else if (name.equals("includes")) {
			fits = args.length == 2 && args[0].type().isTypeOfSet();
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
			case "xor" -> new Ir.BoolOp(Ir.BoolKind.XOR, lowered);
			case "-" -> new Ir.SetOp(Ir.SetKind.MINUS, lowered.get(1), lowered.get(0));
			case "including" -> new Ir.SetOp(Ir.SetKind.INCLUDING, lowered.get(1), lowered.get(0));
			case "isUndefined" -> new Ir.IsUndef(lowered.get(0));
			default -> new Ir.SetOp(Ir.SetKind.IN, lowered.get(1), lowered.get(0));
		});
	}

	/** = or <> between two kinds: equal only when both are undefined. Both are read, as in USE. */
	private Optional<Ir.Expr> bothUndefined(Ir.CompareOp cmp, Expression[] args) {
		return all(List.of(args)).map(x -> new Ir.Compare(cmp, new Ir.SeqLit(List.of(new Ir.IsUndef(x.get(0)), new Ir.IsUndef(x.get(1)))),
				new Ir.SeqLit(List.of(new Ir.BoolLit(true), new Ir.BoolLit(true)))));
	}

	/** The values that the operation compares inside a collection are alike. */
	private static boolean comparesAlike(String name, Expression[] args) {
		if (args.length == 0) {
			return true;
		}
		Type a = args[0].type();
		Type b = args.length > 1 ? args[1].type() : null;
		Type of = a instanceof CollectionType c ? c.elemType() : a instanceof MapType m ? m.keyType() : null;
		if (of == null) {
			return true;
		}
		return switch (name) {
			case "includes", "including", "excludes", "count", "get", "put" -> b == null || Kinds.alike(of, b);
			case "union", "intersection", "includesAll", "-" -> a.isTypeOfSequence() || !(b instanceof CollectionType c) || Kinds.alike(of, c.elemType());
			case "asSet", "flatten" -> Kinds.alike(of, of);
			case "product" -> List.of(args).stream().map(Expression::type).filter(Type::isTypeOfSequence)
					.map(t -> ((CollectionType) t).elemType()).allMatch(t -> Kinds.alike(t, t));
			default -> true;
		};
	}

	private static Optional<Ir.UnaryOp> unaryOp(String name, Type t) {
		boolean set = t.isTypeOfSet();
		boolean seq = t.isTypeOfSequence();
		return Optional.ofNullable(switch (name) {
			case "size" -> set ? Ir.UnaryOp.CARD : seq || t.isTypeOfString() ? Ir.UnaryOp.LEN : null;
			case "isEmpty" -> set ? Ir.UnaryOp.SET_EMPTY : seq ? Ir.UnaryOp.SEQ_EMPTY : null;
			case "notEmpty" -> set ? Ir.UnaryOp.SET_NOT_EMPTY : seq ? Ir.UnaryOp.SEQ_NOT_EMPTY : null;
			case "first" -> seq ? Ir.UnaryOp.FIRST : null;
			case "last" -> seq ? Ir.UnaryOp.LAST : null;
			default -> null;
		});
	}

	private static Optional<Ir.BinaryOp> binaryOp(String name, Type a, Type b) {
		boolean sets = a.isTypeOfSet() && b.isTypeOfSet();
		return Optional.ofNullable(switch (name) {
			case "union" -> sets ? Ir.BinaryOp.UNION : null;
			case "intersection" -> sets ? Ir.BinaryOp.INTERSECTION : null;
			case "includesAll" -> sets ? Ir.BinaryOp.INCLUDES_ALL : null;
			case "excludes" -> a.isTypeOfSet() ? Ir.BinaryOp.EXCLUDES : null;
			case "count" -> a.isTypeOfSet() ? Ir.BinaryOp.COUNT : null;
			case "append" -> a.isTypeOfSequence() ? Ir.BinaryOp.APPEND : null;
			case "concat" -> a.isTypeOfString() && b.isTypeOfString() ? Ir.BinaryOp.CONCAT : null;
			default -> null;
		});
	}

	private static boolean isMap(Expression e) {
		return e.type() instanceof MapType;
	}

	private static Type elem(Expression e) {
		return ((CollectionType) e.type()).elemType();
	}

	/** The U12 rows of sequences, tuples, bags, maps, powerset and functions. */
	private static boolean collectionRow(String name, Expression[] args) {
		Type a = args.length > 0 ? args[0].type() : null;
		Type b = args.length > 1 ? args[1].type() : null;
		return switch (name) {
			case "subSequence" -> args.length == 3 && a.isTypeOfSequence();
			case "union" -> args.length == 2 && ((a.isTypeOfSequence() && b.isTypeOfSequence()) || (a.isTypeOfBag() && (b.isTypeOfBag() || b.isTypeOfSet())));
			case "count", "size" -> args.length >= 1 && a.isTypeOfBag();
			case "flatten" -> args.length == 1 && a.isTypeOfSet();
			case "floor", "round" -> args.length == 1 && args[0] instanceof ExpStdOp p && p.opname().equals("pow") && p.args().length == 2
					&& isInt(p.args()[0]) && isInt(p.args()[1]);
			case "powerset" -> args.length == 1 && a.isTypeOfSet();
			case "functions" -> args.length == 2 && a.isTypeOfSet() && b.isTypeOfSet();
			case "product" -> args.length == 2 && (a.isTypeOfSet() || a.isTypeOfSequence()) && (b.isTypeOfSet() || b.isTypeOfSequence());
			case "get", "keys", "put" -> args.length >= 1 && isMap(args[0]);
			default -> false;
		};
	}

	private Optional<Ir.Expr> collection(String name, Expression[] args) {
		if (name.equals("floor") || name.equals("round")) {
			return all(List.of(((ExpStdOp) args[0]).args())).map(x -> new Ir.Binary(Ir.BinaryOp.POW, x.get(0), x.get(1)));
		}
		return all(List.of(args)).map(x -> switch (name) {
			case "subSequence" -> new Ir.SubSeq(x.get(0), x.get(1), x.get(2));
			case "union" -> args[0].type().isTypeOfSequence() ? new Ir.Binary(Ir.BinaryOp.CONCAT, x.get(0), x.get(1))
					: new Ir.Binary(Ir.BinaryOp.BAG_UNION, x.get(0), args[1].type().isTypeOfSet() ? new Ir.Unary(Ir.UnaryOp.SET_TO_BAG, x.get(1)) : x.get(1));
			case "count" -> new Ir.Binary(Ir.BinaryOp.BAG_COUNT, x.get(0), x.get(1));
			case "size" -> new Ir.Unary(Ir.UnaryOp.BAG_SIZE, x.get(0));
			case "flatten" -> flattened(elem(args[0]), x.get(0));
			case "powerset" -> new Ir.Unary(Ir.UnaryOp.POWERSET, x.get(0));
			case "functions" -> new Ir.Binary(Ir.BinaryOp.FUNCTIONS, x.get(0), x.get(1));
			case "product" -> new Ir.Binary(Ir.BinaryOp.PRODUCT, asSet(args[0], x.get(0)), asSet(args[1], x.get(1)));
			case "get" -> new Ir.Binary(Ir.BinaryOp.MAP_GET, x.get(0), x.get(1));
			case "keys" -> new Ir.Unary(Ir.UnaryOp.MAP_KEYS, x.get(0));
			default -> new Ir.MapPut(x.get(0), x.get(1), x.get(2));
		});
	}

	/** The Set flattened once when its elements are collections. USE's collect flattens the values of its body so. */
	private static Ir.Expr flattened(Type elem, Ir.Expr set) {
		return !elem.isKindOfCollection(Type.VoidHandling.EXCLUDE_VOID) ? set
				: new Ir.Unary(elem.isTypeOfSequence() ? Ir.UnaryOp.FLATTEN_SEQS : elem.isTypeOfBag() ? Ir.UnaryOp.FLATTEN_BAGS : Ir.UnaryOp.FLATTEN_SETS, set);
	}

	private static Ir.Expr asSet(Expression e, Ir.Expr lowered) {
		return e.type().isTypeOfSequence() ? new Ir.Unary(Ir.UnaryOp.SEQ_TO_SET, lowered) : lowered;
	}

	/** Tuple{a = e, ...} as a record, the parts in their written order. */
	private Optional<Ir.Expr> tuple(ExpTupleLiteral t) {
		List<Ir.Field<Ir.Expr>> parts = new ArrayList<>();
		for (ExpTupleLiteral.Part p : t.getParts()) {
			Optional<Ir.Expr> one = lower(p.getExpression());
			if (one.isEmpty()) {
				return Optional.empty();
			}
			parts.add(new Ir.Field<>(p.getName(), one.get()));
		}
		return Optional.of(new Ir.RecordLit(parts));
	}

	/** Bag{...} as BagOf of the Sequence of its elements, a range part as Sequence{lo..hi}. */
	private Optional<Ir.Expr> bag(ExpBagLiteral b) {
		if (!alike(b.type(), b.getElemExpr())) {
			return Optional.empty();
		}
		Ir.Expr seq = new Ir.SeqLit(List.of());
		boolean first = true;
		for (Expression part : b.getElemExpr()) {
			Optional<Ir.Expr> piece = part instanceof ExpRange r ? all(List.of(r.getStart(), r.getEnd())).map(x -> new Ir.Range(x.get(0), x.get(1), true))
					: lower(part).map(x -> new Ir.SeqLit(List.of(x)));
			if (piece.isEmpty()) {
				return Optional.empty();
			}
			seq = first ? piece.get() : new Ir.Binary(Ir.BinaryOp.CONCAT, seq, piece.get());
			first = false;
		}
		return Optional.of(new Ir.Unary(Ir.UnaryOp.BAG_OF, seq));
	}

	private Optional<Ir.Expr> mapLiteral(ExpMapLiteral m) {
		if (!alike(m.type(), m.getKeys())) {
			return Optional.empty();
		}
		return all(List.of(m.getKeys())).flatMap(k -> all(List.of(m.getValues())).map(v -> new Ir.MapLit(k, v)));
	}

	/** pow gives a Real, which has no TLA+ value: refused wherever it stands, naming pow. */
	private Optional<Ir.Expr> barePow(ExpStdOp s) {
		refusals.refuse(RefusalCode.BARE_POW, element, "operation pow(" + s.args()[0].type().shortName() + ", " + s.args()[1].type().shortName()
				+ "), whose result is a Real,");
		return Optional.empty();
	}

	private Optional<Ir.Expr> unknownOperation(ExpStdOp s) {
		for (Expression a : s.args()) {
			if (a instanceof ExpStdOp p && p.opname().equals("pow")) {
				return barePow(p);
			}
		}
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
