package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.tzi.use.tla.support.Json;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;

/**
 * Runs several cases in one USE process: each case opens its own model and runs one tla line. A case's console lines are
 * those the plugin printed between its open and the next one, and its verdict file is the one its line wrote.
 */
final class PluginBatch {
	/** A model, and the words after {@code tla} on its line. The last word is the output folder. */
	record Case(String id, String model, String words) {
		/** A case whose line is {@code tla <id>}: it generates and runs no TLC. */
		static Case generate(String id, String model) {
			return new Case(id, model, id);
		}
	}

	record Result(List<String> console, Path out, String transcript) {
		List<String> files() {
			try (Stream<Path> s = Files.list(out)) {
				return s.map(p -> p.getFileName().toString()).sorted().toList();
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}

		Map<String, Object> verdict() {
			return PluginBatch.verdict(out);
		}

		/** One refusal: its console line, and a verdict file, the only file, that holds the same code, site and message. */
		void assertRefused(String code, String site, String message) {
			assertEquals(List.of("tla: " + code + " " + site + ": " + message), console, transcript);
			assertEquals("refused", verdict().get("outcome"), transcript);
			assertEquals(4L, verdict().get("exit_status"), transcript);
			assertEquals(List.of(Map.of("code", code, "site", site, "message", message)), verdict().get("refusals"), transcript);
			assertEquals(List.of("tla-verdict.json"), files(), transcript);
		}
	}

	private PluginBatch() {
	}

	static Map<String, Object> verdict(Path out) {
		try {
			return Json.object(Files.readString(out.resolve("tla-verdict.json")));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	static Path write(Path file, String text) {
		try {
			Files.createDirectories(file.getParent());
			return Files.writeString(file, text);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The plugin's console lines, without the prefixes that USE puts before them. */
	static List<String> pluginLines(List<String> lines) {
		return lines.stream().filter(l -> l.contains("tla: ")).map(l -> l.substring(l.indexOf("tla: "))).toList();
	}

	static Map<String, Result> run(Path cwd, List<Case> cases) {
		List<String> commands = new ArrayList<>();
		for (Case c : cases) {
			write(cwd.resolve(c.id() + ".use"), c.model());
			commands.add("open " + c.id() + ".use");
			commands.add("tla " + c.words());
		}
		Run run = UseShell.run(cwd, Optional.of(cwd.resolve(cases.get(0).id() + ".use")), false, commands.toArray(String[]::new));
		Map<String, Result> results = new LinkedHashMap<>();
		int from = 0;
		for (int i = 0; i < cases.size(); i++) {
			Case c = cases.get(i);
			int start = next(run.lines(), from, "> open " + c.id() + ".use");
			int end = i + 1 < cases.size() ? next(run.lines(), start + 1, "> open " + cases.get(i + 1).id() + ".use") : run.lines().size();
			List<String> segment = run.lines().subList(start, end);
			// A model that does not compile would leave the model of the case before loaded.
			assertEquals(1, segment.stream().filter(l -> l.startsWith("Model ")).count(), "the model of " + c.id() + " must load:\n" + String.join("\n", segment));
			String folder = c.words().substring(c.words().lastIndexOf(' ') + 1);
			results.put(c.id(), new Result(pluginLines(segment), cwd.resolve(folder), String.join("\n", segment)));
			from = end;
		}
		return results;
	}

	private static int next(List<String> lines, int from, String end) {
		for (int i = from; i < lines.size(); i++) {
			if (lines.get(i).endsWith(end)) {
				return i;
			}
		}
		throw new AssertionError("no line ends with " + end + ":\n" + String.join("\n", lines));
	}
}
