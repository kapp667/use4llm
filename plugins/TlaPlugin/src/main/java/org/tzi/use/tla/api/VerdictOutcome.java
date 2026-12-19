package org.tzi.use.tla.api;

/**
 * Generated from TlaPlugin/model/tla-plugin.use by SelfModelGenerator. Do not edit.
 * The outcome of a run: its name in tla-verdict.json and its exit status under -q.
 */
public enum VerdictOutcome {
	GENERATED("generated", 0),
	PASS("pass", 0),
	INTERNAL_ERROR("internal_error", 2),
	GENERATED_PARTIAL("generated_partial", 3),
	PARTIAL_PASS("partial_pass", 3),
	REFUSED("refused", 4),
	TIMEOUT("timeout", 5),
	ASSUMPTION_FALSE("assumption_false", 10),
	DEADLOCK("deadlock", 11),
	INVARIANT_VIOLATED("invariant_violated", 12),
	PROPERTY_VIOLATED("property_violated", 13),
	EVALUATION_ERROR("evaluation_error", 14);

	private final String json;
	private final int status;

	VerdictOutcome(String json, int status) {
		this.json = json;
		this.status = status;
	}

	/** The name of the outcome in tla-verdict.json. */
	public String json() {
		return json;
	}

	/** The exit status of use -q for this outcome. */
	public int status() {
		return status;
	}
}
