package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Json;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;

/**
 * The helpers of {@link VerdictFileTest} and {@link VerdictGeneratedAndUsageTest}. The claims are in two classes because one
 * class with all of them took up to 273 s in CI and once reached the 300 s timeout of a medium test.
 */
abstract class VerdictClaims {
	static final String VERDICT = "tla-verdict.json";

	static String check() {
		return "tla -check -tlc " + Env.tlcJar() + " out";
	}

	/** A fresh working folder that holds the model of test resource verdict/NAME.use. Returns the model file. */
	static Path stage(String name) {
		try {
			Path cwd = Env.tempDir("verdict-" + name);
			return Files.writeString(cwd.resolve(name + ".use"), Env.resource("verdict/" + name + ".use"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	static int quiet(Path model, String... commands) {
		return UseShell.exitCode(model.getParent(), model, commands);
	}

	static List<String> files(Path cwd, String folder) {
		Path out = cwd.resolve(folder);
		if (!Files.isDirectory(out)) {
			return List.of();
		}
		try (Stream<Path> list = Files.list(out)) {
			return list.map(p -> p.getFileName().toString()).sorted().toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The verdict file of the folder: one JSON object on one line with a trailing newline. */
	static Map<String, Object> verdict(Path cwd, String folder) throws IOException {
		String text = Files.readString(cwd.resolve(folder).resolve(VERDICT));
		assertTrue(text.endsWith("\n") && text.indexOf('\n') == text.length() - 1, "one line with a trailing newline: " + text);
		return Json.object(text);
	}

	/** The keys of the verdict file without the two that U16 adds. Every run that read the model has {@code slice}. */
	static List<String> topKeys(Map<String, Object> verdict) {
		assertTrue(verdict.containsKey("slice"), "a run that read the model writes its slice: " + verdict.keySet());
		return keys(verdict).stream().filter(k -> !k.equals("slice") && !k.equals("never_enabled")).toList();
	}

	@SuppressWarnings("unchecked")
	static List<Map<String, Object>> slice(Map<String, Object> verdict) {
		return (List<Map<String, Object>>) verdict.get("slice");
	}

	static List<String> removedWithCode(Map<String, Object> verdict) {
		return slice(verdict).stream().filter(e -> "removed".equals(e.get("status"))).map(e -> e.get("element") + ":" + e.get("code")).toList();
	}

	/** A run without -check on a whole model: the generated outcome, no counts, and every element translated. */
	static void assertGenerated(Path cwd, String model) throws IOException {
		Map<String, Object> verdict = verdict(cwd, "out");
		assertEquals(List.of("schema", "model", "outcome", "exit_status"), topKeys(verdict));
		assertEquals(model, verdict.get("model"));
		assertEquals("generated", verdict.get("outcome"));
		assertEquals(0L, verdict.get("exit_status"));
		assertTrue(slice(verdict).stream().allMatch(e -> "translated".equals(e.get("status"))), verdict.toString());
	}

	static List<String> keys(Map<String, Object> verdict) {
		return new ArrayList<>(verdict.keySet());
	}

	/** The {@code Error: tla:} lines of a run without -q: the console judge of a verdict. */
	static List<String> consoleErrors(Run run) {
		return run.matching("Error: tla: ");
	}

	@SuppressWarnings("unchecked")
	static List<Map<String, Object>> refusals(Map<String, Object> verdict) {
		return (List<Map<String, Object>>) verdict.get("refusals");
	}
}
