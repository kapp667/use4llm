package org.tzi.use.tla.harness;

import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.RemovedByCode;

/** The test of the predicate Removed(code, element): the read port gave Ok, and the slice removed the element for that code. */
public final class Removal {
	private Removal() {
	}

	/** An element matches its full name, or its name after the class, as the refusal rows of the harness write it. */
	public static boolean named(String full, String element) {
		return full.equals(element) || full.endsWith("::" + element);
	}

	public static boolean removed(Outcome<LoweredModel> out, RefusalCode code, String element) {
		return out instanceof Ok<LoweredModel> ok && ok.value().slice().entries().stream()
				.anyMatch(e -> named(e.element().toString(), element) && e.status() instanceof RemovedByCode r && r.causes().head().code() == code);
	}
}
