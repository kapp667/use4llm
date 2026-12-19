package org.tzi.use.tla.harness;

import java.util.function.UnaryOperator;
import org.tzi.use.tla.core.Program;

/** A proved claim's mutant: applied between CoreTestPort.plan and CoreTestPort.emit. */
public record ProgramChange(UnaryOperator<Program> change) implements Mutation {
}
