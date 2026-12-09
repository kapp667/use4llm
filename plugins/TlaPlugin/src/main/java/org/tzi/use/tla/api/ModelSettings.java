package org.tzi.use.tla.api;

import java.util.Map;
import java.util.Optional;

public record ModelSettings(Optional<OpRef> init, InvariantScope invariants,
		Map<BasicType, FiniteDomain> domains, Map<BasicType, FiniteDomain> bounds,
		Optional<StateReduction> reduction, Optional<Boolean> checkDeadlock) {
	public ModelSettings {
		domains = Map.copyOf(domains);
		bounds = Map.copyOf(bounds);
	}
}
