package org.tzi.use.tla.harness;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.State;
import org.tzi.use.tla.core.CoreTestPort;
import org.tzi.use.tla.core.Program;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Steps;

/**
 * The 3 live claims of U8: procedure calls in processes. b-55 runs the plugin's spec of u9b-proc.use and compares TLC's
 * state count and the row of every reached state with the hand-written PlusCal judge Proc.tla. b-57 and b-58 refuse a
 * recursive procedure and a labelled operation with a result type. A row holds the scalars of the object, then for each
 * process its program counter, the return pcs of its stack and the frame variables of the procedures. A frame that is not
 * set reads as the judge's initial value. A mutant is killed by a count or a row that differs from the judge's, or by the
 * refusal that a refusal row asks for. A stage that refuses, or a TLC that fails, fails the run with its message.
 */
public final class ProcedureClaims implements Function<CoverageRow, LiveClaim> {
	private static final Pattern RETURN_PC = Pattern.compile("pc \\|-> \"(\\w+)\"");
	private static final Pattern SCALAR = Pattern.compile(":> (-?\\d+|TRUE|FALSE|Undef)");

	/** One frame variable: its name in the judge, its name in the generated spec, and what an unset value reads as. */
	public record Frame(String judgeVar, String generatedVar, String unset) {
	}

	/**
	 * A model and its judge. pool is the process class and process its operation (Inc, run: the generated variables
	 * Inc_run_pc and Inc_run_stack). judgeKey is the quoted name of a judge process, without its index.
	 */
	public record Scenario(String model, String judge, int distinct, String object, List<String> scalars, String pool, String process,
			String judgeKey, List<Frame> frames) {
	}

	public static final Scenario PROC = new Scenario("u9b-proc.use", "Proc", 39, "Lock", List.of("n", "free"), "Inc", "run", "p",
			List.of(new Frame("k", "Inc_run_Lock_add_k", "_"), new Frame("t", "Inc_run_Lock_add_t", "0")));

