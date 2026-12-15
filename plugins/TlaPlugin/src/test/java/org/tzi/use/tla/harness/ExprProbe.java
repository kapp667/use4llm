package org.tzi.use.tla.harness;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * The probes and judges of the U11 claims b-2 and n-1. A probe adds one operator to the generated spec that prints what the
 * claim compares (Row as the only invariant, or an ASSUME), and TLC prints one line per state or per input. The judge side is
 * USE's own evaluator, asked through the real shell. A run that prints no state count or that TLC fails fails with TLC's output.
 */
public final class ExprProbe {
	private static final Pattern DISTINCT = Pattern.compile("(\\d+) distinct states found");
	private static final Pattern USE_SEQUENCE = Pattern.compile("^-> Sequence\\{([^}]*)\\} : Sequence\\(Integer\\)$");
	private static final Pattern DIV_MOD_ROW = Pattern.compile("^<<(-?\\d+), (-?\\d+), <<(-?\\w+), (-?\\w+)>>>>$");

	/** What TLC printed: its state count (0 for an ASSUME probe), whether it ended without an error, and the printed rows. */
	public record Printed(int distinct, boolean noError, Set<String> rows) {
	}

	private ExprProbe() {
	}

	private static String insertBeforeEnd(String tla, String text) {
		int end = tla.lastIndexOf("\n====");
		if (end < 0) {
			throw new AssertionError("no module end in the generated spec");
		}
		return tla.substring(0, end) + "\n" + text + tla.substring(end);
	}

	private static Printed tlc(String module, String tla, String cfg) {
		try {
			Path dir = Env.tempDir("expr-probe");
			Files.writeString(dir.resolve(module + ".tla"), tla);
			Files.writeString(dir.resolve(module + ".cfg"), cfg);
			List<String> output = ChoiceJudges.tlc(dir, module);
			String text = String.join("\n", output);
			Matcher m = DISTINCT.matcher(text);
			int distinct = m.find() ? Integer.parseInt(m.group(1)) : 0;
			boolean noError = text.contains("Model checking completed. No error has been found.");
			if (!noError && distinct == 0) {
				throw new AssertionError("TLC gave neither a verdict nor a state count:\n" + text);
			}
			Set<String> rows = new TreeSet<>(output.stream().filter(l -> l.startsWith("<<") && l.endsWith(">>")).toList());
			return new Printed(distinct, noError, rows);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** TLC on the spec with the operator definition added and Row as the only invariant. */
	public static Printed withRowInvariant(GeneratedSpec spec, String rowDefinition) {
		StringBuilder cfg = new StringBuilder();
		for (String line : spec.cfg().lines().toList()) {
			if (!line.startsWith("INVARIANT")) {
				cfg.append(line).append('\n');
			}
		}
		return tlc(spec.main().name().value(), insertBeforeEnd(spec.main().tla(), rowDefinition), cfg + "INVARIANT Row\n");
	}

	/** TLC on the spec with an ASSUME that prints the rows when TLC loads the module. */
	public static Printed withAssume(GeneratedSpec spec, String assume) {
		return tlc(spec.main().name().value(), insertBeforeEnd(spec.main().tla(), assume), spec.cfg());
	}

	/** The row of a tuple as "a b x y" for the div and mod table, where TLC prints Undef and USE prints null as U. */
	public static Set<String> divModRows(Set<String> printed) {
		Set<String> rows = new TreeSet<>();
		for (String line : printed) {
			Matcher m = DIV_MOD_ROW.matcher(line);
			if (m.matches()) {
				rows.add(m.group(1) + " " + m.group(2) + " " + undef(m.group(3)) + " " + undef(m.group(4)));
			}
		}
		return rows;
	}

	private static String undef(String value) {
		return value.equals("Undef") || value.equals("null") ? "U" : value;
	}

	/** USE's own values of a div b and a.mod(b), one row "a b div mod" for each pair, from one run of the real shell. */
	public static Set<String> useDivModRows(Path model, int minA, int maxA, int minB, int maxB) {
		List<String> commands = new ArrayList<>();
		List<String> pairs = new ArrayList<>();
		for (int a = minA; a <= maxA; a++) {
			for (int b = minB; b <= maxB; b++) {
				commands.add("? Sequence{" + a + ", " + b + ", " + a + " div " + b + ", (" + a + ").mod(" + b + ")}");
				pairs.add(a + " " + b);
			}
		}
		UseShell.Run run = UseShell.run(Env.tempDir("expr-use"), Optional.of(model), false, commands.toArray(String[]::new));
		Set<String> rows = new TreeSet<>();
		for (String line : run.lines()) {
			Matcher m = USE_SEQUENCE.matcher(line.trim());
			if (m.matches()) {
				String[] v = m.group(1).split(",");
				rows.add(undef(v[0].trim()) + " " + undef(v[1].trim()) + " " + undef(v[2].trim()) + " " + undef(v[3].trim()));
			}
		}
		if (rows.size() != pairs.size()) {
			throw new AssertionError("USE answered " + rows.size() + " of " + pairs.size() + " queries:\n" + run.transcript());
		}
		return rows;
	}

	/** The rows "n fact(3) twice(2) fact(n)" of the query model in the state reached by each call path, from one run of the real shell. */
	public static Set<String> useQueryRows(Path model, List<List<String>> paths) {
		List<String> commands = new ArrayList<>();
		for (List<String> path : paths) {
			commands.add("reset");
			commands.add("!create c : C");
			path.forEach(call -> commands.add("!c." + call + "()"));
			commands.add("? Sequence{c.n, c.fact(3), c.twice(2), c.fact(c.n)}");
		}
		UseShell.Run run = UseShell.run(Env.tempDir("expr-use"), Optional.of(model), false, commands.toArray(String[]::new));
		Set<String> rows = new TreeSet<>();
		for (String line : run.lines()) {
			Matcher m = USE_SEQUENCE.matcher(line.trim());
			if (m.matches()) {
				rows.add("<<" + String.join(", ", java.util.Arrays.stream(m.group(1).split(",")).map(String::trim).toList()) + ">>");
			}
		}
		if (rows.isEmpty() || !run.matching("Error").isEmpty()) {
			throw new AssertionError("USE gave no rows, or an error:\n" + run.transcript());
		}
		return rows;
	}

	/** The verdict line of USE's check on core.use with no call, one call and two calls of inc. */
	public static List<String> useCoreChecks(Path model) {
		UseShell.Run run = UseShell.run(Env.tempDir("expr-core"), Optional.of(model), false,
				"!create c : C", "check", "!c.inc()", "check", "!c.inc()", "check");
		return run.lines().stream().filter(l -> l.startsWith("checked ") && l.contains(" invariants")).toList();
	}
}
