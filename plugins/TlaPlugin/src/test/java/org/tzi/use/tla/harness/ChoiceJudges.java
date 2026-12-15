package org.tzi.use.tla.harness;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.State;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * The judges of the choice claims of U7, written apart from the plugin. A hand-written PlusCal or TLA+ judge (the files
 * of resources/judges) is run by TLC with its state dump. USE's own side is a breadth-first search through the real
 * shell over {@code step <worker> <choice>...}. Every side is projected on the same rows, one per reachable state.
 */
public final class ChoiceJudges {
	private static final Pattern VAR = Pattern.compile("^/\\\\ (\\w+) = (.*)$");
	private static final Pattern QUOTED = Pattern.compile("\"(\\w+)\"");
	private static final Pattern WORKER_PC = Pattern.compile("Worker_(\\d+) :> \"(\\w+)\"");
	private static final Pattern WRAPPED = Pattern.compile("^\\(\\w+ :> (.*)\\)$");
	private static final Pattern ECHO = Pattern.compile("^\\S+\\.cmd> .*");
	private static final Pattern PROCESS = Pattern.compile("Process (w\\d) (?:at label (\\w+)|blocked at .+|is (done))\\.");
	private static final Pattern TUPLE = Pattern.compile("-> Tuple\\{x=(-?\\d+),held=(Set\\{[^}]*\\})\\}.*");
	private static final String SETUP = "reset\n!create p : Pool\n!p.x := 0\n!p.free := Set{1,2}\n!p.held := Set{}\n"
			+ "!create w1 : Worker\n!w1.p := p\n!create w2 : Worker\n!w2.p := p\n";

	/** The result of a judge run: TLC's output lines and the states of its dump, one map from variable to value each. */
	public record Judged(List<String> output, List<Map<String, String>> states) {
	}

	private ChoiceJudges() {
	}

