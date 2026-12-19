package org.tzi.use.tla.harness;

import java.util.regex.Pattern;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.read.NoConstants;

/**
 * The broken variants of the U11 claims. A variant of a-1 to a-8 and b-2 is a plan of the claim's model with one edit that
 * gives the value a plugin with that defect would compute, so that it holds for any lowering of the expression. The variants of
 * b-1 and n-1 edit the generated text. An edit that leaves the text unchanged fails and names the mutation.
 */
public final class ExprChanges {
	private ExprChanges() {
	}

	/** The model text a-1 to a-8 run on, handed over in the plan. */
	public static String coreText() {
		return ClaimModels.handoverText("a/core.use");
	}

	/** core.use with the invariant negated: not (body). */
	public static String negated(String invariant) {
		String text = coreText();
		String edited = Pattern.compile("(?m)^(  inv " + invariant + ": )(.*)$").matcher(text).replaceFirst(m -> m.group(1) + "not (" + m.group(2) + ")");
		if (edited.equals(text)) {
			throw new IllegalStateException("no invariant " + invariant + " in core.use");
		}
		return edited;
	}

	private static ProgramChange coreEdit(String mutation, String from, String to) {
		return new ProgramChange(program -> StepRun.planOf(ClaimModels.lowered(ClaimModels.edit(mutation, coreText(), from, to), new NoConstants())));
	}

	/** Writes a string where a number belongs, so that the spec of the mutant is ill-typed and TLC cannot run it. */
	public static ProgramChange stringForNumber() {
		return new ProgramChange(program -> (org.tzi.use.tla.core.Program) IrRewrite.rewrite(program,
				node -> node instanceof org.tzi.use.tla.api.Ir.IntLit ? new org.tzi.use.tla.api.Ir.StrLit("not a number") : node));
	}

	/** Nested if with overlapping guards gives the last arm: overlapFirst reads 3. */
	public static ProgramChange overlapTakesLast() {
		return coreEdit("OverlapTakesLast", "else 3 endif endif) = 1", "else 3 endif endif) = 3");
	}

	/** exists over an empty set is true: emptyQuant fails. */
	public static ProgramChange emptyExistsTrue() {
		return coreEdit("EmptyExistsTrue", "inv emptyQuant: not Set{1}", "inv emptyQuant: Set{1}");
	}

	/** collect drops its body and returns the receiver: collectSet reads Set{1, 2, 3}. */
	public static ProgramChange collectDropsBody() {
		return coreEdit("CollectDropsBody", "collect(x | x * 2)", "collect(x | x)");
	}

	/** A range whose end is below its start is not empty: range fails. */
	public static ProgramChange rangeNeverEmpty() {
		return coreEdit("RangeNeverEmpty", "Set{3..1}->isEmpty()", "Set{3..3}->isEmpty()");
	}

	/** concat has its arguments swapped: strings fails. */
	public static ProgramChange concatSwapped() {
		return coreEdit("ConcatSwapped", "'ab'.concat('c') = 'abc'", "'c'.concat('ab') = 'abc'");
	}

	/** any on a Sequence picks the last match: anySeq reads 7. */
	public static ProgramChange anySeqLast() {
		return coreEdit("AnySeqLast", "any(x | x > 2) = 5", "any(x | x > 2) = 7");
	}

	/** An undefined Integer is not undefined (it reads 0): undefinedIdiom fails. */
	public static ProgramChange undefIsZero() {
		return coreEdit("UndefIsZero", "oclUndefined(Integer).isUndefined() and", "self.n.isUndefined() and");
	}

	/** The update of n also resets s: seqAttribute fails at n = 1. */
	public static ProgramChange updateResetsSeq() {
		return coreEdit("UpdateResetsSeq", "    self.n := self.n + 1\n  end", "    self.n := self.n + 1;\n    self.s := Sequence{0}->select(x | x > 0)\n  end");
	}

	/** The query fact has base case 0: fact(3) is 0 in the generated operator, and USE says 6. */
	public static ProgramChange factBaseZero() {
		String text = ClaimModels.edit("FactBaseZero", ClaimModels.handoverText("b/probe-query.use"), "then 1 else k *", "then 0 else k *");
		return new ProgramChange(program -> StepRun.planOf(ClaimModels.lowered(text, new NoConstants())));
	}

	/** The cfg does not name the invariant bounded: TLC checks nothing. */
	public static SpecChange invariantDropped() {
		return new SpecChange(spec -> {
			String cfg = spec.cfg().replace("INVARIANT bounded\n", "");
			if (cfg.equals(spec.cfg())) {
				throw new IllegalStateException("mutation InvariantDropped leaves the cfg unchanged: no line INVARIANT bounded");
			}
			return new GeneratedSpec(spec.main(), spec.atomic(), cfg, spec.actions());
		});
	}

	/** UseDiv is the floor division of TLA+ with the undefined result kept for 0: -7 div 2 reads -4. */
	public static SpecChange divFloors() {
		return new SpecChange(spec -> {
			String tla = spec.main().tla();
			String edited = tla.replaceAll("(?m)^UseDiv\\(a, b\\) == .*$", java.util.regex.Matcher.quoteReplacement("UseDiv(a, b) == IF b = 0 THEN Undef ELSE a \\div b"));
			if (edited.equals(tla)) {
				throw new IllegalStateException("mutation DivFloors leaves the spec unchanged: no definition of UseDiv(a, b)");
			}
			return new GeneratedSpec(new org.tzi.use.tla.api.Module(spec.main().name(), edited), spec.atomic(), spec.cfg(), spec.actions());
		});
	}
}
