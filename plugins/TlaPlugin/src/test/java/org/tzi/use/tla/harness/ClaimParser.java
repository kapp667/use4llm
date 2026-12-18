package org.tzi.use.tla.harness;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.RefusalCode;

/** Reads coverage.tsv and closed-units.txt into typed values. */
public final class ClaimParser {
	private static final String HEADER = "id\tstatus\tanswered_by\tunit\tpredicate\tmutation\tnote";
	private static final Pattern PREDICATE = Pattern.compile("([A-Za-z]+)(?:\\((.*)\\))?");

	private ClaimParser() {
	}

	public static List<CoverageRow> parse(String tsv) {
		List<String> lines = tsv.lines().toList();
		if (lines.isEmpty() || !lines.get(0).equals(HEADER)) {
			throw new ClaimFormatException("<header>", "expected " + HEADER);
		}
		List<CoverageRow> rows = new ArrayList<>();
		for (String line : lines.subList(1, lines.size())) {
			String[] c = line.split("\t", -1);
			String id = c[0];
			if (c.length != 7) {
				throw new ClaimFormatException(id, "needs 7 columns, has " + c.length);
			}
			try {
				rows.add(new CoverageRow(new ClaimId(id), ClaimStatus.valueOf(c[1]), Arrays.asList(c[2].split(",")),
						UnitId.parse(c[3]), parsePredicate(id, c[4]), c[5].equals("-") ? Optional.empty() : Optional.of(c[5]), c[6]));
			} catch (IllegalArgumentException e) {
				if (e instanceof ClaimFormatException) {
					throw e;
				}
				throw new ClaimFormatException(id, e.getMessage());
			}
		}
		return rows;
	}

	public static ClaimPredicate parsePredicate(String id, String cell) {
		Matcher m = PREDICATE.matcher(cell);
		if (!m.matches()) {
			throw new ClaimFormatException(id, "bad predicate " + cell);
		}
		String arg = m.group(2);
		return switch (m.group(1)) {
			case "VerdictEquals" -> noArg(id, cell, arg, new ClaimPredicate.VerdictEquals());
			case "InitialStateEqual" -> noArg(id, cell, arg, new ClaimPredicate.InitialStateEqual());
			case "DistinctStatesEqual" -> new ClaimPredicate.DistinctStatesEqual(number(id, cell, arg));
			case "TraceLengthEqual" -> new ClaimPredicate.TraceLengthEqual(number(id, cell, arg));
			case "ReachableValuesEqual" -> new ClaimPredicate.ReachableValuesEqual(text(id, cell, arg));
			case "ValuesPerStateEqual" -> new ClaimPredicate.ValuesPerStateEqual(text(id, cell, arg));
			case "Refused" -> refused(id, cell, arg);
			case "Removed" -> removed(id, cell, arg);
			default -> throw new ClaimFormatException(id, "unknown predicate " + cell);
		};
	}

	private static ClaimPredicate noArg(String id, String cell, String arg, ClaimPredicate predicate) {
		if (arg != null) {
			throw new ClaimFormatException(id, "predicate takes no argument: " + cell);
		}
		return predicate;
	}

	private static int number(String id, String cell, String arg) {
		try {
			return Integer.parseInt(arg == null ? "" : arg.trim());
		} catch (NumberFormatException e) {
			throw new ClaimFormatException(id, "predicate needs an integer: " + cell);
		}
	}

	private static String text(String id, String cell, String arg) {
		if (arg == null || arg.isBlank()) {
			throw new ClaimFormatException(id, "predicate needs an argument: " + cell);
		}
		return arg.trim();
	}

	private static ClaimPredicate removed(String id, String cell, String arg) {
		return switch (refused(id, cell, arg)) {
			case ClaimPredicate.Refused r -> new ClaimPredicate.Removed(r.code(), r.element());
			default -> throw new ClaimFormatException(id, "Removed needs a code and an element: " + cell);
		};
	}

	private static ClaimPredicate refused(String id, String cell, String arg) {
		String[] parts = arg == null ? new String[0] : arg.split(",", 2);
		if (parts.length != 2) {
			throw new ClaimFormatException(id, "Refused needs a code and an element: " + cell);
		}
		try {
			return new ClaimPredicate.Refused(RefusalCode.valueOf(parts[0].trim()), parts[1].trim());
		} catch (IllegalArgumentException e) {
			throw new ClaimFormatException(id, "unknown refusal code " + parts[0].trim());
		}
	}

	/** closed-units.txt: one Un per line. */
	public static Set<UnitId> closedUnits(String text) {
		Set<UnitId> units = new LinkedHashSet<>();
		text.lines().map(String::trim).filter(l -> !l.isEmpty()).forEach(l -> units.add(UnitId.parse(l)));
		return units;
	}
}
