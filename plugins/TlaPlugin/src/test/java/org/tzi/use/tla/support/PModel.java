package org.tzi.use.tla.support;

import java.util.ArrayList;
import java.util.List;

/**
 * A model with one process P, which one object of C creates. The process has the attributes y and z, both 0, and the
 * invariant Lt of P. Each with method replaces or adds one part.
 */
public record PModel(String attributes, String body, String operations, String invariant) {
	/** A model whose process runs the given body of {@code run}. */
	public static PModel of(String body) {
		return new PModel("", body, "", "self.y < 9");
	}

	public PModel withAttributes(String text) {
		return new PModel(text, body, operations, invariant);
	}

	public PModel withOperations(String text) {
		return new PModel(attributes, body, text, invariant);
	}

	public PModel withInvariant(String text) {
		return new PModel(attributes, body, operations, text);
	}

	public String text() {
		return """
				@tla(init="C::setup", invariants="every-state")
				model M
				@tla(objects="1")
				class C
				operations
				  setup()
				  begin
				    declare q : P; q := new P
				  end
				end
				@tla(objects="1")
				class P
				attributes
				  y : Integer init: 0
				  z : Integer init: 0
				%s
				operations
				  process run()
				  begin
				    %s
				  end
				%send
				constraints
				context P inv Lt: %s
				""".formatted(attributes, body, operations, invariant);
	}

	/** USE creates the process and checks, then runs and checks the given number of steps; then the plugin's verdict. */
	public Judged stepped(int steps) {
		List<String> commands = new ArrayList<>(List.of("!new P('q')", "check"));
		for (int i = 0; i < steps; i++) {
			commands.add("step q");
			commands.add("check");
		}
		return Judged.of(text(), commands.toArray(String[]::new));
	}
}
