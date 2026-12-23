package org.tzi.use.tla.shell;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The counter model of the spec "no setting of the user is lost without a message", with one slot for the annotations of
 * each of its elements. It passes: n goes from 0 to 2 and done stays true.
 */
final class CounterModel {
	private final Map<String, String> slots = new LinkedHashMap<>();
	private String attributes = "";
	private String operations = "";
	private String invariants = "  inv ok: self.n >= 0\n";
	private String incParameters = "";

	private CounterModel() {
		slots.put("model", "@tla(init=\"C::start\")");
		slots.put("class", "@tla(objects=\"1\")");
		slots.put("attribute", "");
		slots.put("done", "@tla(property=\"always\")");
		slots.put("inc", "@tla(step=\"call\")");
		slots.put("pre", "");
		slots.put("invariant", "");
	}

	static CounterModel counter() {
		return new CounterModel();
	}

	/** Replaces the annotations of one slot. */
	CounterModel put(String slot, String annotations) {
		if (slots.put(slot, annotations) == null) {
			throw new IllegalArgumentException(slot);
		}
		return this;
	}

	/** Adds annotations to those a slot already has. */
	CounterModel add(String slot, String annotations) {
		return put(slot, annotations + " " + slots.get(slot));
	}

	/** inc takes an Integer x, and its step runs with x from 0 to 1. */
	CounterModel incTakesX() {
		incParameters = "x : Integer";
		return put("inc", "@tla(step=\"call\", param_x=\"0..1\")");
	}

	CounterModel attributes(String more) {
		attributes += "  " + more + "\n";
		return this;
	}

	CounterModel operations(String more) {
		operations += "  " + more + "\n";
		return this;
	}

	CounterModel invariant(String more) {
		invariants += "  " + more + "\n";
		return this;
	}

	String text() {
		return slots.get("model") + "\n"
				+ "model M\n"
				+ slots.get("class") + "\n"
				+ "class C\n"
				+ "attributes\n"
				+ "  " + slots.get("attribute") + "\n"
				+ "  n : Integer init: 0\n"
				+ attributes
				+ "operations\n"
				+ "  start()\n"
				+ "  begin\n"
				+ "    self.n := 0\n"
				+ "  end\n"
				+ "  " + slots.get("done") + "\n"
				+ "  done() : Boolean = self.n <= 2\n"
				+ "  " + slots.get("inc") + "\n"
				+ "  inc(" + incParameters + ")\n"
				+ "  begin\n"
				+ "    self.n := self.n + 1\n"
				+ "  end\n"
				+ "  " + slots.get("pre") + "\n"
				+ "  pre small: self.n < 2\n"
				+ operations
				+ "end\n"
				+ "constraints\n"
				+ "context C\n"
				+ "  " + slots.get("invariant") + "\n"
				+ invariants;
	}
}
