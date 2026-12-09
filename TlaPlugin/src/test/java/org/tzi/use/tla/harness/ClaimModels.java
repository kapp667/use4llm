package org.tzi.use.tla.harness;

import java.util.Set;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.core.TlaGenerator;
import org.tzi.use.tla.read.ConstantValues;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Steps;

/** The models of the live claims of U3 and their broken variants, as lowered models. A variant is the claim's model with one change. */
public final class ClaimModels {
	private ClaimModels() {
	}

	public static String handoverText(String relative) {
		try {
			return java.nio.file.Files.readString(Env.model(relative));
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	public static String replaceOnce(String text, String from, String to) {
		if (!text.contains(from)) {
			throw new IllegalStateException("the model has no text " + from);
		}
		return text.replace(from, to);
	}

	public static LoweredModel lowered(String useText, ConstantValues constants) {
		return Out.ok(Steps.read(Models.compile(useText), constants, Set.of()));
	}

	public static GeneratedSpec spec(LoweredModel lowered) {
		return Out.ok(TlaGenerator.generate(lowered));
	}

	public static LoweredModel constProbe(int n, int... k) {
		return lowered(handoverText("b/probe-constants.use"), Steps.constProbe(n, k));
	}

	/** probe-clock.use with the invariant bound and, optionally, without the precondition of tick. */
	public static String clockText(int bound, boolean withPre) {
		String text = replaceOnce(handoverText("b/probe-clock.use"), "self.now <= 3", "self.now <= " + bound);
		return withPre ? text : replaceOnce(text, "  pre below: self.now < 3\n", "");
	}

	public static LoweredModel clock(int bound, boolean withPre) {
		return lowered(clockText(bound, withPre), new NoConstants());
	}

	public static LoweredModel assertHolds() {
		return lowered(handoverText("b/u3a-assert-holds.use"), new NoConstants());
	}

	/** The assert of u3a-assert-holds.use turned into an invariant that reads the value before the increment (claim b-34's mutant). */
	public static LoweredModel assertAsInvariant() {
		String text = replaceOnce(handoverText("b/u3a-assert-holds.use"), ";\n    assert self.n < 4, 'n stays below the limit'", "");
		return lowered(text + "\nconstraints\ncontext Counter inv assertAsInvariant: self.n + 1 < 4\n", new NoConstants());
	}

	public static LoweredModel undef() {
		return lowered(handoverText("b/u3a-undef.use"), new NoConstants());
	}

	/** The assert of u3a-undef.use reads an undefined condition as true (claim b-36's mutant). */
	public static LoweredModel undefAccepted() {
		return lowered(replaceOnce(handoverText("b/u3a-undef.use"), "assert self.m > 0",
				"assert (self.m > 0) or (self.m > 0).isUndefined()"), new NoConstants());
	}

	public static LoweredModel init() {
		return lowered(handoverText("b/e3-init.use"), new NoConstants());
	}

	/** e3-init.use without its init operation, and with a creation step for every class (claim b-33's mutant). */
	public static LoweredModel initEmptied() {
		String text = replaceOnce(handoverText("b/e3-init.use"), "@tla(init=\"World::setup\", invariants=\"every-state\")",
				"@tla(invariants=\"every-state\")");
		text = replaceOnce(text, "@tla(objects=\"1\")\nclass World", "@tla(objects=\"1\", step=\"new\")\nclass World");
		text = replaceOnce(text, "@tla(objects=\"1\")\nclass Person", "@tla(objects=\"1\", step=\"new\")\nclass Person");
		return lowered(text, new NoConstants());
	}

	/** The b-12 copy of probe-soil.use, and its variants: "base", "write", "swap", "zero". */
	public static LoweredModel copy(String variant) {
		String text = Env.resource("models/probe-soil-steps.use");
		text = switch (variant) {
			case "base" -> text;
			case "write" -> replaceOnce(text, "    self.n := 1\n  end\n\n  @tla(step=\"call\")\n  op_if_else",
					"    self.n := 1;\n    self.b := not self.b\n  end\n\n  @tla(step=\"call\")\n  op_if_else");
			case "swap" -> replaceOnce(text, "if self.b then self.n := 1 else self.n := 2 end", "if self.b then self.n := 2 else self.n := 1 end");
			case "zero" -> replaceOnce(text, "    self.n := self.n\n", "    self.n := 0\n");
			default -> throw new IllegalArgumentException(variant);
		};
		return lowered(text, new NoConstants());
	}
}
