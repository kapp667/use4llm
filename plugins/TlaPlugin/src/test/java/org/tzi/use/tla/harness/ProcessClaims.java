package org.tzi.use.tla.harness;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.Deadlock;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.PropertyViolated;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.State;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.core.CoreTestPort;
import org.tzi.use.tla.core.Program;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Steps;

/**
 * The 9 live claims of U6: processes. A claim runs the plugin's pipeline on a model of the spec and compares TLC's
 * verdict, and the projection of the states it reaches, with the hand-written PlusCal judge (the files of
 * resources/projections, one row per judge state). A process model has one Counter and the processes Inc_1 to Inc_n.
 * The row of a state is the scalars of the Counter, the program counter of each process, and the frames of the process
 * operation, with Undef read as the judge's initial 0. A mutant is killed by TLC's verdict, by a projection that
 * differs from the judge's, or by the refusal that a refusal row asks for. A stage that refuses, or a TLC that fails,
 * fails the run with its message.
 */
public final class ProcessClaims implements Function<CoverageRow, LiveClaim> {
	private static final Pattern CELL = Pattern.compile(":> (-?\\d+|TRUE|FALSE|Undef)");
	private static final Pattern PC = Pattern.compile("Inc_(\\d+) :> \"(\\w+)\"");
	private static final Pattern FRAME = Pattern.compile("Inc_(\\d+) :> (-?\\d+|TRUE|FALSE|Undef)");

	/** The model, its judge and what a row holds. */
	public record Scenario(String model, String judge, List<String> scalars, List<String> frames, int processes) {
	}

	public static final Scenario LOCKED = new Scenario("u9a-locked.use", "u9a-locked.txt", List.of("n", "free"), List.of("t"), 2);
	public static final Scenario GOTO = new Scenario("u9a-goto.use", "u9a-goto.txt", List.of("n"), List.of(), 1);
	public static final Scenario AWAIT = new Scenario("u9a-await.use", "u9a-await.txt", List.of("n", "free"), List.of(), 1);
	public static final Scenario RACE = new Scenario("u9a-race.use", "u9a-race.txt", List.of("n"), List.of("t"), 2);
	public static final Scenario LOOP = new Scenario("u9a-loop.use", "u9a-loop.txt", List.of("n"), List.of("k"), 2);
	public static final Scenario LOOP_DONE = new Scenario("u9a-loop-done.use", "u9a-loop.txt", List.of("n"), List.of("k"), 2);

