package org.tzi.use.tla.shell;

/**
 * A model with a data type D, whose operation f has a pre- and a postcondition, and a signal S with an attribute a, with
 * one slot for the annotations of each. No class uses D or S.
 */
record TypeAndSignalModel(String type, String query, String pre, String post, String signal, String attribute) {
	static TypeAndSignalModel plain() {
		return new TypeAndSignalModel("", "", "", "", "", "");
	}

	static TypeAndSignalModel onType(String a) {
		return new TypeAndSignalModel(a, "", "", "", "", "");
	}

	static TypeAndSignalModel onQuery(String a) {
		return new TypeAndSignalModel("", a, "", "", "", "");
	}

	static TypeAndSignalModel onPre(String a) {
		return new TypeAndSignalModel("", "", a, "", "", "");
	}

	static TypeAndSignalModel onPost(String a) {
		return new TypeAndSignalModel("", "", "", a, "", "");
	}

	static TypeAndSignalModel onSignal(String a) {
		return new TypeAndSignalModel("", "", "", "", a, "");
	}

	static TypeAndSignalModel onSignalAttribute(String a) {
		return new TypeAndSignalModel("", "", "", "", "", a);
	}

	String text() {
		return """
				@tla(init="C::start")
				model M
				%s
				dataType D
				operations
				  D(x : Integer)
				  %s
				  f() : Boolean = true
				    %s
				    pre p: true
				    %s
				    post q: true
				end
				%s
				signal S
				attributes
				  %s
				  a : Integer
				end
				@tla(objects="1")
				class C
				attributes
				  n : Integer init: 0
				operations
				  start()
				  begin
				    self.n := 0
				  end
				  @tla(step="call")
				  inc()
				  begin
				    self.n := self.n + 1
				  end
				  pre small: self.n < 2
				end
				""".formatted(type, query, pre, post, signal, attribute);
	}
}
