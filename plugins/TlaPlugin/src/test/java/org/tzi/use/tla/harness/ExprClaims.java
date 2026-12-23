package org.tzi.use.tla.harness;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.core.CoreTestPort;
import org.tzi.use.tla.core.Program;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Steps;

/**
 * The 14 live claims of U11. a-1 to a-8 hold when TLC finds no error and 4 distinct states on core.use, and finds the first
 * invariant of the claim violated on a copy where it is negated. a-21 to a-23 hold when the plugin refuses the model with the
 * claim's code on the claim's element. b-1 holds when TLC finds bounded violated on probe-query.use. b-2 holds when the rows
 * that TLC prints for the query operators equal the rows of USE's evaluator. n-1 holds when the div and mod table of TLC equals
 * the table of USE's evaluator. A stage that refuses and a TLC that fails fail the run with their text: they never kill a mutant.
 */
public final class ExprClaims implements Function<CoverageRow, LiveClaim> {
	/** The first invariant of each of a-1 to a-8, the one that the claim negates. */
	public static final List<String> FIRST_INVARIANT = List.of("overlapFirst", "forAllSome", "collectSet", "arith", "strings", "anySeq", "undefinedIdiom", "recursion");

	/** The reachable states of probe-query.use as the calls reach them: the initial state, then n = 0, 1, 2, 4 and 6. */
	public static final List<List<String>> QUERY_PATHS = List.of(List.of(), List.of("op_guarded"), List.of("op_guarded", "op_guarded"),
			List.of("op_use_query"), List.of("op_use_recursive"));

	public static final String QUERY_ROW = "Row == \\A o \\in C : PrintT(<<C_n[o], C_fact(o, 3), C_twice(o, 2), C_fact(o, C_n[o])>>)";
	public static final String DIV_MOD_ASSUME = "ASSUME \\A a \\in -20..20, b \\in -5..5 : PrintT(<<a, b, C_dm(Object_C_1, a, b)>>)";

	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> switch (id) {
			case "a-1", "a-2", "a-3", "a-4", "a-5", "a-6", "a-7", "a-8" -> coreHolds(FIRST_INVARIANT.get(Integer.parseInt(id.substring(2)) - 1), mutant);
			case "a-21" -> refused("a/real.use", RefusalCode.REAL_TYPE, "C::r", mutant);
			case "a-22" -> refused("a/barepow.use", RefusalCode.BARE_POW, "C::barePow", mutant);
			case "a-23" -> refused("a/sortstring.use", RefusalCode.SORT_STRING_KEY, "C::sortString", mutant);
			case "b-1" -> boundedViolated(mutant);
			case "b-2" -> queryRowsEqualUse(mutant);
			case "n-1" -> divModEqualsUse(mutant);
			default -> throw new IllegalStateException("no scenario for " + id);
		};
	}

	private static LoweredModel core(String text) {
		return ClaimModels.lowered(text, new NoConstants());
	}

	private static boolean coreHolds(String negated, Optional<Mutation> mutant) {
		TlcVerdict verdict = StepRun.checked(core(ExprChanges.coreText()), mutant);
		boolean clean = verdict instanceof NoError ok && ok.distinct() == 4;
		if (!clean || mutant.isPresent()) {
			return clean;
		}
		return StepRun.checked(core(ExprChanges.negated(negated)), Optional.empty()) instanceof InvariantViolated v && v.name().equals(negated);
	}

	/** The refusals of a handover model of the a folder, from the read stage and, if it reads, from the plan. */
	public static List<Refusal> refusals(String model, Set<RefusalCode> disabled) {
		Outcome<LoweredModel> read = Steps.read(Models.compile(ClaimModels.handoverText(model)), new NoConstants(), disabled);
		if (read instanceof Refused<LoweredModel> refused) {
			return refused.refusals().toList();
		}
		Outcome<Program> planned = CoreTestPort.plan(((Ok<LoweredModel>) read).value(), disabled);
		return planned instanceof Refused<Program> refused ? refused.refusals().toList() : List.of();
	}

	private static boolean refused(String model, RefusalCode code, String element, Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		return Removal.removed(Steps.read(Models.compile(ClaimModels.handoverText(model)), new NoConstants(), disabled), code, element);
	}

	private static boolean boundedViolated(Optional<Mutation> mutant) {
		LoweredModel lowered = ClaimModels.lowered(ClaimModels.handoverText("b/probe-query.use"), new NoConstants());
		return StepRun.checked(lowered, mutant) instanceof InvariantViolated v && v.name().equals("bounded");
	}

	private static GeneratedSpec spec(LoweredModel lowered, Optional<Mutation> mutant) {
		GeneratedSpec spec = StepRun.emit(lowered, mutant).orElseThrow(() -> new AssertionError("a stage refused the model"));
		return mutant.isPresent() ? StepRun.bounded(spec) : spec;
	}

	private static boolean queryRowsEqualUse(Optional<Mutation> mutant) {
		LoweredModel lowered = ClaimModels.lowered(ClaimModels.handoverText("b/probe-query.use"), new NoConstants());
		ExprProbe.Printed tlc = ExprProbe.withRowInvariant(spec(lowered, mutant), QUERY_ROW);
		Set<String> use = ExprProbe.useQueryRows(Env.model("b/probe-query.use"), QUERY_PATHS);
		return tlc.noError() && tlc.distinct() == 6 && tlc.rows().equals(use);
	}

	private static boolean divModEqualsUse(Optional<Mutation> mutant) {
		LoweredModel lowered = ClaimModels.lowered(Env.resource("models/divmod.use"), new NoConstants());
		ExprProbe.Printed tlc = ExprProbe.withAssume(spec(lowered, mutant), DIV_MOD_ASSUME);
		Set<String> use = ExprProbe.useDivModRows(ChoiceJudges.modelFile("models/divmod.use"), -20, 20, -5, 5);
		Set<String> generated = ExprProbe.divModRows(tlc.rows());
		return tlc.noError() && use.size() == 451 && generated.equals(use);
	}
}
