package org.tzi.use.tla.harness;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.Module;
import org.tzi.use.tla.read.NoConstants;

/**
 * The broken variants of the U12 claims. A variant of a-9, a-10, a-11 and a-15 is a plan of the claim's model with one edit
 * that gives the value a plugin with that defect would compute. A variant of a-12, a-13, a-16, a-18, a-19 and a-20 edits one
 * definition of the generated spec, so that it holds for any lowering of the expression. An edit that leaves the text unchanged
 * fails and names the mutation.
 */
public final class CollectionChanges {
	private CollectionChanges() {
	}

	/** The text of a handover model with the invariant negated: not (body). */
	public static String negated(String model, String invariant) {
		String text = ClaimModels.handoverText(model);
		String edited = Pattern.compile("(?m)^(  inv " + invariant + ": )(.*)$").matcher(text).replaceFirst(m -> m.group(1) + "not (" + m.group(2) + ")");
		if (edited.equals(text)) {
			throw new IllegalStateException("no invariant " + invariant + " in " + model);
		}
		return edited;
	}

	private static ProgramChange modelEdit(String mutation, String model, String from, String to) {
		String text = ClaimModels.edit(mutation, ClaimModels.handoverText(model), from, to);
		return new ProgramChange(program -> StepRun.planOf(ClaimModels.lowered(text, new NoConstants())));
	}

	private static GeneratedSpec withTla(GeneratedSpec spec, String tla) {
		return new GeneratedSpec(new Module(spec.main().name(), tla), spec.atomic(), spec.cfg(), spec.actions());
	}

	private static SpecChange specEdit(String mutation, String regex, String replacement) {
		return new SpecChange(spec -> {
			String tla = spec.main().tla();
			String edited = Pattern.compile(regex).matcher(tla).replaceAll(Matcher.quoteReplacement(replacement));
			if (edited.equals(tla)) {
				throw new IllegalStateException("mutation " + mutation + " leaves the spec unchanged: no text matching " + regex);
			}
			return withTla(spec, edited);
		});
	}

	/** The definition of a prelude operator, from its name at the start of a line to its last indented line, replaced as a whole. */
	private static SpecChange definitionEdit(String mutation, String operator, String definition) {
		return specEdit(mutation, "(?m)^" + operator + "\\([^)]*\\) ==.*(?:\\n[ \\t]+.*)*", definition);
	}

	/** A guard one past the end makes beyondEnd defined: subSequence(2, 3) of three elements is Sequence{2, 3}. */
	public static ProgramChange subSeqPastEnd() {
		return modelEdit("SubSeqPastEnd", "a/s1.use", "subSequence(2, 4)", "subSequence(2, 3)");
	}

	/** The product has its pair swapped: productHas fails. */
	public static ProgramChange productSwapped() {
		return modelEdit("ProductSwapped", "a/s2.use", "Tuple{first=2, second=3}", "Tuple{first=3, second=2}");
	}

	/** The union of two bags counts like a Set union: bagUnion reads 1. */
	public static ProgramChange bagUnionAsSet() {
		return modelEdit("BagUnionAsSet", "a/s3.use", "Bag{1}->union(Bag{1})", "Set{1}->union(Set{1})");
	}

	/** SUBSET leaves out the empty set: sizeEmpty reads 0. */
	public static SpecChange powersetDropsEmpty() {
		return specEdit("PowersetDropsEmpty", "ELSE SUBSET S", "ELSE {x__ \\in SUBSET S : x__ # {}}");
	}

	/** The powerset guard never stops TLC: it computes 2^17 subsets and gives NoError. */
	public static SpecChange powersetUnguarded() {
		return specEdit("PowersetUnguarded", "Cardinality\\(S\\) > 16", "FALSE");
	}

	/** put drops the old keys: keyOne fails once step puts key 2. */
	public static ProgramChange putDropsOldKeys() {
		return modelEdit("PutDropsOldKeys", "a/map.use", "self.pc->put(k, v)", "Map{k |-> v}");
	}

	/** get on a missing key gives "a": missing fails. */
	public static SpecChange getMissingDefined() {
		return definitionEdit("GetMissingDefined", "MapGet", "MapGet(m__, k__) == IF k__ \\in DOMAIN m__ THEN m__[k__] ELSE \"a\"");
	}

	/** The function set lacks the map that sends 1 and 2 to "b": the step guard keeps pc away from it, so TLC reaches 3 states. */
	public static SpecChange funSetMissesOne() {
		return specEdit("FunSetMissesOne", "\\[S -> T\\]", "([S -> T] \\ {((1 :> \"b\") @@ (2 :> \"b\"))})");
	}

	/** The guard no longer tests for an undefined element: funUndef fails. */
	public static SpecChange funUndefKept() {
		return specEdit("FunUndefKept", "Undef \\\\in \\w+ \\\\/ Undef \\\\in \\w+", "FALSE");
	}

	/** The limit test of functions() is always false: TLC enumerates 66049 maps and gives NoError. */
	public static SpecChange functionsUnguarded() {
		return definitionEdit("FunctionsUnguarded", "FunsOver", "FunsOver(s__, t__) == FALSE");
	}
}
