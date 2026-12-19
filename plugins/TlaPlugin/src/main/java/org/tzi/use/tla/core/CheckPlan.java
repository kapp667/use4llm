package org.tzi.use.tla.core;

import java.util.List;
import java.util.Map;
import org.tzi.use.tla.api.Fairness;
import org.tzi.use.tla.api.OpRef;

/** What TLC checks: the fairness of each fair settings step, the safety part, and the temporal properties. */
public record CheckPlan(Map<OpRef, Fairness> fairness, Safety safety, List<PropertyCheck> properties) {
	public CheckPlan {
		fairness = Map.copyOf(fairness);
		properties = List.copyOf(properties);
	}
}