	/** Runs TLC on the judge module of resources/judges with the cfg that goes with it, deadlock checking as the cfg says. */
	public static Judged judge(String module) {
		try {
			Path dir = Env.tempDir("judge-" + module);
			Files.writeString(dir.resolve(module + ".tla"), Env.resource("judges/" + module + ".tla"));
			Files.writeString(dir.resolve(module + ".cfg"), Env.resource("judges/" + module + ".cfg"));
			Path dump = dir.resolve("states.dump");
			List<String> output = tlc(dir, module, "-dump", dump.toString());
			return new Judged(output, dumpStates(Files.readString(dump)));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** TLC with one worker on the module in dir, with extra arguments before the module. Fails on a run that exceeds 180 s. */
	public static List<String> tlc(Path dir, String module, String... extra) {
		List<String> args = new ArrayList<>(List.of("-XX:+UseParallelGC", "-cp", Env.tlcJar().toString(), "tlc2.TLC", "-workers", "1", "-config", module + ".cfg",
				"-metadir", Env.tempDir("tlc-meta").toString()));
		args.addAll(List.of(extra));
		args.add(module);
		try {
			Process p = new ProcessBuilder(Env.java(args.toArray(String[]::new))).directory(dir.toFile()).redirectErrorStream(true).start();
			String text = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			if (!p.waitFor(180, TimeUnit.SECONDS)) {
				p.destroyForcibly();
				throw new AssertionError("TLC did not end in 180 seconds:\n" + text);
			}
			return text.lines().toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError(e);
		}
	}

	private static List<Map<String, String>> dumpStates(String dump) {
		List<Map<String, String>> states = new ArrayList<>();
		for (String block : dump.split("State \\d+:\\n")) {
			Map<String, String> values = new LinkedHashMap<>();
			String last = null;
			for (String line : block.lines().toList()) {
				Matcher m = VAR.matcher(line.strip());
				if (m.matches()) {
					last = m.group(1);
					values.put(last, m.group(2));
				} else if (last != null && !line.isBlank()) {
					// TLC wraps a long value over several lines: the continuation belongs to the variable above.
					values.put(last, values.get(last) + " " + line.strip());
				}
			}
			if (!values.isEmpty()) {
				states.add(values);
			}
		}
		return states;
	}

	/** A value in a canonical form: a set of integers sorted without spaces (USE does not print sets in TLC's order), else the text. */
	static String canonical(String value) {
		Matcher m = Pattern.compile("^(?:Set)?\\{([^}]*)\\}$").matcher(value.strip());
		if (!m.matches()) {
			return value.strip();
		}
		TreeSet<Integer> elements = new TreeSet<>();
		for (String e : m.group(1).split(",")) {
			if (!e.isBlank()) {
				elements.add(Integer.parseInt(e.strip()));
			}
		}
		return "{" + String.join(",", elements.stream().map(String::valueOf).toList()) + "}";
	}

	/** The rows (x, held, pc of each worker) of the states of a hand-written judge with the variables x, held and the tuple pc. */
	public static Set<String> choiceRows(Judged judged) {
		Set<String> rows = new TreeSet<>();
		for (Map<String, String> s : judged.states()) {
			List<String> pcs = new ArrayList<>();
			Matcher m = QUOTED.matcher(s.get("pc"));
			while (m.find()) {
				pcs.add(m.group(1));
			}
			rows.add("x=" + s.get("x") + " held=" + canonical(s.get("held")) + " pc=" + String.join(",", pcs));
		}
		return rows;
	}

	/** The same rows for the plugin's spec of a model with the classes Pool (x, held) and Worker (the process run). */
	public static Set<String> generatedChoiceRows(Collection<State> states) {
		Set<String> rows = new TreeSet<>();
		for (State state : states) {
			if (state.values().get("Pool").equals("{}")) {
				continue;
			}
			TreeMap<Integer, String> byWorker = new TreeMap<>();
			Matcher m = WORKER_PC.matcher(state.values().get("Worker_run_pc"));
			while (m.find()) {
				byWorker.put(Integer.parseInt(m.group(1)), m.group(2));
			}
			rows.add("x=" + unwrap(state, "Pool_x") + " held=" + canonical(unwrap(state, "Pool_held")) + " pc=" + String.join(",", byWorker.values()));
		}
		return rows;
	}

	/** The rows (s, ok, n) of the Pick judge. */
	public static Set<String> pickRows(Judged judged) {
		Set<String> rows = new TreeSet<>();
		judged.states().forEach(s -> rows.add("s=" + canonical(s.get("s")) + " ok=" + s.get("ok") + " n=" + s.get("n")));
		return rows;
	}

	/** The same rows for the Pool_1 of the plugin's spec of pick.use. */
	public static Set<String> generatedPickRows(Collection<State> states) {
		Set<String> rows = new TreeSet<>();
		for (State state : states) {
			if (!state.values().get("Pool").equals("{}")) {
				rows.add("s=" + canonical(unwrap(state, "Pool_s")) + " ok=" + unwrap(state, "Pool_ok") + " n=" + unwrap(state, "Pool_n"));
			}
		}
		return rows;
	}

	private static String unwrap(State state, String variable) {
		Matcher m = WRAPPED.matcher(state.values().get(variable));
		if (!m.matches()) {
			throw new AssertionError(variable + " holds no single object: " + state.values().get(variable));
		}
		return m.group(1);
	}

	/**
	 * The rows of the states that USE reaches from the objects of the model by {@code step w1 c...} and {@code step w2 c...} with one or two choices,
	 * for a model whose one Pool p has x, free = {1, 2} and held, and whose two Workers w1 and w2 each run one process step with
	 * two choices. A step with the wrong number of choices, an await that is false in its branch or a choice out of range fails
	 * and USE undoes it, so a failed move adds no state. One shell run covers one level of the search: each path is a block that
	 * resets the system, builds the objects, replays its steps and takes its last move.
	 */
	public static Set<String> useRows(Path model) {
		Map<String, List<String>> reached = new LinkedHashMap<>();
		List<List<String>> frontier = List.of(List.of());
		while (!frontier.isEmpty()) {
			List<List<String>> paths = new ArrayList<>();
			for (List<String> path : frontier) {
				if (reached.isEmpty()) {
					paths.add(path);
					continue;
				}
				for (String move : moves()) {
					List<String> next = new ArrayList<>(path);
					next.add(move);
					paths.add(next);
				}
			}
			List<List<String>> fresh = new ArrayList<>();
			List<String> rows = runPaths(model, paths);
			for (int i = 0; i < paths.size(); i++) {
				if (rows.get(i) != null && !reached.containsKey(rows.get(i))) {
					reached.put(rows.get(i), paths.get(i));
					fresh.add(paths.get(i));
				}
			}
			frontier = fresh;
		}
		return new TreeSet<>(reached.keySet());
	}

	private static List<String> moves() {
		List<String> moves = new ArrayList<>();
		for (String w : List.of("w1", "w2")) {
			for (int a = 1; a <= 2; a++) {
				moves.add("step " + w + " " + a);
				for (int b = 1; b <= 2; b++) {
					moves.add("step " + w + " " + a + " " + b);
				}
			}
		}
		return moves;
	}

	/** The row of the state after each path, or null for a path whose last move failed. One shell run for all. */
	private static List<String> runPaths(Path model, List<List<String>> paths) {
		StringBuilder script = new StringBuilder();
		for (int i = 0; i < paths.size(); i++) {
			List<String> path = paths.get(i);
			script.append("?'B ").append(i).append("'\n").append(SETUP);
			for (String move : path.subList(0, Math.max(0, path.size() - 1))) {
				script.append(move).append('\n');
			}
			if (!path.isEmpty()) {
				script.append("?'M ").append(i).append("'\n").append(path.get(path.size() - 1)).append('\n');
			}
			script.append("step\n?Tuple{x = p.x, held = p.held}\n");
		}
		var run = UseShell.run(Env.tempDir("use-bfs"), Optional.of(model), false, script.toString().split("\n"));
		List<String> rows = new ArrayList<>();
		List<String> block = null;
		for (String line : run.lines()) {
			if (ECHO.matcher(line).matches()) {
				continue;
			}
			if (line.startsWith("-> 'B ")) {
				if (block != null) {
					rows.add(row(block));
				}
				block = new ArrayList<>();
			} else if (block != null) {
				block.add(line);
			}
		}
		if (block != null) {
			rows.add(row(block));
		}
		if (rows.size() != paths.size()) {
			throw new AssertionError("USE gave " + rows.size() + " blocks for " + paths.size() + " paths:\n" + run.transcript());
		}
		return rows;
	}

	/** The row of one block, or null when its last move failed. */
	private static String row(List<String> block) {
		boolean moved = false;
		boolean failed = false;
		Map<String, String> pc = new TreeMap<>();
		String x = null;
		String held = null;
		for (String line : block) {
			Matcher p = PROCESS.matcher(line);
			Matcher t = TUPLE.matcher(line);
			if (line.startsWith("-> 'M ")) {
				moved = true;
			} else if (moved && line.startsWith("Error:")) {
				failed = true;
			} else if (t.matches()) {
				x = t.group(1);
				held = canonical(t.group(2));
			} else if (p.matches()) {
				pc.put(p.group(1), p.group(3) != null ? "Done" : p.group(2));
			}
		}
		if (failed) {
			return null;
		}
		if (x == null || pc.size() != 2) {
			throw new AssertionError("no state in the block of the shell output:\n" + String.join("\n", block));
		}
		return "x=" + x + " held=" + held + " pc=" + String.join(",", pc.values());
	}

	/** A resource model written to a file, for the shell. */
	public static Path modelFile(String resource) {
		try {
			Path file = Env.tempDir("model").resolve(Path.of(resource).getFileName());
			Files.writeString(file, Env.resource(resource));
			return file;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
