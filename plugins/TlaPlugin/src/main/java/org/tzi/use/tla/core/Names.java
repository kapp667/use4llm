package org.tzi.use.tla.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Site;

/** The identifiers that the module defines at its top level, each with the USE element it comes from. Never renames. */
public record Names(Map<String, String> top) {
	/** Names that the module itself defines, and every TLA+ keyword. */
	private static final Set<String> OWN = Set.of("Init", "Next", "Spec", "vars", "Undef", "FirstFree", "UOr", "UAnd", "UNot");
	private static final Set<String> KEYWORDS = Set.of("ASSUME", "ASSUMPTION", "AXIOM", "BOOLEAN", "CASE", "CHOOSE", "CONSTANT",
			"CONSTANTS", "COROLLARY", "DOMAIN", "ELSE", "ENABLED", "EXCEPT", "EXTENDS", "FALSE", "IF", "IN", "INSTANCE", "LEMMA", "LET",
			"LOCAL", "MODULE", "OTHER", "SUBSET", "THEN", "THEOREM", "TRUE", "UNCHANGED", "UNION", "VARIABLE", "VARIABLES", "WITH");
	/** Operators of the extended modules, and the bound variables of the emitted text. */
	private static final Set<String> LIBRARY = Set.of("Int", "Nat", "Seq", "Len", "Append", "Head", "Tail", "SubSeq", "SelectSeq",
			"Cardinality", "IsFiniteSet", "Print", "PrintT", "Assert", "JavaTime", "TLCGet", "TLCSet", "ToString", "Permutations",
			"SortSeq", "RandomElement", "Any", "STRING", "self", "i", "j", "o", "x", "y");

	public Names {
		top = Map.copyOf(top);
	}

	static String pool(String cls) {
		return cls + "_Pool";
	}

	static String poolValue(String cls, int i) {
		return cls + "_" + i;
	}

	static String attr(Ir.AttrRef a) {
		return a.cls().name() + "_" + a.name();
	}

	static String create(String cls) {
		return cls + "_new";
	}

	static String call(String cls, String op) {
		return cls + "_" + op;
	}

	static String mult(String assoc, String role) {
		return assoc + "_" + role + "_mult";
	}

	/** True when the end needs a check: an upper bound, or a lower bound above 0. */
	static boolean bounded(Ir.End end) {
		return end.mult().upper().isPresent() || end.mult().lower() > 0;
	}

	/** The identifiers of the model, or the refusals for a reserved name and for two elements with one identifier. */
	static Result of(Ir.Model m) {
		Map<String, String> top = new LinkedHashMap<>();
		List<Refusal> refusals = new ArrayList<>();
		Registry reg = new Registry(top, refusals);
		for (Ir.Pool p : m.state().pools()) {
			String c = p.cls().name();
			reg.add(c, c, c, true);
			reg.add(pool(c), "pool of " + c, c, false);
			for (int i = 1; i <= p.size().value(); i++) {
				reg.add(poolValue(c, i), "pool value " + i + " of " + c, c, false);
			}
		}
		for (Ir.AttrVar a : m.state().attrs()) {
			reg.add(attr(a.attr()), a.attr().toString(), a.attr().name(), true);
		}
		for (Ir.AssocVar a : m.state().assocs()) {
			reg.add(a.name(), a.name(), a.name(), true);
		}
		m.constants().forEach(c -> reg.add(c.name(), c.name(), c.name(), true));
		m.assumes().forEach(a -> reg.add(a.name(), a.name(), a.name(), true));
		for (Ir.Invariant inv : m.invariants()) {
			reg.add(inv.name(), inv.context().name() + "::" + inv.name(), inv.name(), true);
		}
		for (Ir.Action action : m.actions()) {
			if (action instanceof Ir.CreateStep s) {
				reg.add(create(s.cls().name()), s.cls().name() + "::new", s.cls().name(), false);
			} else if (action instanceof Ir.CallStep s) {
				reg.add(call(s.op().cls().name(), s.op().name()), s.op().toString(), s.op().name(), true);
			}
		}
		for (Ir.AssocVar a : m.state().assocs()) {
			for (Ir.End end : List.of(a.first(), a.second())) {
				if (bounded(end)) {
					reg.add(mult(a.name(), end.role()), a.name() + "::" + end.role(), end.role(), false);
				}
			}
		}
		return new Result(new Names(top), refusals);
	}

	/** The names, and the refusals found while making them. */
	record Result(Names names, List<Refusal> refusals) {
	}

	private record Registry(Map<String, String> top, List<Refusal> refusals) {
		void add(String ident, String element, String raw, boolean checkRaw) {
			boolean reserved = OWN.contains(ident) || KEYWORDS.contains(ident) || LIBRARY.contains(ident);
			if (checkRaw) {
				reserved = reserved || OWN.contains(raw) || KEYWORDS.contains(raw);
			}
			if (reserved) {
				refusals.add(Refusal.of(RefusalCode.NAME_RESERVED, Site.of(element), element + " has the reserved name " + ident));
				return;
			}
			String previous = top.putIfAbsent(ident, element);
			if (previous != null && !previous.equals(element)) {
				refusals.add(Refusal.of(RefusalCode.NAME_CLASH, Site.of(element),
						previous + " and " + element + " both map to " + ident));
			}
		}
	}
}
