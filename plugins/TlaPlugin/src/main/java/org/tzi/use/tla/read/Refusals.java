package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Site;
import org.tzi.use.uml.mm.MOperation;

/** The refusals of one lowering run, in the order raised, without repeats. A disabled code raises nothing. */
final class Refusals {
	private final Set<RefusalCode> disabled;
	private final Set<String> seen = new LinkedHashSet<>();
	private final List<Refusal> list = new ArrayList<>();
	private final Map<OpRef, MOperation> queries = new LinkedHashMap<>();

	Refusals(Set<RefusalCode> disabled) {
		this.disabled = disabled;
	}

	boolean isDisabled(RefusalCode code) {
		return disabled.contains(code);
	}

	/** Records the refusal unless its code is disabled or the same one is already recorded. */
	void refuse(RefusalCode code, String element, Object... args) {
		if (disabled.contains(code)) {
			return;
		}
		Refusal refusal = Refusal.of(code, Site.of(element), args);
		if (seen.add(code + "|" + element + "|" + refusal.message())) {
			list.add(refusal);
		}
	}

	boolean refused(String element) {
		return list.stream().anyMatch(r -> r.site().element().equals(element));
	}

	/** Notes a query operation that an expression calls, so that StateLowering lowers it once. */
	void noteQuery(OpRef ref, MOperation op) {
		queries.putIfAbsent(ref, op);
	}

	/** The noted queries, in the order first noted. */
	Map<OpRef, MOperation> queries() {
		return queries;
	}

	List<Refusal> all() {
		return list;
	}
}
