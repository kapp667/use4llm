package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.uml.mm.MAssociation;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MModel;

/**
 * USE's own state graph of a model: a breadth-first search with {@code step} through one shell that reads its commands from
 * a pipe. A state is the objects with their attributes, the links and the position of each process. A local of a process is
 * not part of it. A step that asks for a choice is taken once with each of them.
 */
final class UseStates {
	private static final Pattern PROMPT = Pattern.compile("^(use> |> )+");
	private static final Pattern IDLE = Pattern.compile("disabled|blocked|is done");
	private static final Pattern CHOICE = Pattern.compile("(?:: |, )(\\d+) for ");

	private final Process use;
	private final PrintStream in;
	private final BufferedReader out;
	private int marks;

	private UseStates(Path model) throws IOException {
		Path home = Env.useHome();
		use = new ProcessBuilder(Env.java("-jar", home.resolve("lib/use-gui.jar").toString(), "-H=" + home, "-nogui", "-nr", model.toString()))
				.redirectErrorStream(true).start();
		CompletableFuture.delayedExecutor(120, TimeUnit.SECONDS).execute(use::destroyForcibly);
		in = new PrintStream(use.getOutputStream(), true, StandardCharsets.UTF_8);
		out = use.inputReader(StandardCharsets.UTF_8);
	}

	/**
	 * The number of states that USE reaches from the model's setup, which is its script up to the first {@code check}, by
	 * steps of the processes in every order. Fails when a step breaks a contract or ends in an error, and when USE rejects a
	 * state.
	 */
	static int count(String name, String... processes) {
		String text = Env.resource(name + ".use");
		List<String> setup = Arrays.stream(Env.resource(name + ".cmd").split("\n")).takeWhile(l -> !l.equals("check")).toList();
		String query = query(Models.compile(text));
		try {
			UseStates shell = new UseStates(Files.writeString(Env.tempDir("states").resolve("m.use"), text));
			try {
				return shell.search(setup, query, List.of(processes));
			} finally {
				shell.use.destroy();
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private int search(List<String> setup, String query, List<String> processes) throws IOException {
		Set<String> seen = new HashSet<>();
		Deque<List<String>> queue = new ArrayDeque<>();
		restart(setup, List.of());
		seen.add(observe(query));
		assertAccepted(List.of());
		queue.add(List.of());
		while (!queue.isEmpty()) {
			List<String> path = queue.remove();
			Deque<String> steps = new ArrayDeque<>(processes);
			while (!steps.isEmpty()) {
				String step = steps.remove();
				restart(setup, path);
				List<String> said = run("step " + step);
				String all = String.join("\n", said);
				if (all.contains("needs a choice")) {
					CHOICE.matcher(all).results().map(m -> step + " " + m.group(1)).distinct().forEach(steps::add);
					continue;
				}
				if (said.stream().anyMatch(l -> l.contains("rror") && !IDLE.matcher(l).find())) {
					fail("USE cannot run step " + step + " after " + path + ":\n" + all);
				}
				// A process that stops at an await has not moved, whatever position USE then shows for it.
				if (said.stream().anyMatch(l -> l.startsWith("Process ") && l.contains(" blocked at "))) {
					continue;
				}
				String there = observe(query);
				if (seen.add(there)) {
					List<String> next = Stream.concat(path.stream(), Stream.of(step)).toList();
					assertAccepted(next);
					queue.add(next);
				}
			}
		}
		return seen.size();
	}

	private void restart(List<String> setup, List<String> path) throws IOException {
		run("reset");
		for (String command : setup) {
			run(command);
		}
		for (String step : path) {
			run("step " + step);
		}
	}

	private String observe(String query) throws IOException {
		String state = run(query).stream().filter(l -> l.startsWith("-> ")).findFirst().orElseThrow(() -> new AssertionError("USE shows no state for " + query));
		return state + run("step").stream().filter(l -> l.startsWith("Process ")).toList();
	}

	private void assertAccepted(List<String> path) throws IOException {
		List<String> said = run("check");
		assertFalse(said.stream().anyMatch(l -> l.contains("FAILED") || l.contains("N/A") || l.contains("violat")),
				"USE rejects the state after " + path + ":\n" + String.join("\n", said));
	}

	/** The lines that USE prints for one command. A mark after it says where they end. */
	private List<String> run(String command) throws IOException {
		String mark = "'mark" + ++marks + "' : String";
		in.println(command);
		in.println("?'mark" + marks + "'");
		List<String> lines = new ArrayList<>();
		for (String line = out.readLine(); line != null; line = out.readLine()) {
			if (line.contains(mark)) {
				return lines;
			}
			lines.add(PROMPT.matcher(line).replaceFirst(""));
		}
		throw new AssertionError("USE ended at " + command + ":\n" + String.join("\n", lines));
	}

	/** One OCL expression that shows every object with its attributes, and every link. */
	private static String query(MModel model) {
		List<String> fields = new ArrayList<>();
		for (MClass c : model.classes().stream().sorted().toList()) {
			StringBuilder object = new StringBuilder("o = o");
			c.attributes().forEach(a -> object.append(", ").append(a.name()).append(" = o.").append(a.name()));
			fields.add("s" + c.name() + " = " + c.name() + ".allInstances()->collectNested(o | Tuple{" + object + "})");
		}
		for (MAssociation a : model.associations()) {
			fields.add("l" + a.name() + " = " + a.name() + ".allInstances()");
		}
		return "?Tuple{" + String.join(", ", fields) + "}";
	}
}
