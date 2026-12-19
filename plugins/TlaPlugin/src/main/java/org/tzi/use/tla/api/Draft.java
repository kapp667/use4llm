package org.tzi.use.tla.api;

import java.util.List;
import java.util.Set;

/**
 * The lowering's output before the slice. model: every element whose lowering raised no refusal, and the elements that
 * hold a refused construct, which the slicer removes. elements: every element of the model, in model order. soilBodies:
 * the operations with a SOIL body.
 */
public record Draft(Ir.Model model, Settings settings, List<ElementRef> elements, List<LoweringRefusal> refusals,
		Set<OpRef> soilBodies) {
	public Draft {
		elements = List.copyOf(elements);
		refusals = List.copyOf(refusals);
		soilBodies = Set.copyOf(soilBodies);
	}
}
