package org.tzi.use.tla.harness;

import java.util.List;
import java.util.Optional;

public record CoverageRow(ClaimId id, ClaimStatus status, List<String> answeredBy, UnitId unit, ClaimPredicate predicate,
		Optional<String> mutation, String note) {
}
