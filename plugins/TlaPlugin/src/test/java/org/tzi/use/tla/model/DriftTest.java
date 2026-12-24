package org.tzi.use.tla.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tzi.use.tla.support.Env;

/** Each committed file of the self-model equals the file that SelfModelGenerator writes from model/tla-plugin.use. */
class DriftTest {
	private static final List<String> GENERATED = List.of(SelfModelGenerator.COMPONENTS, SelfModelGenerator.ARCH_RULES,
			SelfModelGenerator.PORT_SIGNATURES, SelfModelGenerator.REFUSAL_CODE, SelfModelGenerator.EFFECTS,
			SelfModelGenerator.ENTRIES, SelfModelGenerator.PLUGIN_XML, SelfModelGenerator.VERDICT_OUTCOME);

	@Test
	void committedFilesMatchTheSelfModel(@TempDir Path out) throws IOException {
		SelfModelGenerator.Result result = SelfModelGenerator.run(Env.useHome(), Env.modelDir(), out);
		assertEquals(0, result.exit(), () -> "SelfModelGenerator failed: " + result.messages());
		for (String file : GENERATED) {
			assertArrayEquals(Files.readAllBytes(out.resolve(file)), Files.readAllBytes(Path.of(file)), file
					+ " differs from the file generated from model/tla-plugin.use; regenerate it with SelfModelGenerator and commit it");
		}
	}
}
