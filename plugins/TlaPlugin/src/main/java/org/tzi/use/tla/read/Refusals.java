package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.tzi.use.tla.api.ElementRef;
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
	private final List<Optional<ElementRef>> owners = new ArrayList<>();
	private Optional<ElementRef> owner = Optional.empty();
	private final Map<OpRef, MOperation> queries = new LinkedHashMap<>();
	private final Kinds kinds;

	Refusals(Set<RefusalCode> disabled, Kinds kinds) {
		this.disabled = disabled;
		this.kinds = kinds;
	}

	Kinds kinds() {
		return kinds;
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
		if (seen.add(code + "|" + element + "|" + owner.map(o -> o.kind() + " " + o).orElse("") + "|" + refusal.message())) {
			list.add(refusal);
			owners.add(owner);
		}
	}

	/**
	 * Ties every refusal raised until {@link #leave()} to the element being lowered, because a site string can name
	 * several elements: an invariant prints like an attribute or an operation of its class.
	 */
	void enter(ElementRef element) {
		owner = Optional.of(element);
	}

	void leave() {
		owner = Optional.empty();
	}

	/** The element entered when the refusal at this index of {@link #all()} was raised. */
	Optional<ElementRef> owner(int index) {
		return owners.get(index);
	}

	/** Whether a refusal names this element: its site prints the element, and it was raised for no other entered element. */
	boolean refused(ElementRef element) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).site().element().equals(element.toString()) && owners.get(i).map(element::equals).orElse(true)) {
				return true;
			}
		}
		return false;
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
