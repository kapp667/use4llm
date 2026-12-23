package org.tzi.use.tla.support;

import java.util.ArrayList;
import java.util.List;

/**
 * A model of one class with the counter x, the flags b (true) and u (undefined) and the init operation setup. Its step bump
 * adds 1 to x while x &lt; 2. The text before the class, the names and the invariants are what a test varies.
 */
public record XModel(String name, String cls, String head, String attributes, String setup, String operations,
		List<String> invariants, String tail, int objects) {
	private static final String BUMP = """
			  @tla(step="call")
			  bump() begin self.x := self.x + 1 end
			    pre p: self.x < 2
			""";

	public XModel {
		invariants = List.copyOf(invariants);
	}

	/** Model M of class C with one object and these invariants, each written {@code name: expression}. */
	public static XModel of(String... invariants) {
		return new XModel("M", "C", "", "", "self.x := 0", BUMP, List.of(invariants), "", 1);
	}

	public XModel withName(String text) {
		return new XModel(text, cls, head, attributes, setup, operations, invariants, tail, objects);
	}

	public XModel withClass(String text) {
		return new XModel(name, text, head, attributes, setup, operations, invariants, tail, objects);
	}

	/** Declarations before the class, such as constants. */
	public XModel withHead(String text) {
		return new XModel(name, cls, text, attributes, setup, operations, invariants, tail, objects);
	}

	public XModel withAttributes(String text) {
		return new XModel(name, cls, head, text, setup, operations, invariants, tail, objects);
	}

	/** The body of the init operation. */
	public XModel withSetup(String body) {
		return new XModel(name, cls, head, attributes, body, operations, invariants, tail, objects);
	}

	/** Replaces bump and its precondition. */
	public XModel withOperations(String text) {
		return new XModel(name, cls, head, attributes, setup, text, invariants, tail, objects);
	}

	/** An attribute o of the class, and the association B between two objects of it. */
	public XModel withLinks(int count) {
		return new XModel(name, cls, head, attributes + "  o : " + cls + "\n", setup, operations, invariants,
				"association B between " + cls + "[*] role f; " + cls + "[*] role g end", count);
	}

	public String text() {
		return """
				@tla(init="%2$s::setup", invariants="every-state")
				model %1$s
				%3$s
				@tla(objects="%9$d")
				class %2$s
				attributes
				  x : Integer init: 0
				  b : Boolean init: true
				  u : Boolean
				%4$s
				operations
				  setup() begin %5$s end
				%6$send
				%8$s
				constraints
				%7$s
				""".formatted(name, cls, head, attributes, setup, operations,
				String.join("\n", invariants.stream().map(i -> "context " + cls + " inv " + i).toList()), tail, objects);
	}

	/** Creates the object c, runs the init operation and checks, then the given commands. */
	public String[] after(String... commands) {
		List<String> all = new ArrayList<>(List.of("!new " + cls + "('c')", "!c.setup()", "check"));
		all.addAll(List.of(commands));
		return all.toArray(String[]::new);
	}

	/** USE's verdict on the model after init and the given commands, and the plugin's. */
	public Judged judged(String... commands) {
		return Judged.of(text(), after(commands));
	}

	/** The same after one call of bump. */
	public Judged bumped() {
		return judged("!c.bump()", "check");
	}
}
