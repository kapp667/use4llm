package org.tzi.use.tla.harness;

import org.tzi.use.tla.api.RefusalCode;

/** A refused claim's mutant: the refusal code is in the disabled set of the test ports. */
public record DisableRule(RefusalCode code) implements Mutation {
}
