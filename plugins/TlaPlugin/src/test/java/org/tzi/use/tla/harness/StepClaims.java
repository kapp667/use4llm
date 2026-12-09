package org.tzi.use.tla.harness;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.tzi.use.tla.api.AssumptionFalse;
import org.tzi.use.tla.api.Edge;
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.State;
import org.tzi.use.tla.api.StateGraph;
import org.tzi.use.tla.api.StateId;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.read.ReadTestPort;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.UseShell;

/**
 * The 12 live claims of U3. Each claim runs the plugin's pipeline (StepRun) and compares the result with USE's own
 * answer, read through the real shell, or with the value of the claim's predicate. A mutant changes the plan or
 * disables a rule. The claim must fail on it.
 */
public final class StepClaims implements Function<CoverageRow, LiveClaim> {
	private static final Pattern MAP_VALUE = Pattern.compile("^\\(\\w+_1 :> (.*)\\)$");

	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> {
			try {
				return switch (id) {
					case "b-3" -> b3(mutant);
					case "b-4" -> b4(mutant);
					case "b-5" -> b5(mutant);
					case "b-12", "b-13", "b-14" -> successors(mutant);
					case "b-15" -> refused(mutant, "OUTPUT_STATEMENT", "op_print");
					case "b-16" -> refused(mutant, "UNLABELLED_WHILE", "op_while_unlabelled");
					case "b-29" -> b29(mutant);
					case "b-33" -> b33(mutant);
					case "b-34" -> b34(mutant);
					case "b-36" -> b36(mutant);
					default -> throw new IllegalStateException("no scenario for " + id);
				};
			} catch (org.opentest4j.AssertionFailedError e) {
				if (mutant.isEmpty()) {
					throw e;
				}
				return false; // a mutant's stage refused, or its model has no object: the claim does not hold on it
			}
		};
	}

	// ---- the claims on the constants model ----

	private static boolean b3(Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = StepRun.verdict(ClaimModels.constProbe(3, 1, 2), mutant);
		if (verdict.isEmpty() || !(verdict.get() instanceof NoError ok) || ok.graph().isEmpty()) {
			return false;
		}
		Set<String> values = new HashSet<>();
		for (State s : ok.graph().get().states().values()) {
			if (cell(s, "Counter", "Counter_n") != null) {
				values.add(cell(s, "Counter", "Counter_n"));
			}
		}
		return values.equals(Set.of("0", "1", "2", "3"));
	}

	private static boolean b4(Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = StepRun.verdict(ClaimModels.constProbe(4, 1, 2), mutant);
		return verdict.isPresent() && verdict.get() instanceof InvariantViolated v && v.name().equals("Listed")
				&& "3".equals(cell(v.trace().get(v.trace().size() - 1), "Counter", "Counter_n"));
	}

	private static boolean b5(Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = StepRun.verdict(ClaimModels.constProbe(0), mutant);
		return verdict.isPresent() && verdict.get().equals(new AssumptionFalse("Positive"));
	}

	/** The value of the attribute of the one live object, as TLC prints it, or null when the class has no live object. */
	private static String cell(State state, String liveVar, String attrVar) {
		String live = state.values().get(liveVar);
		String attr = state.values().get(attrVar);
		if (live == null || attr == null || live.equals("{}")) {
			return null;
		}
		Matcher m = MAP_VALUE.matcher(attr.trim());
		return m.matches() ? m.group(1) : null;
	}

	// ---- b-12 to b-14: the successors of every call step, against USE ----

	private static final List<String> VARS = List.of("C_n", "C_b", "C_str", "C_q", "C_st");
	private static final List<String> OPS = List.of("op_assign", "op_if_else", "op_empty_statement", "op_write_b");
	private static final Map<String, String> VARIANT_OF = Map.of("b-12", "write", "b-13", "swap", "b-14", "zero");

	private static boolean successors(Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = StepRun.verdict(ClaimModels.copy("base"), mutant.isPresent() ? mutant : Optional.empty());
		if (verdict.isEmpty() || !(verdict.get() instanceof NoError ok) || ok.graph().isEmpty()) {
			return false;
		}
		StateGraph graph = ok.graph().get();
		Map<StateId, List<String>> live = new java.util.LinkedHashMap<>();
		graph.states().forEach((id, s) -> {
			if (s.values().get("C") != null && !s.values().get("C").equals("{}")) {
				live.put(id, VARS.stream().map(v -> norm(inner(s.values().get(v)))).toList());
			}
		});
		Set<String> sources = live.values().stream().map(Object::toString).collect(Collectors.toSet());
		Set<String> tlc = new HashSet<>();
		for (Edge e : graph.edges()) {
			if (live.containsKey(e.from()) && live.containsKey(e.to())) {
				tlc.add(live.get(e.from()) + "->" + live.get(e.to()));
			}
		}
		Set<String> use = useSuccessors(live.values().stream().distinct().toList());
		return use.equals(tlc) && !sources.isEmpty();
	}

	/** USE's states after each call step, from each source state: "[source]->[target]". The shell runs all in one batch. */
	private static Set<String> useSuccessors(List<List<String>> sources) {
		Path spec = write(Env.resource("models/probe-soil-steps.use"), "steps.use");
		List<String> commands = new ArrayList<>();
		int k = 0;
		for (List<String> source : sources) {
			for (String op : OPS) {
				String c = "c" + k++;
				commands.add("!create " + c + " : C");
				commands.add("!" + c + ".n := " + source.get(0));
				commands.add("!" + c + ".b := " + source.get(1));
				commands.add("!" + c + ".str := " + source.get(2).replace('"', '\''));
				commands.add("!" + c + ".q := " + source.get(3).replace("[", "Sequence{").replace("]", "}"));
				commands.add("!" + c + ".st := Set" + source.get(4));
				commands.add("!" + c + "." + op + "()");
				for (String v : List.of("n", "b", "str", "q", "st")) {
					commands.add("?" + c + "." + v);
				}
			}
		}
		var run = UseShell.run(Env.tempDir("steps-use"), Optional.of(spec), false, commands.toArray(String[]::new));
		List<String> answers = run.lines().stream().filter(l -> l.startsWith("-> ")).map(StepClaims::useValue).toList();
		if (answers.size() != sources.size() * OPS.size() * 5) {
			throw new IllegalStateException("USE answered " + answers.size() + " queries:\n" + run.transcript());
		}
		Set<String> out = new HashSet<>();
		int at = 0;
		for (List<String> source : sources) {
			for (int i = 0; i < OPS.size(); i++) {
				out.add(source + "->" + answers.subList(at, at + 5));
				at += 5;
			}
		}
		return out;
	}

	private static String useValue(String line) {
		String value = line.substring(3);
		value = value.substring(0, value.lastIndexOf(" : "));
		return norm(value);
	}

	/** TLC and USE print the same value differently. Both become one text: [1,2] for a sequence, {1,2} for a set, "a" for a string. */
	private static String norm(String value) {
		return value.replace("Sequence{", "[").replace("<<", "[").replace(">>", "]").replace("Set{", "{").replace("'", "\"")
				.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT).replaceAll("^\\{(.*)\\}$", "{$1}")
				.replaceAll("\\[([^\\]{}]*)\\}", "[$1]");
	}

	private static String inner(String mapped) {
		Matcher m = MAP_VALUE.matcher(mapped.trim());
		if (!m.matches()) {
			throw new IllegalStateException("no function value: " + mapped);
		}
		return m.group(1);
	}

	// ---- b-15 and b-16: the refusal, and no spec file ----

	private static boolean refused(Optional<Mutation> mutant, String code, String element) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule r ? Set.of(r.code()) : Set.of();
		Outcome<LoweredModel> out = ReadTestPort.read(Optional.of(Models.compile(Env.model("b/probe-soil.use"))), new NoConstants(), disabled);
		boolean refusal = out instanceof Refused<LoweredModel> refused && refused.refusals().toList().stream()
				.anyMatch(r -> r.code().name().equals(code) && (r.site().element().equals(element) || r.site().element().endsWith("::" + element)));
		if (mutant.isPresent()) {
			return refusal;
		}
		Path cwd = Env.tempDir("claim-" + code);
		var run = UseShell.run(cwd, Optional.of(Env.model("b/probe-soil.use")), false, "tla out");
		boolean line = run.lines().stream().anyMatch(l -> l.contains("tla: " + code + " ") && l.contains(element));
		try (var files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : java.util.stream.Stream.<Path>empty()) {
			return refusal && line && files.noneMatch(p -> p.toString().endsWith(".tla") || p.toString().endsWith(".cfg"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	// ---- b-29, b-33, b-34, b-36 ----

	private static boolean b29(Optional<Mutation> mutant) {
		Optional<TlcVerdict> three = StepRun.verdict(ClaimModels.clock(3, true), mutant);
		Optional<TlcVerdict> two = StepRun.verdict(ClaimModels.clock(2, true), mutant);
		return three.isPresent() && three.get() instanceof NoError && two.isPresent()
				&& two.get() instanceof InvariantViolated v && v.name().equals("deadline");
	}

	private static boolean b34(Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = StepRun.verdict(ClaimModels.assertHolds(), mutant);
		return verdict.isPresent() && verdict.get() instanceof NoError;
	}

	private static boolean b36(Optional<Mutation> mutant) {
		Path spec = write(ClaimModels.handoverText("b/u3a-undef.use"), "undef.use");
		var run = UseShell.run(Env.tempDir("b36"), Optional.of(spec), false, "!create c : Counter", "!c.probe()");
		boolean useFails = run.transcript().contains("Assertion") && run.transcript().contains("undefined");
		Optional<TlcVerdict> verdict = StepRun.verdict(ClaimModels.undef(), mutant);
		return useFails && verdict.isPresent() && verdict.get() instanceof EvaluationError e && e.message().contains("Counter::probe: assertion");
	}

	private static boolean b33(Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = StepRun.verdict(ClaimModels.init(), mutant);
		if (verdict.isEmpty() || !(verdict.get() instanceof NoError ok) || ok.graph().isEmpty()) {
			return false;
		}
		StateGraph graph = ok.graph().get();
		if (graph.initial().size() != 1) {
			return false;
		}
		State s = graph.states().get(graph.initial().iterator().next());
		String tlc = List.of(count(s, "World"), count(s, "Person"), count(s, "Account"), cellOf(s, "Person_name", "Person_1"),
				cellOf(s, "Account_balance", "Account_1"), pairs(s, "Holds")).toString();
		Path spec = write(ClaimModels.handoverText("b/e3-init.use"), "init.use");
		var run = UseShell.run(Env.tempDir("b33"), Optional.of(spec), false, "!create w : World", "!w.setup()",
				"?World.allInstances()->size()", "?Person.allInstances()->size()", "?Account.allInstances()->size()",
				"?Person.allInstances()->any(true).name", "?Account.allInstances()->any(true).balance",
				"?Person.allInstances()->any(true).account->size()");
		List<String> a = run.lines().stream().filter(l -> l.startsWith("-> ")).map(StepClaims::useValue).toList();
		if (a.size() != 6) {
			throw new IllegalStateException("USE answered " + a.size() + " queries:\n" + run.transcript());
		}
		return tlc.replace(" ", "").equals(a.toString().replace(" ", ""));
	}

	private static String count(State s, String var) {
		String v = s.values().getOrDefault(var, "{}");
		return String.valueOf(Pattern.compile("[A-Za-z]+_\\d+").matcher(v).results().count());
	}

	/** The number of link ends of one object, as USE's navigation size counts them: one per pair of the association. */
	static String pairs(State s, String var) {
		return String.valueOf(Pattern.compile("<<").matcher(s.values().getOrDefault(var, "{}")).results().count());
	}

	private static String cellOf(State s, String var, String object) {
		Matcher m = Pattern.compile(Pattern.quote(object) + " :> (\"[^\"]*\"|-?\\d+|Undef)").matcher(s.values().getOrDefault(var, ""));
		return m.find() ? norm(m.group(1)) : "none";
	}

	private static Path write(String text, String name) {
		try {
			Path file = Env.tempDir("model").resolve(name);
			Files.writeString(file, text);
			return file;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
