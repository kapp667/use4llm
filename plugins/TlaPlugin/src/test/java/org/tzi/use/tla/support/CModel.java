package org.tzi.use.tla.support;

/**
 * A model of class C for the verdict tests: two objects, the query f with the precondition n &lt; 3, and the step bump, which
 * adds 1 to x while x &lt; 2. Each with method replaces one part.
 */
public record CModel(String head, String attributes, String setup, String query, String bump, String constraints) {
	private static final String QUERY = """
			  f(n : Integer) : Integer = n
			    pre small: n < 3
			""";

	/** The line of the run that stops at a refused f. */
	public static final String F_REFUSED = "Error: tla: EVALUATION_ERROR C::f: precondition small failed";

	public static CModel of(String invariant) {
		return new CModel("", "", "declare d : C; d := new C", QUERY, step("self.x := self.x + 1"), "context C inv Lt: " + invariant);
	}

	private static String step(String body) {
		return """
				  @tla(step="call")
				  bump()
				  begin
				    %s
				  end
				    pre two: self.x < 2
				""".formatted(body);
	}

	/** Declarations before the class, such as constants. */
	public CModel withHead(String text) {
		return new CModel(text, attributes, setup, query, bump, constraints);
	}

	public CModel withAttributes(String text) {
		return new CModel(head, text, setup, query, bump, constraints);
	}

	public CModel withSetup(String body) {
		return new CModel(head, attributes, body, query, bump, constraints);
	}

	public CModel withBody(String body) {
		return new CModel(head, attributes, setup, query, step(body), constraints);
	}

	/** Replaces bump by an operation that each object calls once, and drops the query. */
	public CModel withCalledBody(String body) {
		String called = """
				  @tla(calls="1")
				  bump()
				  begin
				    %s
				  end
				""".formatted(body);
		return new CModel(head, attributes, setup, "", called, constraints);
	}

	public CModel withConstraints(String text) {
		return new CModel(head, attributes, setup, query, bump, text);
	}

	public String text() {
		return """
				@tla(init="C::setup", invariants="every-state")
				model M
				%s
				@tla(objects="2")
				class C
				attributes
				  x : Integer init: 0
				  u : Integer
				  b : Boolean
				  t : String init: 'a'
				%s
				operations
				  setup()
				  begin
				    %s
				  end
				%s%send
				constraints
				%s
				""".formatted(head, attributes, setup, query, bump, constraints);
	}

	/** Creates the first object, runs the init operation and checks, then the given commands. */
	public static String[] after(String... commands) {
		String[] all = new String[3 + commands.length];
		all[0] = "!new C('p')";
		all[1] = "!p.setup()";
		all[2] = "check";
		System.arraycopy(commands, 0, all, 3, commands.length);
		return all;
	}

	/** USE's verdict on the model in the state after init, and the plugin's. */
	public Judged judged() {
		return Judged.of(text(), after());
	}

	/** The same after one call of bump. */
	public Judged bumped() {
		return Judged.of(text(), after("!p.bump()", "check"));
	}
}
