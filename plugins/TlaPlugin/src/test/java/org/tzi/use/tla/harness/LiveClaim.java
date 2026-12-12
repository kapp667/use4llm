package org.tzi.use.tla.harness;

import java.util.Optional;

/** A live claim: does its predicate hold on the plugin, or on its mutant? */
public interface LiveClaim {
	boolean holds(Optional<Mutation> mutant);
}
