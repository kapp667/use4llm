package org.tzi.use.tla.api;

import java.util.List;

/**
 * The USE adapter's output and the core's input. leftAlone holds the operations that no action of Next runs: no role,
 * or a role that gives no step. The init operation, the queries and the procedures of a process are not left alone.
 */
public record LoweredModel(Ir.Model model, Settings settings, List<OpRef> leftAlone) {
	public LoweredModel {
		leftAlone = List.copyOf(leftAlone);
	}
}
