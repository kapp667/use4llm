package org.tzi.use.tla.harness;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Json;

/** The models under {@code unbound/} and the verdict file of a run on them, for the classes that judge them. */
final class UnboundModels {
	static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";

	private UnboundModels() {
	}

	static String model(String name) {
		return Env.resource("unbound/" + name + ".use");
	}

	static Path write(String text) throws IOException {
		Path file = Env.tempDir("unbound-model").resolve("m.use");
		Files.writeString(file, text);
		return file;
	}

	/** The slice entry of one element in the verdict file of the run in {@code cwd}. */
	@SuppressWarnings("unchecked")
	static Map<String, Object> sliceEntry(Path cwd, String element) throws IOException {
		Map<String, Object> verdict = Json.object(Files.readString(cwd.resolve("out/tla-verdict.json")));
		return ((List<Map<String, Object>>) verdict.get("slice")).stream().filter(e -> element.equals(e.get("element"))).findFirst()
				.orElseThrow(() -> new AssertionError(element + " is not in the slice: " + verdict));
	}
}
