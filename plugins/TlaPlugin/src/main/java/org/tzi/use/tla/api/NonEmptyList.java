package org.tzi.use.tla.api;

import java.util.ArrayList;
import java.util.List;

public record NonEmptyList<T>(T head, List<T> tail) {
	public NonEmptyList {
		tail = List.copyOf(tail);
	}

	public List<T> toList() {
		List<T> all = new ArrayList<>(tail.size() + 1);
		all.add(head);
		all.addAll(tail);
		return List.copyOf(all);
	}
}