	public static final Scenario NEST = new Scenario("nest.use", "Nest", 196, "C", List.of("n"), "P", "run", "p",
			List.of(new Frame("k", "P_run_C_inner_k", "_"), new Frame("k2", "P_run_C_outer_k", "_"), new Frame("j", "P_run_j", "0")));

	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> switch (id) {
			case "b-55" -> projects(PROC, mutant);
			case "b-57" -> refused("refuse-recursive-procedure.use", RefusalCode.RECURSIVE_PROCEDURE, "Lock::rec", mutant);
			case "b-58" -> removed("refuse-procedure-result.use", RefusalCode.PROCEDURE_RESULT, "Lock::f", mutant);
			default -> throw new IllegalStateException("no scenario for " + id);
		};
	}

	/** The lowered model of a scenario: the handover model b/u9b-proc.use, or a model of this unit under resources/models. */
	public static LoweredModel lowered(Scenario s) {
		String text = s.model().equals("u9b-proc.use") ? ClaimModels.handoverText("b/" + s.model()) : Env.resource("models/" + s.model());
		return ClaimModels.lowered(text, new NoConstants());
	}

	private static boolean projects(Scenario s, Optional<Mutation> mutant) {
		return StepRun.checked(lowered(s), mutant) instanceof NoError ok && ok.distinct() == s.distinct()
				&& generatedRows(s, ok).equals(judgeRows(s));
	}

	private static boolean removed(String file, RefusalCode code, String element, Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		return Removal.removed(Steps.read(Models.compile(ClaimModels.handoverText("b/" + file)), new NoConstants(), disabled), code, element);
	}

	private static boolean refused(String file, RefusalCode code, String element, Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		return ProcessClaims.refusals(file, disabled).stream().anyMatch(r -> r.code() == code && r.site().element().equals(element));
	}

	/** Every refusal of a model text: those of the read stage, or else those of the plan. Empty when both stages accept it. */
	public static List<Refusal> refusalsOf(String useText, Set<RefusalCode> disabled) {
		Outcome<LoweredModel> read = Steps.read(Models.compile(useText), new NoConstants(), disabled);
		if (read instanceof Refused<LoweredModel> refused) {
			return refused.refusals().toList();
		}
		Outcome<Program> planned = CoreTestPort.plan(((Ok<LoweredModel>) read).value(), disabled);
		return planned instanceof Refused<Program> refused ? refused.refusals().toList() : List.of();
	}

	/** The rows of the judge's reachable states, from TLC's dump of the hand-written module. */
	public static Set<String> judgeRows(Scenario s) {
		ChoiceJudges.Judged judged = ChoiceJudges.judge(s.judge());
		Set<String> rows = new TreeSet<>();
		Pattern key = Pattern.compile("\\b" + s.judgeKey() + "(\\d+) \\|-> ");
		for (Map<String, String> state : judged.states()) {
			List<String> parts = new ArrayList<>();
			for (String scalar : s.scalars()) {
				parts.add(scalar + "=" + state.get(scalar));
			}
			parts.add("pc=" + join(perProcess(key, state.get("pc"))));
			parts.add("stack=" + stack(perProcess(key, state.get("stack"))));
			for (Frame f : s.frames()) {
				parts.add(f.judgeVar() + "=" + join(perProcess(key, state.get(f.judgeVar())).stream().map(v -> read(f, v)).toList()));
			}
			rows.add(String.join(" ", parts));
		}
		return rows;
	}

	/** The rows of the states that TLC reached on the generated spec, over the states where the object exists. */
	public static Set<String> generatedRows(Scenario s, NoError ok) {
		return generatedRows(s, ok.graph().orElseThrow(() -> new AssertionError("TLC gave no state graph")).states().values());
	}

	public static Set<String> generatedRows(Scenario s, Collection<State> states) {
		Pattern key = Pattern.compile("(?:Object_)?" + s.pool() + "_(\\d+) :> ");
		String base = s.pool() + "_" + s.process();
		Set<String> rows = new TreeSet<>();
		for (State state : states) {
			if (state.values().get(s.object()).equals("{}")) {
				continue;
			}
			List<String> parts = new ArrayList<>();
			for (String scalar : s.scalars()) {
				String value = state.values().get(s.object() + "_" + scalar);
				Matcher m = SCALAR.matcher(String.valueOf(value));
				if (!m.find()) {
					throw new AssertionError("no value in " + s.object() + "_" + scalar + " = " + value);
				}
				parts.add(scalar + "=" + m.group(1));
			}
			parts.add("pc=" + join(perProcess(key, state.values().get(base + "_pc"))));
			parts.add("stack=" + stack(perProcess(key, state.values().get(base + "_stack"))));
			for (Frame f : s.frames()) {
				parts.add(f.judgeVar() + "=" + join(perProcess(key, state.values().get(f.generatedVar())).stream().map(v -> read(f, v)).toList()));
			}
			rows.add(String.join(" ", parts));
		}
		return rows;
	}

	/** A frame value as the judge reads it: an unset frame (Undef, or the judge's model value) is the initial value. */
	private static String read(Frame f, String value) {
		return value.equals("Undef") || value.equals("defaultInitValue") ? f.unset() : value;
	}

	/** The value of each process in the order of its index: the text between its key and the next key. */
	private static List<String> perProcess(Pattern key, String value) {
		if (value == null) {
			throw new AssertionError("a variable is missing from the state");
		}
		Matcher m = key.matcher(value);
		List<int[]> starts = new ArrayList<>();
		while (m.find()) {
			starts.add(new int[] {Integer.parseInt(m.group(1)), m.start(), m.end()});
		}
		if (starts.isEmpty()) {
			throw new AssertionError("no process in " + value);
		}
		TreeMap<Integer, String> byIndex = new TreeMap<>();
		for (int i = 0; i < starts.size(); i++) {
			int end = i + 1 < starts.size() ? starts.get(i + 1)[1] : value.length();
			String cell = value.substring(starts.get(i)[2], end).strip().replaceAll("\\s*(@@|,)$", "");
			if (i + 1 == starts.size() && (cell.endsWith(")") || cell.endsWith("]"))) {
				cell = cell.substring(0, cell.length() - 1);
			}
			byIndex.put(starts.get(i)[0], cell.strip());
		}
		return List.copyOf(byIndex.values());
	}

	/** The return pcs of each stack, head first, one group per process. */
	private static String stack(List<String> cells) {
		List<String> groups = new ArrayList<>();
		for (String cell : cells) {
			List<String> pcs = new ArrayList<>();
			Matcher m = RETURN_PC.matcher(cell);
			while (m.find()) {
				pcs.add(m.group(1));
			}
			groups.add(pcs.isEmpty() ? "-" : String.join("/", pcs));
		}
		return String.join(",", groups);
	}

	private static String join(List<String> cells) {
		return String.join(",", cells.stream().map(c -> c.replace("\"", "")).toList());
	}
}
