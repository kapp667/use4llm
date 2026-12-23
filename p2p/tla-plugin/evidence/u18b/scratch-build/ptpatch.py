"""Throwaway: the nine constructs that twophase needs, in a scratch copy of the plugin."""
import re
B = "pt/src/org/tzi/use/tla/"
def sub(f, pairs):
    s = open(B + f).read()
    for a, b in pairs:
        assert a in s, (f, a)
        s = s.replace(a, b, 1)
    open(B + f, "w").write(s)
s = open(B + "api/Ir.java").read()
s = re.sub(r"(sealed interface Formula permits )", r"\1ExistsIn, ", s)
s = re.sub(r"(sealed interface Stmt permits )", r"\1InlineCall, Restore, ", s)
s = re.sub(r"(sealed interface Expr permits )", r"\1Nav, EnumLit, AtPre, ", s)
i = s.rindex("}")
s = s[:i] + '''
	public record ExistsIn(LocalRef v, Expr range, Formula body) implements Formula { }
	public record InlineCall(OpRef op, Expr receiver, List<String> params, List<Expr> args, List<Assert> pres, List<Stmt> stmts, List<Assert> posts) implements Stmt { }
	public record Restore(Object locals, Object pre) implements Stmt { }
	public record Nav(String assoc, boolean toFirst, boolean many, Expr recv) implements Expr { }
	public record EnumLit(String name) implements Expr { }
	public record AtPre(AttrRead a, Nav n) implements Expr { }
	public static final java.util.Set<String> ENUMS = new java.util.TreeSet<>();
	public static final java.util.Map<String, String> SUBSETS = new java.util.TreeMap<>();
}
'''
open(B + "api/Ir.java", "w").write(s)
sub("read/slice/References.java", [
 ("				case Ir.Goto x -> {\n				}\n				case Ir.Either x -> x.branches().forEach(b -> {\n					b.await()", '''				case Ir.Restore x -> {
				}
				case Ir.InlineCall x -> {
					ops.add(x.op());
					expr(x.receiver());
					x.args().forEach(this::expr);
					x.pres().forEach(p -> expr(p.cond()));
					stmts(x.stmts(), withWrites);
					x.posts().forEach(p -> expr(p.cond()));
				}
				case Ir.Goto x -> {
				}
				case Ir.Either x -> x.branches().forEach(b -> {
					b.await()'''),
 ("				case Ir.LinkInsert x -> assocs.add(new AssocRef(x.assoc()));\n", "				case Ir.LinkInsert x -> assocs.add(new AssocRef(x.assoc()));\n				case Ir.Restore x -> {\n				}\n				case Ir.InlineCall x -> x.stmts().forEach(y -> writes(y, seen));\n"),
 ("				case Ir.StrLit x -> {\n				}\n", '''				case Ir.StrLit x -> {
				}
				case Ir.EnumLit x -> {
				}
				case Ir.Nav x -> {
					expr(x.recv());
					assocs.add(new AssocRef(x.assoc()));
				}
				case Ir.AtPre x -> expr(x.a() != null ? x.a() : x.n());
''')])
s = open(B + "read/slice/References.java").read()
m = re.search(r"\n(\t+)case Ir\.ExistsObj (\w+) -> ", s); assert m
s = s[:m.start()] + f"\n{m[1]}case Ir.ExistsIn q9 -> {{\n{m[1]}\texpr(q9.range());\n{m[1]}\tformula(q9.body());\n{m[1]}}}" + s[m.start():]
open(B + "read/slice/References.java", "w").write(s)
sub("read/StateLowering.java", [
 ('model.enumTypes().forEach(e -> refusals.refuse(RefusalCode.ENUM_TYPE, e.name(), "enum " + e.name()));', 'model.enumTypes().forEach(e -> e.getLiterals().forEach(l -> Ir.ENUMS.add(e.name() + "_" + l)));'),
 ("			refusals.refuse(RefusalCode.ENUM_TYPE, element, \"enum type of \" + element);\n			return Optional.empty();", "			return Optional.of(new Ir.StrT());"),
 ("boolean constrained = !a.getSubsets().isEmpty() || ", "a.getSubsets().forEach(x -> Ir.SUBSETS.put(name, x.name()));\n		boolean constrained = "),
 ("!e.getSubsettedEnds().isEmpty() || ", ""),
 ("if (!op.postConditions().isEmpty()) {", "if (!op.postConditions().isEmpty() && !op.hasStatement()) {"),
 ("			if (ok && body.isPresent()) {", '''			if (body.isPresent() && inv.hasVar()) {
				Ir.Formula f = body.get();
				for (int k = inv.vars().size() - 1; k >= 0; k--) {
					f = new Ir.ForAllObj(new Ir.LocalRef(inv.vars().varDecl(k).name()), new ClassRef(inv.cls().name()), f);
				}
				body = Optional.of(f);
			}
			if (ok && body.isPresent()) {'''),
 ("			case Ir.ExistsObj q -> processes(q.body());", "			case Ir.ExistsObj q -> processes(q.body());\n			case Ir.ExistsIn q -> processes(q.body());"),
])
sub("read/ExprLowering.java", [
 ("			case ExpAttrOp a -> attr(a);", '''			case org.tzi.use.uml.ocl.expr.ExpConstEnum c -> Optional.of(new Ir.EnumLit(c.type().shortName() + "_" + c.value()));
			case org.tzi.use.uml.ocl.expr.ExpNavigation n when !n.type().isTypeOfOrderedSet() -> lower(n.getObjectExpression()).map(r -> {
				var ends = n.getDestination().association().associationEnds();
				Ir.Nav nav = new Ir.Nav(n.getDestination().association().name(), ends.get(0) == n.getDestination(), n.type().isKindOfCollection(Type.VoidHandling.EXCLUDE_VOID), r);
				return n.isPre() ? new Ir.AtPre(null, nav) : nav;
			});
			case ExpAttrOp a when a.isPre() -> attr(a).map(x -> new Ir.AtPre((Ir.AttrRead) x, null));
			case ExpAttrOp a -> attr(a);'''),
 ("		return lower(e).map(Ir.Holds::new);\n	}\n\n	private static boolean isInt", '''		if (e instanceof ExpExists q && q.getVariableDeclarations().size() == 1 && q.getRangeExpression().type().isTypeOfSet() && q.toString().contains("oclIsEnabled")) {
			return lower(q.getRangeExpression()).flatMap(r -> formula(q.getQueryExpression())
					.map(f -> new Ir.ExistsIn(new Ir.LocalRef(q.getVariableDeclarations().varDecl(0).name()), r, f)));
		}
		return lower(e).map(Ir.Holds::new);
	}

	private static boolean isInt'''),
 ("		if (name.equals(\"pow\")) {", '''		if (name.equals("isDefined")) {
			return lower(args[0]).map(x -> new Ir.BoolOp(Ir.BoolKind.NOT, List.of(new Ir.IsUndef(x))));
		}
		if (name.equals("pow")) {'''),
 ("args[0].type().isTypeOfSet() && isInt(args[1]);", "args[0].type().isTypeOfSet();"),
])
sub("read/BodyLowering.java", [("				case MObjectOperationCallStatement c when process -> {", '''				case MObjectOperationCallStatement c when process && c.getOperation().hasStatement() && !endsStep(c.getOperation().getStatement()) -> {
					MOperation op = c.getOperation();
					OpRef ref = new OpRef(new ClassRef(op.cls().name()), op.name());
					BodyLowering in = new BodyLowering(refusals, ref.toString());
					List<String> params = new ArrayList<>();
					for (int k = 0; k < op.paramList().size(); k++) {
						params.add(op.paramList().varDecl(k).name());
					}
					List<Ir.Expr> args = new ArrayList<>();
					for (Expression x : c.getArguments()) {
						exprs.lower(x).ifPresent(args::add);
					}
					List<Ir.Assert> pres = new ArrayList<>();
					op.preConditions().forEach(p -> in.exprs.lower(p.expression()).ifPresent(x -> pres.add(new Ir.Assert(x, "precondition " + p.name()))));
					List<Ir.Stmt> body = in.list(op.getStatement(), true);
					List<Ir.Assert> posts = new ArrayList<>();
					op.postConditions().forEach(p -> in.exprs.lower(p.expression()).ifPresent(x -> posts.add(new Ir.Assert(x, "postcondition " + p.name()))));
					exprs.lower(c.getObject()).ifPresent(r -> out.add(new Ir.InlineCall(ref, r, params, args, pres, body, posts)));
				}
				case MObjectOperationCallStatement c when process -> {''')])
