package org.tzi.use.tla.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;

/** Reads an Outcome the way a caller of a port does. */
public final class Out {
	private Out() {
	}

	public static <T> T ok(Outcome<T> outcome) {
		if (outcome instanceof Ok<T> ok) {
			return ok.value();
		}
		fail("expected Ok, got " + outcome);
		throw new AssertionError();
	}

	public static <T> List<Refusal> refusals(Outcome<T> outcome) {
		if (outcome instanceof Refused<T> refused) {
			return refused.refusals().toList();
		}
		fail("expected Refused, got " + outcome);
		throw new AssertionError();
	}

	public static <T> Refusal onlyRefusal(Outcome<T> outcome) {
		List<Refusal> all = refusals(outcome);
		assertEquals(1, all.size(), () -> "one refusal expected, got " + all);
		return all.get(0);
	}

	public static <T> Set<RefusalCode> codes(Outcome<T> outcome) {
		return refusals(outcome).stream().map(Refusal::code).collect(Collectors.toSet());
	}

	public static <T> void assertRefused(Outcome<T> outcome, RefusalCode code, String element) {
		Refusal r = onlyRefusal(outcome);
		assertEquals(code, r.code());
		assertEquals(element, r.site().element());
	}
}