	public static final String ALL_DONE = "Eventually_Counter_allDone";

	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> {
			return switch (id) {
				case "b-51" -> projects(LOCKED, 17, mutant);
				case "b-50" -> projects(GOTO, 10, mutant);
				case "b-52" -> deadlocks(AWAIT, mutant);
				case "b-24" -> projects(RACE, 13, mutant);
				case "b-18" -> projects(LOOP_DONE, 25, mutant);
				case "b-17" -> propertyViolated("u9a-loop-done-unfair.use", ALL_DONE, mutant);
				case "b-47" -> refused("refuse-late-await.use", RefusalCode.AWAIT_NOT_FIRST, "Inc::run", mutant);
				case "b-53" -> wholeRefusal("refuse-spawn.use", RefusalCode.LATE_PROCESS_CREATION, "Counter::spawn", mutant);
				case "b-54" -> wholeRefusal("refuse-noinit.use", RefusalCode.PROCESS_WITHOUT_INIT, "Inc::run", mutant);
				default -> throw new IllegalStateException("no scenario for " + id);
			};
		};
	}

	public static LoweredModel lowered(String file) {
		return ClaimModels.lowered(ClaimModels.handoverText("b/" + file), new NoConstants());
	}

	/** TLC's verdict on the plugin's spec of the model. A refusal, a TLC failure or a timeout fails with its message and is no verdict. */
	public static TlcVerdict verdict(String file, Optional<Mutation> mutant) {
		return StepRun.checked(lowered(file), mutant);
	}

	private static boolean projects(Scenario s, long distinct, Optional<Mutation> mutant) {
		return verdict(s.model(), mutant) instanceof NoError ok && ok.distinct() == distinct && rows(s, ok).equals(judge(s));
	}

	/** The verdict is a deadlock, and its trace holds the judge's states: the run has two, and the trace is all of them. */
	private static boolean deadlocks(Scenario s, Optional<Mutation> mutant) {
		return verdict(s.model(), mutant) instanceof Deadlock d && rows(s, d.trace()).equals(judge(s));
	}

	private static boolean propertyViolated(String file, String name, Optional<Mutation> mutant) {
		return verdict(file, mutant) instanceof PropertyViolated v && v.names().equals(java.util.List.of(name));
	}

	/** Every refusal of the model: those of the read stage, or else those of the plan. Empty when both stages accept it. */
	public static List<Refusal> refusals(String file, Set<RefusalCode> disabled) {
		Outcome<LoweredModel> read = Steps.read(Models.compile(ClaimModels.handoverText("b/" + file)), new NoConstants(), disabled);
		if (read instanceof Refused<LoweredModel> refused) {
			return refused.refusals().toList();
		}
		Outcome<Program> planned = CoreTestPort.plan(((Ok<LoweredModel>) read).value(), disabled);
		return planned instanceof Refused<Program> refused ? refused.refusals().toList() : List.of();
	}

	/** A refusal of the read stage or, when it accepts the model, of the plan: ModelAnalysis refusals stay whole-model refusals. */
	private static boolean wholeRefusal(String file, RefusalCode code, String element, Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		return refusals(file, disabled).stream().anyMatch(r -> r.code() == code && r.site().element().equals(element));
	}

	private static boolean refused(String file, RefusalCode code, String element, Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		return Removal.removed(Steps.read(Models.compile(ClaimModels.handoverText("b/" + file)), new NoConstants(), disabled), code, element);
	}

	/** The judge's rows of the scenario, as the PlusCal judge of the spec prints them (see resources/projections). */
	public static Set<String> judge(Scenario s) {
		return new TreeSet<>(Env.resource("projections/" + s.judge()).lines().filter(l -> !l.isBlank()).toList());
	}

	/** The rows of the states that TLC reached, over the states where the Counter exists. */
	public static Set<String> rows(Scenario s, NoError ok) {
		return rows(s, ok.graph().orElseThrow(() -> new AssertionError("TLC gave no state graph")).states().values());
	}

	public static Set<String> rows(Scenario s, Collection<State> states) {
		Set<String> rows = new TreeSet<>();
		for (State state : states) {
			if (state.values().get("Counter").equals("{}")) {
				continue;
			}
			rows.add(row(s, state));
		}
		return rows;
	}

	/** The row of one state: the scalars of the Counter, then pc, then each frame, each as the judge's row prints it. */
	public static String row(Scenario s, State state) {
		List<String> parts = new ArrayList<>();
		for (String attr : s.scalars()) {
			Matcher m = CELL.matcher(state.values().get("Counter_" + attr));
			if (!m.find()) {
				throw new AssertionError("no value in Counter_" + attr + " = " + state.values().get("Counter_" + attr));
			}
			parts.add(attr + "=" + m.group(1));
		}
		parts.add("pc=" + String.join(",", perProcess(PC, state.values().get("Inc_run_pc"), s.processes(), false)));
		for (String frame : s.frames()) {
			parts.add(frame + "=" + String.join(",", perProcess(FRAME, state.values().get("Inc_run_" + frame), s.processes(), true)));
		}
		return String.join(" ", parts);
	}

	/** The value of each process in the order of its index. A frame reads Undef as 0. */
	private static List<String> perProcess(Pattern pattern, String value, int n, boolean frame) {
		TreeMap<Integer, String> byIndex = new TreeMap<>();
		Matcher m = pattern.matcher(value);
		while (m.find()) {
			byIndex.put(Integer.parseInt(m.group(1)), frame && m.group(2).equals("Undef") ? "0" : m.group(2));
		}
		if (byIndex.size() != n) {
			throw new AssertionError("expected " + n + " processes in " + value);
		}
		return List.copyOf(byIndex.values());
	}
}
