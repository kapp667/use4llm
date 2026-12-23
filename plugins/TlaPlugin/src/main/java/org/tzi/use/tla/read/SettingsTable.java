package org.tzi.use.tla.read;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.tzi.use.tla.api.ActionConstraint;
import org.tzi.use.tla.api.Always;
import org.tzi.use.tla.api.At;
import org.tzi.use.tla.api.BasicType;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.Eventually;
import org.tzi.use.tla.api.Fairness;
import org.tzi.use.tla.api.FiniteDomain;
import org.tzi.use.tla.api.InfinitelyOften;
import org.tzi.use.tla.api.LeadsTo;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.View;
import org.tzi.use.tla.read.SettingsDraft.OpDraft;
import org.tzi.use.tla.read.Target.Kind;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.ocl.expr.VarDecl;
import org.tzi.use.uml.ocl.type.MapType;
import org.tzi.use.uml.ocl.type.Type;

/**
 * The meaning table of the @tla keys, one row per key and kind of element (spec section 3). A row holds the key, the
 * kind of element it sits on, and the rule that parses its value or refuses it. A key that no row names is unknown,
 * and a key that only rows of other kinds name is on the wrong element.
 */
final class SettingsTable {
	/** What a row does with a value. The arg is the part of a prefixed key after the underscore, else empty. */
	@FunctionalInterface
	private interface Rule {
		void apply(SettingsDraft d, Target t, String key, String arg, String value);
	}

	private record Row(String key, boolean prefixed, Kind kind, Rule rule) {
		boolean matches(String name) {
			return prefixed ? name.startsWith(key) : name.equals(key);
		}
	}

