import sys
R = "mx/src/org/tzi/use/tla/read/"
def sub(f, pairs):
    s = open(R + f).read()
    for a, b in pairs:
        assert a in s, (f, a)
        s = s.replace(a, b, 1)
    open(R + f, "w").write(s)
sub("Refusals.java", [("	List<Refusal> all() {", '''	final Set<String> deps = new LinkedHashSet<>();
	void dep(String from, String to) {
		deps.add("DEP\\t" + from + "\\t" + to);
	}
	void note(String element, String code, String text) {
		deps.add("NEED\\t" + element + "\\t" + code + "\\t" + text);
	}

	List<Refusal> all() {''')])
sub("ExprLowering.java", [("	/** The lowered expression, or empty after a refusal. */\n	Optional<Ir.Expr> lower(Expression e) {", '''	Optional<Ir.Expr> lower(Expression e) {
		note(e);
		Optional<Ir.Expr> r = lower0(e);
		if (r.isEmpty()) {
			for (Expression c : kids(e)) {
				lower(c);
			}
			return Optional.of(new Ir.UndefLit());
		}
		return r;
	}

	private void note(Expression e) {
		if (e.isPre()) {
			refusals.note(element, "PRE_STATE", "@pre");
		}
		if (e instanceof ExpAttrOp a) {
			refusals.dep(element, a.attr().owner().name() + "::" + a.attr().name());
		}
		if (e instanceof ExpObjOp o) {
			refusals.dep(element, o.getOperation().cls().name() + "::" + o.getOperation().name());
		}
		if (e instanceof org.tzi.use.uml.ocl.expr.ExpNavigation n) {
			String as = n.getDestination().association().name();
			refusals.dep(element, as);
			refusals.note(element, "NAV", n.type().isTypeOfOrderedSet() ? "ordered" : n.type().isKindOfCollection(Type.VoidHandling.EXCLUDE_VOID) ? "set" : "single");
		}
	}

	private static List<Expression> kids(Expression e) {
		return switch (e) {
			case ExpStdOp s -> List.of(s.args());
			case ExpQuery q -> List.of(q.getRangeExpression(), q.getQueryExpression());
			case org.tzi.use.uml.ocl.expr.ExpNavigation n -> List.of(n.getObjectExpression());
			case org.tzi.use.uml.ocl.expr.ExpNavigationClassifierSource n -> List.of(n.getObjectExpression());
			case org.tzi.use.uml.ocl.expr.ExpIsTypeOf t -> List.of(t.getSourceExpr());
			case org.tzi.use.uml.ocl.expr.ExpAsType t -> List.of(t.getSourceExpr());
			case ExpCollectionLiteral l -> List.of(l.getElemExpr());
			case ExpAttrOp a -> List.of(a.objExp());
			default -> List.of();
		};
	}

	private Optional<Ir.Expr> lower0(Expression e) {''')])
sub("BodyLowering.java", [
 ("s, out);\n					return out;\n				}\n				case MAwaitStatement a -> {", "s, out);\n					exprs.lower(a.getCondition());\n				}\n				case MAwaitStatement a -> {"),
 ("					call(c, after, cont, out);\n					return out;", '''					refusals.dep(element, c.getOperation().cls().name() + "::" + c.getOperation().name());
					refusals.note(element, "INLINE_CALL", "call");
					exprs.lower(c.getObject());
					for (Expression x : c.getArguments()) {
						exprs.lower(x);
					}'''),
 ('"a for loop", s, out);', '"a for loop", s, out);'),
 ("case MIterationStatement f -> unsupported(", "case MIterationStatement f -> {\n				exprs.lower(f.getRange());\n				statement(f.getBody(), true, out);\n				unsupported("),
 ('"a for loop", s, out);', '"a for loop", s, out);\n			}'),
 ("			default -> unknown(s);\n		}\n	}\n\n	private void unknown", '''			case org.tzi.use.uml.sys.soil.MLinkDeletionStatement d -> {
				unknown(s);
				refusals.dep(element, d.getAssociation().name());
				d.getParticipants().forEach(this::value);
			}
			case MObjectOperationCallStatement c -> {
				refusals.dep(element, c.getOperation().cls().name() + "::" + c.getOperation().name());
				unknown(s);
				exprs.lower(c.getObject());
			}
			default -> unknown(s);
		}
	}

	static void walk(Refusals r, String element, MStatement s) {
		new BodyLowering(r, element).list(s, true);
	}

	private void unknown'''),
 ('	private void linkInsertion(MLinkInsertionStatement l, List<Ir.Stmt> out) {', '	private void linkInsertion(MLinkInsertionStatement l, List<Ir.Stmt> out) {\n		refusals.dep(element, l.getAssociation().name());'),
 ('	private void attributeAssignment(MAttributeAssignmentStatement a, List<Ir.Stmt> out) {', '	private void attributeAssignment(MAttributeAssignmentStatement a, List<Ir.Stmt> out) {\n		refusals.dep(element, a.getAttribute().owner().name() + "::" + a.getAttribute().name());'),
])
sub("StateLowering.java", [
 ("		OpRole role = settings.ops().get(ref);\n", '''		OpRole role = settings.ops().get(ref);
		if (op.hasStatement() && !(role instanceof ProcessBody)) {
			for (MPrePostCondition pre : op.preConditions()) {
				new ExprLowering(refusals, element).lower(pre.expression());
			}
			for (MPrePostCondition post : op.postConditions()) {
				new ExprLowering(refusals, element + "::" + post.name()).lower(post.expression());
			}
			for (var p : op.paramList()) {
				refusals.note(element, "PARAM", p.type().toString());
			}
			BodyLowering.walk(refusals, element, op.getStatement());
			return Optional.empty();
		}
'''),
 ("			boolean ok = true;\n			if (!inv.isActive()) {", '''			boolean ok = true;
			if (inv.hasVar()) {
				refusals.note(element, "NAMED_CONTEXT", inv.var());
			}
			if (!inv.isActive()) {'''),
 ("		List<org.tzi.use.tla.api.ElementRef> elements = elements(classes);\n", '''		List<Ir.Query> q0 = queries();
		refusals.deps.forEach(d -> System.err.println("MX\\t" + d));
		refusals.all().forEach(r -> System.err.println("MX\\tNEED\\t" + r.site().element() + "\\t" + r.code() + "\\t" + r.message()));
		if (true) {
			Runtime.getRuntime().halt(0);
		}
		List<org.tzi.use.tla.api.ElementRef> elements = elements(classes);
'''),
])
