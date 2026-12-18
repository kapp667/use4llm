package org.tzi.use.tla.api;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The status of every element of the model. entries: each element once, in model order. removedSteps: each removed
 * class and each removed operation that is not a query, in model order.
 */
public record Slice(List<SliceEntry> entries, List<ElementRef> removedSteps) {
	public Slice {
		entries = List.copyOf(entries);
		removedSteps = List.copyOf(removedSteps);
		Map<ElementRef, ElementStatus> status = new HashMap<>();
		for (SliceEntry e : entries) {
			if (status.put(e.element(), e.status()) != null) {
				throw new PluginError("the slice lists " + e.element() + " twice");
			}
			if (e.status() instanceof Omitted o && !omittable(o.reason(), e.element().kind())) {
				throw new PluginError("the slice omits " + e.element() + " as " + o.reason());
			}
		}
		for (SliceEntry e : entries) {
			if (e.status() instanceof RemovedByDependency d && !(status.get(d.reads()) instanceof Removed)) {
				throw new PluginError(e.element() + " depends on " + d.reads() + ", which the slice does not remove");
			}
		}
		Set<ElementRef> seen = new HashSet<>();
		for (ElementRef step : removedSteps) {
			if (!(status.get(step) instanceof Removed) || !seen.add(step)) {
				throw new PluginError("the removed step " + step + " is not removed once in the slice");
			}
		}
	}

	private static boolean omittable(OmitReason reason, ElementKind kind) {
		return switch (reason) {
			case NOT_CHECKED -> kind == ElementKind.INVARIANT;
			case DEAD_DECLARATION -> kind == ElementKind.TYPE;
			case NOT_RUN -> kind == ElementKind.OPERATION;
		};
	}

	/** removed=<element(code|depends element),...> omitted=<element(reason),...>, with none for an empty list. */
	public String text() {
		List<String> removed = new java.util.ArrayList<>();
		List<String> omitted = new java.util.ArrayList<>();
		for (SliceEntry e : entries) {
			switch (e.status()) {
				case Translated x -> {
				}
				case Omitted o -> omitted.add(e.element() + "(" + o.reason().name().toLowerCase(java.util.Locale.ROOT) + ")");
				case RemovedByCode c -> removed.add(e.element() + "(" + c.causes().head().code() + ")");
				case RemovedByDependency d -> removed.add(e.element() + "(depends " + d.reads() + ")");
			}
		}
		return "removed=" + (removed.isEmpty() ? "none" : String.join(",", removed)) + " omitted=" + (omitted.isEmpty() ? "none" : String.join(",", omitted));
	}

	/** A slice of a model where every element is translated. */
	public boolean whole() {
		return entries.stream().allMatch(e -> e.status() instanceof Translated);
	}
}
