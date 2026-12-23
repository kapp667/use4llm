package org.tzi.use.tla.core;

import java.util.ArrayList;
import java.util.HashSet;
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
	/** Names that the module itself defines. */
	private static final Set<String> OWN = Set.of("Init", "Next", "Spec", "vars", "Undef", "FirstFree", "UOr", "UAnd", "UNot", "UXor",
			"UseDiv", "UseMod", "AnyOf", "UsePow", "UseSubSeq", "SortByKeys", "MapGet", "BagOf", "BagCount", "BagSize", "BagUnion",
			"PowersetGuard", "FunsOver", "FunctionsGuard");
	/** The words that SANY reads as a token of their own, in tla2sany.parser.TLAplusParserConstants, and its four built-in names. */
	private static final Set<String> KEYWORDS = Set.of("ACTION", "ASSUME", "ASSUMPTION", "AXIOM", "BOOLEAN", "BY", "CASE", "CHOOSE",
			"CONSTANT", "CONSTANTS", "COROLLARY", "DEF", "DEFINE", "DEFS", "DOMAIN", "ELSE", "ENABLED", "EXCEPT", "EXTENDS", "FALSE", "HAVE",
			"HIDE", "IF", "IN", "INSTANCE", "LAMBDA", "LEMMA", "LET", "LOCAL", "MODULE", "NEW", "OBVIOUS", "OMITTED", "ONLY", "OTHER", "PICK",
			"PROOF", "PROPOSITION", "PROVE", "QED", "RECURSIVE", "STATE", "STRING", "SUBSET", "SUFFICES", "TAKE", "TEMPORAL", "THEN",
			"THEOREM", "TRUE", "UNCHANGED", "UNION", "USE", "VARIABLE", "VARIABLES", "WITH", "WITNESS");
	/** The words that end a list of names in the cfg: tlc2.tool.impl.ModelConfig.ALL_KEYWORDS. TLC skips an invariant with such a name. */
	private static final Set<String> CFG_KEYWORDS = Set.of("ACTION_CONSTRAINT", "ACTION_CONSTRAINTS", "ALIAS", "CHECK_DEADLOCK", "CONSTANT",
			"CONSTANTS", "CONSTRAINT", "CONSTRAINTS", "INIT", "INVARIANT", "INVARIANTS", "NEXT", "POSTCONDITION", "POSTCONDITIONS",
			"PROPERTIES", "PROPERTY", "SPECIFICATION", "SYMMETRY", "VIEW", "_PERIODIC", "_POSSIBLE", "_RL_REWARD");
	/** The keywords that SANY does not read as the name of a module. It reads the others. */
	private static final Set<String> NO_MODULE = Set.of("ASSUMPTION", "AXIOM", "COROLLARY", "LEMMA", "PROPOSITION", "THEOREM");
	/** Operators of the extended modules, and the bound variables of the emitted text. */
	private static final Set<String> LIBRARY = Set.of("Int", "Nat", "Seq", "Len", "Append", "Head", "Tail", "SubSeq", "SelectSeq",
			"Cardinality", "IsFiniteSet", "Print", "PrintT", "Assert", "JavaTime", "TLCGet", "TLCSet", "ToString", "Permutations",
			"SortSeq", "RandomElement", "Any", "STRING", "TLCEval", "self", "i", "j", "o", "x", "y");

	public Names {
		top = Map.copyOf(top);
	}

	/** The identifiers that no other name of the module may be: those of the model, and those that TLA+ or the module defines. */
	Set<String> taken() {
		Set<String> all = new HashSet<>(top.keySet());
		all.addAll(OWN);
		all.addAll(KEYWORDS);
		all.addAll(LIBRARY);
		all.add("r");
		return all;
	}

	/** The name without the $ that USE allows at its start and TLA+ does not. No USE name has a digit there. */
	static String plain(String name) {
		return name.replace('$', '0');
	}

	/** The record field of a tuple part. */
	static String field(String part) {
		return identifier(part) ? part : "1f" + plain(part);
	}

	/** The cfg reads the name of an operator or a constant as a name. */
	static boolean inCfg(String name) {
		return !CFG_KEYWORDS.contains(name);
	}

	/** TLA+ reads the text as one identifier. */
	private static boolean identifier(String s) {
		return word(s) && !KEYWORDS.contains(s);
	}

	private static boolean word(String s) {
		return s.matches("\\w*[A-Za-z]\\w*") && !s.startsWith("WF_") && !s.startsWith("SF_");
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
		// The steps of the call records and of the processes have the parameter r.
		boolean records = m.actions().stream().anyMatch(a -> a instanceof Ir.CallRecords || a instanceof Ir.Processes);
		Registry reg = new Registry(top, refusals, records);
		if (!word(m.useName()) || NO_MODULE.contains(m.useName())) {
			reg.reserved(m.useName(), "model " + m.useName());
		}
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
			String element = inv.context().name() + "::" + inv.name();
			if (inCfg(inv.name())) {
				reg.add(inv.name(), element, inv.name(), true);
			} else {
				reg.reserved(inv.name(), element);
			}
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

	private record Registry(Map<String, String> top, List<Refusal> refusals, boolean records) {
		void reserved(String ident, String element) {
			refusals.add(Refusal.of(RefusalCode.NAME_RESERVED, Site.of(element), element + " has the reserved name " + ident));
		}

		void add(String ident, String element, String raw, boolean checkRaw) {
			boolean reserved = !identifier(ident) || OWN.contains(ident) || LIBRARY.contains(ident) || (records && ident.equals("r"));
			if (reserved || (checkRaw && OWN.contains(raw))) {
				reserved(ident, element);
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
