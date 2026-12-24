package org.tzi.use.tla.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.support.UseShell.Run;

/** What the shell shows for a construct that the plugin cannot translate: a slice, not a refusal of the whole model. */
public final class Removals {
	private Removals() {
	}

	/**
	 * {@code tla out} on the model prints the slice line with {@code element(CODE)} and a GENERATED_PARTIAL line that names the element, writes
	 * the spec of the rest and a verdict file with the removed entry, and exits 3 with -q. It prints no refusal line of the code.
	 */
	@SuppressWarnings("unchecked")
	public static void assertSliced(Path model, RefusalCode code, String element) throws IOException {
		Path cwd = Env.tempDir("sliced");
		Run run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertEquals(1, run.matching("tla: slice removed=").stream().filter(l -> l.contains(element + "(" + code + ")")).count(), run.transcript());
		assertEquals(1, run.matching("Error: tla: GENERATED_PARTIAL the spec leaves out ").stream().filter(l -> l.contains(element)).count(), run.transcript());
		assertTrue(run.matching("Error: tla: " + code + " ").isEmpty(), "the construct removes " + element + " and refuses nothing:\n" + run.transcript());
		assertEquals(3, UseShell.exitCode(Env.tempDir("sliced-q"), model, "tla out"));
		List<String> files = UseShell.outFiles(cwd);
		assertTrue(files.contains("tla-verdict.json") && files.stream().anyMatch(f -> f.endsWith(".tla")) && files.stream().anyMatch(f -> f.endsWith(".cfg")), files.toString());
		Map<String, Object> verdict = Json.object(Files.readString(cwd.resolve("out/tla-verdict.json")));
		assertEquals("generated_partial", verdict.get("outcome"));
		List<Map<String, Object>> slice = (List<Map<String, Object>>) verdict.get("slice");
		assertTrue(slice.stream().anyMatch(e -> element.equals(e.get("element")) && "removed".equals(e.get("status")) && code.name().equals(e.get("code"))), slice.toString());
	}
}