sub("core/Emitter.java", [
 ("		final Set<String> written = new LinkedHashSet<>();\n", "		final Set<String> written = new LinkedHashSet<>();\n		St pre;\n"),
 ("			c.written.addAll(written);", "			c.written.addAll(written);\n			c.pre = pre;"),
 ("		if (s instanceof Ir.Either e) {\n			List<String> parts", '''		if (s instanceof Ir.Restore r) {
			St n = st.copy();
			n.locals.clear();
			n.locals.putAll((Map<String, Loc>) r.locals());
			n.pre = (St) r.pre();
			return run(rest, n, c);
		}
		if (s instanceof Ir.InlineCall k) {
			St n = st.copy();
			n.locals.clear();
			StringBuilder lets = new StringBuilder();
			String self = fresh(n, "call_self");
			lets.append("LET ").append(self).append(" == ").append(ex(k.receiver(), st)).append(" IN ");
			n.locals.put("self", new Loc(self, false));
			for (int i = 0; i < k.params().size(); i++) {
				String a = fresh(n, "call_" + k.params().get(i));
				lets.append("LET ").append(a).append(" == ").append(ex(k.args().get(i), st)).append(" IN ");
				n.locals.put(k.params().get(i), new Loc(a, undef(k.args().get(i), st)));
			}
			n.pre = n.copy();
			List<Ir.Stmt> all = new ArrayList<>(k.pres());
			all.addAll(k.stmts());
			all.addAll(k.posts());
			all.add(new Ir.Restore(new HashMap<>(st.locals), st.pre));
			all.addAll(rest);
			String guard = definedGuard(st, k.receiver());
			String text = "(" + lets + run(all, n, c) + ")";
			return guard == null ? text : "(" + guard + " /\\\\ " + text + ")";
		}
		if (s instanceof Ir.Either e) {
			List<String> parts'''),
 ("			case Ir.ExistsObj q -> quantified(", '''			case Ir.ExistsIn q -> {
				St n = st.copy();
				n.locals.put(q.v().name(), new Loc("it__" + q.v().name(), false));
				yield "(\\\\E it__" + q.v().name() + " \\\\in " + ex(q.range(), st) + " : " + formula(q.body(), n) + ")";
			}
			case Ir.ExistsObj q -> quantified('''),
 ("		if (e instanceof Ir.UndefLit || e instanceof Ir.AttrRead) {\n			return true;\n		}", '''		if (e instanceof Ir.UndefLit || e instanceof Ir.AttrRead || e instanceof Ir.AtPre) {
			return true;
		}
		if (e instanceof Ir.Nav n) {
			return !n.many() || undef(n.recv(), st);
		}'''),
 ("		if (e instanceof Ir.AttrRead a) {\n			return cur(", '''		if (e instanceof Ir.EnumLit l) {
			return l.name();
		}
		if (e instanceof Ir.AtPre a) {
			return a.a() != null ? cur(st.pre, Names.attr(a.a().attr())) + "[" + ex(a.a().receiver(), st) + "]" : nav(a.n(), cur(st.pre, a.n().assoc()), st);
		}
		if (e instanceof Ir.Nav n) {
			return nav(n, cur(st, n.assoc()), st);
		}
		if (e instanceof Ir.AttrRead a && a.receiver() instanceof Ir.Nav) {
			return "(LET nv == " + ex(a.receiver(), st) + " IN IF nv = Undef THEN Undef ELSE " + cur(st, Names.attr(a.attr())) + "[nv])";
		}
		if (e instanceof Ir.AttrRead a) {
			return cur('''),
 ("	private String truth(Ir.Expr e, St st) {", '''	private String nav(Ir.Nav n, String links, St st) {
		String set = (n.toFirst() ? "NavFirst(" : "NavSecond(") + links + ", " + ex(n.recv(), st) + ")";
		return n.many() ? set : "NavOne(" + set + ")";
	}

	private String truth(Ir.Expr e, St st) {'''),
 ("		m.constants().forEach(c -> consts.add(c.name()));", "		m.constants().forEach(c -> consts.add(c.name()));\n		consts.addAll(Ir.ENUMS);"),
 ("		St base = base();\n		for (Ir.Constant c", '		Ir.ENUMS.forEach(v -> s.append("  " + v + " = " + v + "\\n"));\n		St base = base();\n		for (Ir.Constant c'),
 ('		s.append("SPECIFICATION Spec\\n");', '		s.append("SPECIFICATION Spec\\n");\n		Ir.SUBSETS.keySet().forEach(a -> s.append("INVARIANT " + a + "_subsets\\n"));'),
 ("		for (Ir.Invariant inv : m.invariants()) {\n			St st = base();", '		Ir.SUBSETS.forEach((a, b) -> s.append(a + "_subsets == " + a + " \\\\subseteq " + b + "\\n"));\n		for (Ir.Invariant inv : m.invariants()) {\n			St st = base();'),
 ("		for (Ir.Pool pool : m.state().pools()) {\n			String c = pool.cls().name();", '''		s.append("NavSecond(links, x) == IF x = Undef THEN Undef ELSE {l[2] : l \\\\in {k \\\\in links : k[1] = x}}\\n");
		s.append("NavFirst(links, x) == IF x = Undef THEN Undef ELSE {l[1] : l \\\\in {k \\\\in links : k[2] = x}}\\n");
		s.append("NavOne(s) == IF s = Undef THEN Undef ELSE IF s = {} THEN Undef ELSE IF Cardinality(s) > 1 THEN Assert(FALSE, \\"several objects at a single end\\") ELSE CHOOSE x \\\\in s : TRUE\\n");
		for (Ir.Pool pool : m.state().pools()) {
			String c = pool.cls().name();'''),
])
