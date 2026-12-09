package org.tzi.use.tla.harness;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The coverage test: ids, live rows and the U13 rule. Each problem names the row. */
public final class CoverageCheck {
	private CoverageCheck() {
	}

	public static boolean isLive(CoverageRow row, Set<UnitId> closed) {
		return closed.contains(row.unit());
	}

	public static List<String> problems(List<CoverageRow> rows, Set<String> claimIds, Set<UnitId> closed) {
		List<String> problems = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (CoverageRow row : rows) {
			String id = row.id().value();
			if (!seen.add(id)) {
				problems.add("duplicate id " + id);
			}
			if (!claimIds.contains(id)) {
				problems.add("id " + id + " is in no claims file");
			}
			if (isLive(row, closed) && row.mutation().isEmpty()) {
				problems.add("live row " + id + " has no mutation");
			}
		}
		for (String id : claimIds) {
			if (!seen.contains(id)) {
				problems.add("claim " + id + " has no row");
			}
		}
		if (closed.contains(new UnitId(13)) && rows.stream().anyMatch(r -> !isLive(r, closed))) {
			problems.add("unit U13 is closed and a row is still pending: "
					+ rows.stream().filter(r -> !isLive(r, closed)).map(r -> r.id().value()).findFirst().orElse(""));
		}
		return problems;
	}
}
