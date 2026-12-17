package org.tzi.use.tla.harness;

import java.util.List;
import java.util.Optional;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.Module;
import org.tzi.use.tla.core.Program;

/**
 * The broken variants of the U7 claims. A step edit rewrites the planned program, found by the name of its records and
 * their components, so that it compiles on a plugin that has no Either or AnyOf yet. A text edit states the text that the
 * spec gives for the Prelude line of AnyOf.
 */
public final class ChoiceChanges {
	private static final String EMPTY_IS_UNDEF = "IF matches = {} THEN Undef";
	private static final String SEVERAL_IS_ERROR = "IF \\E a, b \\in matches : a # b THEN Assert(FALSE, where) ELSE ";

	private ChoiceChanges() {
	}

	/** An either takes its first branch only. */
	public static ProgramChange eitherFirstBranchOnly() {
		return new ProgramChange(program -> (Program) IrRewrite.rewrite(program, node -> {
			if (node instanceof Record r && r.getClass().getSimpleName().equals("Either")) {
				List<?> branches = (List<?>) IrRewrite.get(r, "branches");
				return construct(r, List.of(branches.get(0)));
			}
			return node;
		}));
	}

	/** A branch of an either opens without its await. */
	public static ProgramChange branchAwaitDropped() {
		return new ProgramChange(program -> (Program) IrRewrite.rewrite(program, node -> {
			if (node instanceof Record r && r.getClass().getSimpleName().equals("Branch")) {
				return construct(r, Optional.empty(), IrRewrite.get(r, "stmts"));
			}
			return node;
		}));
	}

	/** AnyOf gives 0, not Undef, when no element matches. */
	public static SpecChange anyOfZeroForUndef() {
		return new SpecChange(spec -> text("AnyOfZero", spec, EMPTY_IS_UNDEF, "IF matches = {} THEN 0"));
	}

	/** AnyOf takes an element when several match, instead of the failed Assert. */
	public static SpecChange anyOfChoosesAmongSeveral() {
		return new SpecChange(spec -> text("AnyOfChooses", spec, SEVERAL_IS_ERROR, ""));
	}

	private static Record construct(Record like, Object... values) {
		try {
			Class<?>[] types = java.util.Arrays.stream(like.getClass().getRecordComponents()).map(c -> c.getType()).toArray(Class<?>[]::new);
			var constructor = like.getClass().getDeclaredConstructor(types);
			constructor.setAccessible(true);
			return (Record) constructor.newInstance(values);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static GeneratedSpec text(String mutation, GeneratedSpec spec, String from, String to) {
		String edited = ClaimModels.edit(mutation, spec.main().tla(), from, to);
		return new GeneratedSpec(new Module(spec.main().name(), edited), spec.atomic(), spec.cfg(), spec.actions());
	}
}
