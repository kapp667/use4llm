package org.tzi.use.tla.store;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Folder;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Specs;

/**
 * Claims F1b and F1c: an I/O failure in the output folder is a refusal of the port and leaves the folder as it was.
 * The failures are planted as entries that cannot be read as a generated file, which holds for every user.
 */
class SpecWriterIoFailureTest {
	private static final String GENERATED = Specs.header("ConstProbe", "0".repeat(64)) + "---- MODULE ConstProbe ----\n====\n";

	/** Calls the port, which must return a refusal and throw nothing, and checks that the folder is unchanged. */
	private static void assertRefusedAndUnchanged(Path out, Supplier<Outcome<?>> call) {
		Map<String, String> before = Folder.snapshot(out);
		Outcome<?> outcome = call.get();
		Out.assertRefused(outcome, RefusalCode.OUTPUT_UNWRITABLE, out.toString());
		assertEquals(before, Folder.snapshot(out), "no file of the output folder may change");
	}

	@Test
	void F1c_clearRefusesWhenAGeneratedNameCannotBeRead() throws IOException {
		Path out = Env.tempDir("f1-clear");
		Files.writeString(out.resolve("ConstProbe.cfg"), GENERATED);
		Folder.plantUnreadableFile(out, "ConstProbe.tla");
		assertRefusedAndUnchanged(out, () -> SpecWriter.clear("ConstProbe", out));
	}

	@Test
	void F1c_writeRefusesWhenTheModuleNameCannotBeRead() throws IOException {
		Path out = Env.tempDir("f1-write-module");
		Files.writeString(out.resolve("ConstProbe.cfg"), GENERATED);
		Folder.plantUnreadableFile(out, "ConstProbe.tla");
		assertRefusedAndUnchanged(out, () -> SpecWriter.write(Specs.constProbe(), out));
	}

	@Test
	void F1c_writeRefusesWhenTheModuleNameIsADirectory() {
		Path out = Env.tempDir("f1-write-dir");
		Folder.plantDirectory(out, "ConstProbe.tla");
		assertRefusedAndUnchanged(out, () -> SpecWriter.write(Specs.constProbe(), out));
	}

	@Test
	void F1c_writeRefusesWhenTheCfgNameIsADirectoryAndKeepsTheOldModule() throws IOException {
		Path out = Env.tempDir("f1-write-cfg");
		Files.writeString(out.resolve("ConstProbe.tla"), GENERATED);
		Folder.plantDirectory(out, "ConstProbe.cfg");
		assertRefusedAndUnchanged(out, () -> SpecWriter.write(Specs.constProbe(), out));
	}
}
