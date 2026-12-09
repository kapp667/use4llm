package org.tzi.use.tla.arch;

import java.util.ArrayList;
import java.util.List;
import org.tzi.use.tla.support.Env;

/**
 * The parameters of R4, R5 and R6, read from arch-rules.tsv, which the self-model generates.
 *
 * @param testPorts the class names of the test ports (R4)
 * @param useAllowed the package patterns that may use USE (R5)
 * @param constantsIn the package pattern that may declare a constant (R6)
 */
record ArchParameters(List<String> testPorts, List<String> useAllowed, String constantsIn) {
	static ArchParameters load() {
		return parse(Env.resource("arch-rules.tsv"));
	}

	/** Throws IllegalArgumentException on a malformed row, an unknown rule or a missing parameter. */
	static ArchParameters parse(String tsv) {
		List<String> lines = tsv.lines().toList();
		if (lines.isEmpty() || !lines.get(0).equals("rule\tvalue")) {
			throw new IllegalArgumentException("arch-rules.tsv needs the header rule, value");
		}
		List<String> testPorts = new ArrayList<>();
		List<String> useAllowed = new ArrayList<>();
		List<String> constantsIn = new ArrayList<>();
		for (String line : lines.subList(1, lines.size())) {
			String[] cells = line.split("\t", -1);
			if (cells.length != 2 || cells[1].isBlank()) {
				throw new IllegalArgumentException("malformed row: " + line);
			}
			switch (cells[0]) {
				case "test_port" -> testPorts.add(cells[1]);
				case "use_allowed" -> useAllowed.add(cells[1]);
				case "constants_in" -> constantsIn.add(cells[1]);
				default -> throw new IllegalArgumentException("unknown rule: " + cells[0]);
			}
		}
		if (testPorts.isEmpty() || useAllowed.isEmpty() || constantsIn.size() != 1) {
			throw new IllegalArgumentException("arch-rules.tsv needs a test_port, a use_allowed and one constants_in row");
		}
		return new ArchParameters(List.copyOf(testPorts), List.copyOf(useAllowed), constantsIn.get(0));
	}
}
