package org.tzi.use.tla.harness;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.support.Env;

/**
 * The probe of the U10 claims. The spec the plugin generates for the lock models (a class Lock, workers W with an id, the
 * invariants EnP1 and EnP2 that read the enabled value of each worker) gets one operator, Row, that prints a state as
 * (pc of p1, pc of p2, n, free, EnP1, EnP2), and the cfg checks Row instead of the invariants. TLC then prints one row per
 * distinct state. A hand-written PlusCal judge prints the same row, with ENABLED of each process.
 */
public final class EnabledProbe {
	private static final Pattern DISTINCT = Pattern.compile("(\\d+) distinct states found");

	/** The distinct states TLC counted, and the sorted distinct rows it printed. */
	public record Rows(int distinct, List<String> rows) {
	}

	private EnabledProbe() {
	}

	/** The module text with the Row operator before the closing line. */
	public static String withRow(String tla) {
		int end = tla.lastIndexOf("\n====");
		if (end < 0) {
			throw new AssertionError("no module end in the generated spec");
		}
		String probe = "\nPcOf(i) == W_run_pc[CHOOSE w \\in W : W_id[w] = i]\nTheLock == CHOOSE l \\in Lock : TRUE\n"
				+ "Row == PrintT(<<PcOf(\"p1\"), PcOf(\"p2\"), Lock_n[TheLock], Lock_free[TheLock], EnP1, EnP2>>)";
		return tla.substring(0, end) + probe + tla.substring(end);
	}

	/** The cfg with every INVARIANT and CHECK_DEADLOCK line replaced by INVARIANT Row and CHECK_DEADLOCK FALSE. */
	public static String rowCfg(String cfg) {
		StringBuilder kept = new StringBuilder();
		for (String line : cfg.lines().toList()) {
			if (!line.startsWith("INVARIANT") && !line.startsWith("CHECK_DEADLOCK")) {
				kept.append(line).append('\n');
			}
		}
		return kept + "INVARIANT Row\nCHECK_DEADLOCK FALSE\n";
	}

	/** TLC on a module and its cfg, as written. A run that does not print its state count fails with TLC's output: it never counts as a result. */
	public static Rows run(String module, String tla, String cfg) {
		try {
			Path dir = Env.tempDir("enabled-probe");
			Files.writeString(dir.resolve(module + ".tla"), tla);
			Files.writeString(dir.resolve(module + ".cfg"), cfg);
			return rows(ChoiceJudges.tlc(dir, module));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The generated spec of a module, probed, with TLC's rows. */
	public static Rows probed(String module, String tla, String cfg) {
		return run(module, withRow(tla), rowCfg(cfg));
	}

	/** The hand-written judge of resources/judges/u10/<folder>: its module Lock and its cfg, which print the same rows. */
	public static Rows judge(String folder) {
		return run("Lock", Env.resource("judges/u10/" + folder + "/Lock.tla"), Env.resource("judges/u10/" + folder + "/Lock.cfg"));
	}

	private static Rows rows(List<String> output) {
		String text = String.join("\n", output);
		Matcher m = DISTINCT.matcher(text);
		if (!m.find()) {
			throw new AssertionError("TLC gave no state count:\n" + text);
		}
		return new Rows(Integer.parseInt(m.group(1)), output.stream().filter(l -> l.startsWith("<<")).distinct().sorted().toList());
	}
}
