package org.tzi.use.tla.harness;

import java.util.List;
import java.util.function.UnaryOperator;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.core.Program;

/**
 * The two lowering mutants of an await, as edits of the planned program. The lowering of an await that opens step k is
 * the statement If(g, rest, [Goto(await_k)]). Both edits find it by its shape: an If whose else branch is one Goto to a
 * label that starts with "await_".
 */
public final class AwaitGuard {
	private AwaitGuard() {
	}

	/** The await always cuts: the If is replaced by its Goto, so the step ends before the await even when it holds. */
	public static ProgramChange alwaysCuts() {
		return new ProgramChange(rewrite(node -> (Ir.Stmt) ((List<?>) IrRewrite.get((Record) node, "otherwise")).get(0)));
	}

	/** The await blocks even when it holds: the If is replaced by a Skip, so the rest of the call never runs. */
	public static ProgramChange alwaysBlocks() {
		return new ProgramChange(rewrite(node -> new Ir.Skip()));
	}

	private static UnaryOperator<Program> rewrite(UnaryOperator<Object> replacement) {
		return program -> (Program) IrRewrite.rewrite(program, node -> isAwaitGuard(node) ? replacement.apply(node) : node);
	}

	private static boolean isAwaitGuard(Object node) {
		if (!(node instanceof Ir.If guard) || guard.otherwise().size() != 1) {
			return false;
		}
		Object jump = guard.otherwise().get(0);
		if (!jump.getClass().getSimpleName().equals("Goto")) {
			return false;
		}
		Object label = IrRewrite.get((Record) jump, "target");
		return label instanceof Record target && String.valueOf(IrRewrite.get(target, "name")).startsWith("await_");
	}
}