	private static final Pattern REF = Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)::([A-Za-z_][A-Za-z0-9_]*)");
	private static final Pattern POSITIVE = Pattern.compile("[0-9]+");
	private static final Pattern CALLS = Pattern.compile("([0-9]+)( reuse)?");
	private static final String DOMAIN_SYNTAX = "a range lo..hi or a space-separated list of literals of the type";

	private static final List<Row> ROWS = List.of(
			// the model
			row("init", Kind.MODEL, SettingsTable::init),
			row("invariants", Kind.MODEL, SettingsTable::invariants),
			prefixed("domain_", Kind.MODEL, (d, t, k, a, v) -> typed(d, t, k, a, v, true)),
			prefixed("bound_", Kind.MODEL, (d, t, k, a, v) -> typed(d, t, k, a, v, false)),
			row("checkDeadlock", Kind.MODEL, (d, t, k, a, v) -> {
				if (v.equals("true") || v.equals("false")) {
					d.checkDeadlock = Boolean.parseBoolean(v);
				} else {
					bad(d, t, k, v, "\"true\" or \"false\"");
				}
			}),
			row("view", Kind.MODEL, (d, t, k, a, v) -> reduction(d, t, k, v, false)),
			row("actionConstraint", Kind.MODEL, (d, t, k, a, v) -> reduction(d, t, k, v, true)),
			row("refines", Kind.MODEL, SettingsTable::unsupported),
			// a class
			row("objects", Kind.CLASS, SettingsTable::objects),
			row("step", Kind.CLASS, (d, t, k, a, v) -> {
				if (v.equals("new")) {
					d.classDraft(t).stepNew = true;
				} else {
					bad(d, t, k, v, "\"new\"");
				}
			}),
			row("symmetry", Kind.CLASS, (d, t, k, a, v) -> {
				if (v.equals("true")) {
					d.classDraft(t).symmetry = true;
				} else {
					bad(d, t, k, v, "\"true\"");
				}
			}),
			row("domain", Kind.CLASS, SettingsTable::unsupported),
			row("fair", Kind.CLASS, (d, t, k, a, v) -> fair(v).ifPresentOrElse(f -> {
				d.classDraft(t).fair = f;
				d.classDraft(t).fairValue = v;
			}, () -> bad(d, t, k, v, "\"weak\" or \"strong\""))),
			// an operation without result
			row("step", Kind.OPERATION, SettingsTable::opStep),
			row("calls", Kind.OPERATION, SettingsTable::calls),
			prefixed("param_", Kind.OPERATION, SettingsTable::param),
			row("fair", Kind.OPERATION, (d, t, k, a, v) -> fair(v).ifPresentOrElse(f -> d.opDraft(t).fair = f,
					() -> bad(d, t, k, v, "\"weak\" or \"strong\""))),
			row("angle", Kind.OPERATION, (d, t, k, a, v) -> {
				if (v.equals("true")) {
					d.opDraft(t).angle = true;
				} else {
					bad(d, t, k, v, "\"true\"");
				}
			}),
			row("contract", Kind.OPERATION, SettingsTable::unsupported),
			// a query
			row("property", Kind.QUERY, SettingsTable::property),
			row("leadsTo", Kind.QUERY, SettingsTable::leadsTo),
			// an invariant
			row("at", Kind.INVARIANT, (d, t, k, a, v) -> {
				if (v.equals("quiescent")) {
					d.invariantAt(t, At.QUIESCENT);
				} else {
					bad(d, t, k, v, "\"quiescent\"");
				}
			}),
			row("skip", Kind.INVARIANT, SettingsTable::unsupported));

	private SettingsTable() {
	}

	private static Row row(String key, Kind kind, Rule rule) {
		return new Row(key, false, kind, rule);
	}

	private static Row prefixed(String key, Kind kind, Rule rule) {
		return new Row(key, true, kind, rule);
	}

	/** Hands one key of one element to its row, or refuses it as unknown or on the wrong element. */
	static void apply(SettingsDraft d, Target t, String key, String value) {
		List<Row> named = ROWS.stream().filter(r -> r.matches(key)).toList();
		if (named.isEmpty()) {
			d.refuse(RefusalCode.SETTING_UNKNOWN_KEY, t.element(), key);
			return;
		}
		Optional<Row> here = named.stream().filter(r -> r.kind() == t.kind()).findFirst();
		if (here.isEmpty()) {
			String belongs = named.stream().map(r -> r.kind().text()).collect(Collectors.joining(" or "));
			d.refuse(RefusalCode.SETTING_WRONG_ELEMENT, t.element(), key, t.kind().text(), belongs);
			return;
		}
		Row row = here.get();
		String arg = row.prefixed() ? key.substring(row.key().length()) : "";
		row.rule().apply(d, t, key, arg, value);
	}

	/**
	 * The known key of this element that key names and whose row takes the value: key itself, else a key that is near
	 * to it. For a row with a prefix, only the prefix may differ.
	 */
	static Optional<String> known(MModel model, Target t, String key, String value) {
		Stream<String> near = ROWS.stream().filter(r -> r.kind() == t.kind()).flatMap(r -> {
			if (!r.prefixed()) {
				return near(key, r.key()) ? Stream.of(r.key()) : Stream.empty();
			}
			int n = r.key().length();
			return IntStream.rangeClosed(n - 1, Math.min(n + 1, key.length())).filter(i -> near(key.substring(0, i), r.key()))
					.mapToObj(i -> r.key() + key.substring(i));
		});
		return Stream.concat(Stream.of(key), near).filter(k -> accepts(model, t, k, value)).findFirst();
	}

	/** Whether the two words, in lower case, are equal or differ by one letter or by one swap of two neighbors. */
	static boolean near(String first, String second) {
		String a = first.toLowerCase(Locale.ROOT);
		String b = second.toLowerCase(Locale.ROOT);
		int i = 0;
		while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) {
			i++;
		}
		String x = a.substring(i);
		String y = b.substring(i);
		String dropX = x.isEmpty() ? x : x.substring(1);
		String dropY = y.isEmpty() ? y : y.substring(1);
		boolean swap = x.length() > 1 && y.length() > 1 && x.charAt(0) == y.charAt(1) && x.charAt(1) == y.charAt(0)
				&& x.substring(2).equals(y.substring(2));
		return dropX.equals(dropY) || dropX.equals(y) || x.equals(dropY) || swap;
	}

	/** Whether the plugin would take this key with this value on this element without a refusal. */
	private static boolean accepts(MModel model, Target t, String key, String value) {
		SettingsDraft probe = new SettingsDraft(model);
		if (t.op() != null) {
			probe.operation(t.cls(), t.op());
		}
		apply(probe, t, key, value);
		return !probe.refused();
	}

	// ---- shared helpers ----

	private static void bad(SettingsDraft d, Target t, String key, String value, String expected) {
		d.refuse(RefusalCode.SETTING_BAD_VALUE, t.element(), key, value, expected);
	}

	private static void unsupported(SettingsDraft d, Target t, String key, String arg, String value) {
		d.refuse(RefusalCode.SETTING_UNSUPPORTED, t.element(), key, value);
	}

	private static Optional<Fairness> fair(String value) {
		return switch (value) {
			case "weak" -> Optional.of(Fairness.WEAK);
			case "strong" -> Optional.of(Fairness.STRONG);
			default -> Optional.empty();
		};
	}

	private static boolean isBoolean(MOperation op) {
		return op.hasResultType() && op.resultType().isTypeOfBoolean();
	}

	/** Resolves "Class::name" to an operation of the model, refusing with BAD_VALUE or SETTING_UNRESOLVED. */
	private static Optional<OpRef> resolve(SettingsDraft d, Target t, String key, String value, boolean booleanQuery,
			boolean anyQuery) {
		Matcher m = REF.matcher(value);
		if (!m.matches()) {
			bad(d, t, key, value, "Class::operation, a name of the model");
			return Optional.empty();
		}
		String what = booleanQuery ? "a Boolean query" : anyQuery ? "a query" : "an operation";
		MClass cls = d.model.getClass(m.group(1));
		MOperation op = cls == null ? null : cls.operation(m.group(2), true);
		boolean fits = op != null && (booleanQuery ? isBoolean(op) : !anyQuery || op.hasResultType());
		if (!fits) {
			d.refuse(RefusalCode.SETTING_UNRESOLVED, t.element(), key, value, what + " of the model");
			return Optional.empty();
		}
		return Optional.of(new OpRef(new ClassRef(m.group(1)), m.group(2)));
	}

	private static Optional<BasicType> basic(Type type) {
		if (type.isTypeOfInteger()) {
			return Optional.of(BasicType.INTEGER);
		}
		if (type.isTypeOfString()) {
			return Optional.of(BasicType.STRING);
		}
		if (type.isTypeOfBoolean()) {
			return Optional.of(BasicType.BOOLEAN);
		}
		return Optional.empty();
	}

	private static Optional<FiniteDomain> domain(SettingsDraft d, Target t, String key, BasicType type, String value) {
		Optional<FiniteDomain> parsed = Domains.parse(type, value);
		if (parsed.isEmpty()) {
			bad(d, t, key, value, DOMAIN_SYNTAX + " " + type);
		}
		return parsed;
	}

	// ---- model rows ----

	private static void init(SettingsDraft d, Target t, String key, String arg, String value) {
		resolve(d, t, key, value, false, false).ifPresent(ref -> {
			if (d.model.getClass(ref.cls().name()).operation(ref.name(), true).hasStatement()) {
				d.init = ref;
			} else {
				d.refuse(RefusalCode.SETTING_UNRESOLVED, t.element(), key, value, "an operation with a body");
			}
		});
	}

	private static void invariants(SettingsDraft d, Target t, String key, String arg, String value) {
		if (value.equals("every-state")) {
			return;
		}
		if (value.equals("after-calls") || value.startsWith("after ")) {
			unsupported(d, t, key, arg, value);
			return;
		}
		bad(d, t, key, value, "\"every-state\"");
	}

	/** The rows domain_T (domains true) and bound_T (domains false). */
	private static void typed(SettingsDraft d, Target t, String key, String typeName, String value, boolean domains) {
		Optional<BasicType> type = switch (typeName) {
			case "Integer" -> Optional.of(BasicType.INTEGER);
			case "String" -> Optional.of(BasicType.STRING);
			case "Boolean" -> Optional.of(BasicType.BOOLEAN);
			default -> Optional.empty();
		};
		if (type.isEmpty()) {
			boolean named = d.model.getClass(typeName) != null
					|| d.model.enumTypes().stream().anyMatch(e -> e.name().equals(typeName));
			if (typeName.equals("Real")) {
				unsupported(d, t, key, typeName, value);
			} else if (named) {
				d.refuse(RefusalCode.SETTING_WRONG_ELEMENT, t.element(), key, "a class or enum type",
						"Integer, String or Boolean");
			} else {
				d.refuse(RefusalCode.SETTING_UNKNOWN_KEY, t.element(), key);
			}
			return;
		}
		domain(d, t, key, type.get(), value)
				.ifPresent(dom -> (domains ? d.domains : d.bounds).put(dom.type(), dom));
	}

	private static void reduction(SettingsDraft d, Target t, String key, String value, boolean action) {
		Optional<OpRef> ref = resolve(d, t, key, value, action, !action);
		if (ref.isEmpty()) {
			return;
		}
		if (d.reduction != null) {
			unsupported(d, t, key, "", value);
			return;
		}
		d.reduction = action ? new ActionConstraint(ref.get()) : new View(ref.get());
	}

	// ---- class rows ----

	private static void objects(SettingsDraft d, Target t, String key, String arg, String value) {
		if (POSITIVE.matcher(value).matches()) {
			try {
				int n = Integer.parseInt(value);
				if (n >= 1) {
					d.classDraft(t).objects = n;
					return;
				}
			} catch (NumberFormatException e) {
				// too large for an int: refused below
			}
		}
		bad(d, t, key, value, "an integer of at least 1");
	}

	// ---- operation rows ----

	private static void opStep(SettingsDraft d, Target t, String key, String arg, String value) {
		switch (value) {
			case "call" -> d.opDraft(t).step = true;
			case "new call" -> unsupported(d, t, key, arg, value);
			default -> bad(d, t, key, value, "\"call\"");
		}
	}

	private static void calls(SettingsDraft d, Target t, String key, String arg, String value) {
		Matcher m = CALLS.matcher(value);
		if (m.matches() && m.group(1).length() < 9 && Integer.parseInt(m.group(1)) >= 1) {
			OpDraft op = d.opDraft(t);
			op.calls = true;
			op.records = Integer.parseInt(m.group(1));
			op.reuse = m.group(2) != null;
			return;
		}
		bad(d, t, key, value, "N or \"N reuse\", with N at least 1");
	}

	private static void param(SettingsDraft d, Target t, String key, String name, String value) {
		OpDraft op = d.opDraft(t);
		MOperation operation = op.op;
		Optional<VarDecl> param = java.util.stream.StreamSupport.stream(operation.paramList().spliterator(), false)
				.filter(p -> p.name().equals(name)).findFirst();
		if (param.isEmpty()) {
			d.refuse(RefusalCode.SETTING_UNRESOLVED, t.element(), key, name, "a parameter of the operation");
			return;
		}
		Type type = param.get().type();
		if (type instanceof MapType) {
			op.mapGiven.add(name);
			d.refuse(RefusalCode.MAP_PARAMETER, t.element(), name);
			return;
		}
		Optional<BasicType> basic = basic(type);
		if (basic.isEmpty()) {
			bad(d, t, key, value, "a parameter of type Integer, String or Boolean");
			return;
		}
		domain(d, t, key, basic.get(), value).ifPresent(dom -> op.params.put(name, dom));
	}

	// ---- query rows ----

	private static boolean booleanQuery(SettingsDraft d, Target t, String key) {
		if (isBoolean(t.op())) {
			return true;
		}
		d.refuse(RefusalCode.SETTING_WRONG_ELEMENT, t.element(), key, "a query that is not Boolean", "a Boolean query");
		return false;
	}

	private static void property(SettingsDraft d, Target t, String key, String arg, String value) {
		if (!booleanQuery(d, t, key)) {
			return;
		}
		OpRef query = new OpRef(new ClassRef(t.cls().name()), t.op().name());
		switch (value) {
			case "always" -> d.properties.add(new Always(query));
			case "eventually" -> d.properties.add(new Eventually(query));
			case "infinitelyOften" -> d.properties.add(new InfinitelyOften(query));
			default -> bad(d, t, key, value, "\"always\", \"eventually\" or \"infinitelyOften\"");
		}
	}

	private static void leadsTo(SettingsDraft d, Target t, String key, String arg, String value) {
		if (!booleanQuery(d, t, key)) {
			return;
		}
		MOperation to = t.cls().operation(value, true);
		if (to == null || !isBoolean(to)) {
			d.refuse(RefusalCode.SETTING_UNRESOLVED, t.element(), key, value, "a Boolean query of the model");
			return;
		}
		ClassRef cls = new ClassRef(t.cls().name());
		d.properties.add(new LeadsTo(new OpRef(cls, t.op().name()), new OpRef(cls, value)));
	}
}
