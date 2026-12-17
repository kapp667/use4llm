package org.tzi.use.tla.harness;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;

/**
 * The 10 live claims of U12. a-9, a-10, a-11, a-12, a-15, a-16 and a-19 hold when TLC finds no error and the claim's number of
 * distinct states on the handover model, and finds the claim's invariant violated on a copy where it is negated. a-13 and a-20
 * hold when TLC stops with the evaluation error that carries USE's limit message. a-18 holds when TLC finds firstA violated after
 * one step, and finds no error and 4 distinct states without that invariant. A stage that refuses and a TLC that fails fail the
 * run with their text: they never kill a mutant.
 */
public final class CollectionClaims implements Function<CoverageRow, LiveClaim> {
	public static final String POWERSET_MESSAGE = "powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.";
	public static final String FUNCTIONS_MESSAGE = "functions() from a set with 2 elements to a set with 257 elements would have 257^2 elements; the limit is 65536 elements.";

	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> switch (id) {
			case "a-9" -> noErrorAndNegated("a/s1.use", 2, "beyondEnd", mutant);
			case "a-10" -> noErrorAndNegated("a/s2.use", 4, "productHas", mutant);
			case "a-11" -> noErrorAndNegated("a/s3.use", 4, "bagUnion", mutant);
			case "a-12" -> noErrorAndNegated("a/powerset.use", 2, "sizeEmpty", mutant);
			case "a-13" -> evaluationError("a/powerset-limit.use", POWERSET_MESSAGE, mutant);
			case "a-15" -> noErrorAndNegated("a/map.use", 12, "literal", mutant);
			case "a-16" -> noErrorAndNegated("a/map.use", 12, "missing", mutant);
			case "a-18" -> funSet(mutant);
			case "a-19" -> noErrorAndNegated("a/funundef.use", 2, "funUndef", mutant);
			case "a-20" -> evaluationError("a/funbig.use", FUNCTIONS_MESSAGE, mutant);
			default -> throw new IllegalStateException("no scenario for " + id);
		};
	}

	private static LoweredModel lowered(String text) {
		return ClaimModels.lowered(text, new NoConstants());
	}

	private static boolean noErrorAndNegated(String model, int states, String invariant, Optional<Mutation> mutant) {
		TlcVerdict verdict = StepRun.checked(lowered(ClaimModels.handoverText(model)), mutant);
		boolean clean = verdict instanceof NoError ok && ok.distinct() == states;
		if (!clean || mutant.isPresent()) {
			return clean;
		}
		return StepRun.checked(lowered(CollectionChanges.negated(model, invariant)), Optional.empty()) instanceof InvariantViolated v && v.name().equals(invariant);
	}

	private static boolean evaluationError(String model, String message, Optional<Mutation> mutant) {
		return StepRun.checked(lowered(ClaimModels.handoverText(model)), mutant) instanceof EvaluationError e && e.message().equals(message);
	}

	/** The cfg of the spec without its INVARIANT line for the name. An edit that changes nothing fails. */
	public static GeneratedSpec withoutInvariant(GeneratedSpec spec, String name) {
		String cfg = spec.cfg().replace("INVARIANT " + name + "\n", "");
		if (cfg.equals(spec.cfg())) {
			throw new IllegalStateException("no line INVARIANT " + name + " in the cfg:\n" + spec.cfg());
		}
		return new GeneratedSpec(spec.main(), spec.atomic(), cfg, spec.actions());
	}

	private static TlcVerdict run(GeneratedSpec spec) {
		return StepRun.tlc(spec).orElseThrow(() -> new AssertionError("a stage refused the spec or TLC failed"));
	}

	private static boolean funSet(Optional<Mutation> mutant) {
		LoweredModel lowered = lowered(ClaimModels.handoverText("a/funset.use"));
		GeneratedSpec spec = StepRun.emit(lowered, mutant).orElseThrow(() -> new AssertionError("a stage refused the model"));
		if (mutant.isPresent()) {
			spec = StepRun.bounded(spec);
		}
		boolean violated = run(spec) instanceof InvariantViolated v && v.name().equals("firstA") && v.trace().size() == 2;
		return violated && run(withoutInvariant(spec, "firstA")) instanceof NoError ok && ok.distinct() == 4;
	}

	/** TLC on a hand-written judge of the handover, with the cfg text given: its output lines. */
	public static List<String> judge(String module, String cfg) {
		try {
			Path dir = Env.tempDir("collection-judge");
			Files.copy(Env.handover().resolve("judges/a/" + module + ".tla"), dir.resolve(module + ".tla"));
			Files.writeString(dir.resolve(module + ".cfg"), cfg);
			return ChoiceJudges.tlc(dir, module);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** TLC on a hand-written judge of the handover that has its own cfg file. */
	public static List<String> judgeWithItsCfg(String module) {
		try {
			return judge(module, Files.readString(Env.handover().resolve("judges/a/" + module + ".cfg")));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
