package org.tzi.use.tla.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/** What SelfModelGenerator writes for the self-model, and how it refuses a model it cannot trust. */
class SelfModelGeneratorTest {
	/** The files of the drift list of gate.sh, in the order of Generated.Run.files(). */
	private static final List<String> GENERATED_FILES = List.of("src/main/java/org/tzi/use/tla/api/RefusalCode.java",
			"src/main/java/org/tzi/use/tla/api/VerdictOutcome.java", "src/test/resources/arch-rules.tsv", "src/test/resources/components.tsv", "src/test/resources/effects.tsv",
			"src/test/resources/entries.tsv", "src/test/resources/port-signatures.tsv", "useplugin.xml");

	private static String expected(String name) {
		return Env.resource("selfmodel/expected-" + name);
	}

	private static String committed(String relative) throws IOException {
		return Files.readString(Path.of(relative), StandardCharsets.UTF_8);
	}

	@Test
	void theCommittedModelGeneratesExactlyTheEightFilesAndExitsZero() {
		Generated.Run run = Generated.ofCommittedModel();
		assertEquals(0, run.exit(), () -> "stderr: " + run.stderr());
		assertEquals(GENERATED_FILES, run.files());
	}

	@Test
	void theThreeTablesEqualTheTextsMeasuredInTheSpec() {
		Generated.Run run = Generated.ofCommittedModel();
		assertEquals(expected("components.tsv"), run.file("src/test/resources/components.tsv"));
		assertEquals(expected("arch-rules.tsv"), run.file("src/test/resources/arch-rules.tsv"));
		assertEquals(expected("port-signatures.tsv"), run.file("src/test/resources/port-signatures.tsv"));
	}

	/** A table as its header and its sorted rows, so that the order of a set in the model does not matter. */
	private static List<String> sortedRows(String table) {
		List<String> lines = table.lines().toList();
		List<String> rows = new ArrayList<>(lines.subList(1, lines.size()));
		java.util.Collections.sort(rows);
		rows.add(0, lines.get(0));
		return rows;
	}

	@Test
	void theEffectsAndEntriesTablesEqualTheRowsOfTheSpec() {
		Generated.Run run = Generated.ofCommittedModel();
		for (String name : List.of("effects.tsv", "entries.tsv")) {
			assertEquals(sortedRows(expected(name)), sortedRows(run.file("src/test/resources/" + name)), name);
		}
	}

	@Test
	void theGeneratedPluginXmlIsTheCommittedOneAndNamesTheCommandOfTheEntriesTable() throws IOException {
		Generated.Run run = Generated.ofCommittedModel();
		String xml = run.file("useplugin.xml");
		assertEquals(committed("useplugin.xml"), xml);
		assertTrue(xml.contains("shellcmd=\"tla\""), xml);
		assertEquals(1, xml.split("<command ", -1).length - 1, xml);
	}

	@Test
	void aHelpTextWithAnAmpersandIsEscapedInThePluginXml() {
		Path model = Generated.editedModel(t -> t.replace("[-timeout <seconds>] [-expect <file>] <outDir>'", "[-timeout <seconds>] [-expect <file>] <outDir> & more'"));
		Generated.Run run = Generated.generate(model, Env.tempDir("escape"));
		assertEquals(0, run.exit(), () -> "stderr: " + run.stderr());
		assertTrue(run.file("useplugin.xml").contains("&lt;outDir&gt; &amp; more\""), run.file("useplugin.xml"));
	}

	@Test
	void P16_aSecondShellCommandExitsThreeNamingR10AndFailsUsesCheck() {
		Path model = Generated.editedModel(t -> t.replaceFirst("\\be : Entry", "e : Entry, dbg : Entry").replace("insert (shell, tlcRunner) into Uses;",
				"insert (shell, tlcRunner) into Uses; dbg := new Entry; dbg.name := 'org.tzi.use.tla.shell.ShellDebugCommand'; "
						+ "dbg.iface := 'org.tzi.use.runtime.shell.IPluginShellCmdDelegate'; dbg.shellCmd := 'debug'; dbg.label := 'Debug'; "
						+ "dbg.help := ''; insert (shell, dbg) into Enters;"));
		Generated.Run run = Generated.generate(model, Env.tempDir("second-command"));
		assertEquals(3, run.exit(), () -> "stderr: " + run.stderr());
		assertEquals(1, run.stderr().size(), () -> "stderr: " + run.stderr());
		assertTrue(run.stderr().get(0).contains("R10_OneMainOneCommand"), run.stderr().get(0));
		UseShell.Run check = UseShell.run(Env.tempDir("second-command-use"), Optional.of(model.resolve("tla-plugin.use")), false,
				"!create p : Plugin", "!p.build()", "check", "exit");
		assertEquals(1, check.matching("`Entry::R10_OneMainOneCommand': FAILED.").size(), check.transcript());
	}

	@Test
	void everyGeneratedFileIsLfEndedWithAFinalNewlineAndHasNoCarriageReturn() {
		Generated.Run run = Generated.ofCommittedModel();
		for (String path : run.files()) {
			String text = run.file(path);
			assertTrue(text.endsWith("\n"), path + " lacks a final newline");
			assertTrue(!text.contains("\r"), path + " holds a carriage return");
		}
	}

	@Test
	void theCommittedGeneratedFilesEqualWhatTheModelGeneratesNow() throws IOException {
		Generated.Run run = Generated.ofCommittedModel();
		List<String> drifted = new ArrayList<>();
		for (String path : GENERATED_FILES) {
			if (!Files.exists(Path.of(path)) || !run.file(path).equals(committed(path))) {
				drifted.add(path);
			}
		}
		assertEquals(List.of(), drifted, "these committed files differ from the files generated from the model");
	}

	@Test
	void theGeneratedRefusalCodeIsSortedAndStartsWithTheGeneratedJavadocLine() {
		String text = Generated.ofCommittedModel().file(GENERATED_FILES.get(0));
		assertTrue(text.contains("\n * Generated from TlaPlugin/model/tla-plugin.use by SelfModelGenerator. Do not edit.\n"));
		List<String> names = constantNames(text);
		assertEquals(RefusalCode.values().length, names.size());
		assertEquals(names.stream().sorted().toList(), names);
		assertTrue(text.contains("\n\tVACUOUS_RUN(\"TLC found 0 distinct states; the initial predicate admits no state\");\n"), "the last constant ends in ;");
	}

	@Test
	void theGeneratedEnumFormatsEveryMessageLikeTheEnumOfTheMainClasses() throws Exception {
		String source = Generated.ofCommittedModel().file(GENERATED_FILES.get(0));
		Path dir = Env.tempDir("refusal-code");
		Path sourceFile = dir.resolve("RefusalCode.java");
		Files.writeString(sourceFile, source, StandardCharsets.UTF_8);
		JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
		assertEquals(0, javac.run(null, null, null, "-d", dir.resolve("classes").toString(), sourceFile.toString()), "the generated enum compiles");
		try (URLClassLoader loader = new URLClassLoader(new URL[] { dir.resolve("classes").toUri().toURL() }, ClassLoader.getPlatformClassLoader())) {
			Class<?> generated = loader.loadClass("org.tzi.use.tla.api.RefusalCode");
			Object[] constants = generated.getEnumConstants();
			assertEquals(RefusalCode.values().length, constants.length);
			Method format = generated.getMethod("format", Object[].class);
			for (RefusalCode code : RefusalCode.values()) {
				Object twin = java.util.Arrays.stream(constants).filter(c -> c.toString().equals(code.name())).findFirst()
						.orElseThrow(() -> new AssertionError("the generated enum lacks " + code.name()));
				assertEquals(code.format("a", "b", "c"), format.invoke(twin, (Object) new Object[] { "a", "b", "c" }), code.name());
				assertEquals(code.format(), format.invoke(twin, (Object) new Object[0]), code.name() + " with no argument");
			}
		}
	}

	@Test
	void aSyntaxErrorInTheModelWritesNothingAndExitsOneWithOneGenerateLine() {
		Path model = Generated.editedModel(t -> t.replace("class Run\n", "clas Run\n"));
		Generated.Run run = Generated.generate(model, Env.tempDir("syntax"));
		assertEquals(1, run.exit());
		assertEquals(1, run.stderr().size(), () -> "stderr: " + run.stderr());
		assertTrue(run.stderr().get(0).startsWith("generate: "), run.stderr().get(0));
		assertEquals(List.of(), run.files());
	}

	@Test
	void aRunLeftInDoneWithoutAnExitCodeWritesTheFilesAndExitsThreeNamingTheInvariant() {
		Path model = Generated.editedModel(t -> t.replace("run.stage := 'idle'", "run.stage := 'done'")
				.replace("run.files := false", "run.files := true").replace("; run.reported := false; run.exitCode := 0", "; run.reported := false"));
		Generated.Run run = Generated.generate(model, Env.tempDir("undefined"));
		assertEquals(3, run.exit(), () -> "stderr: " + run.stderr());
		assertEquals(List.of("generate: model check failed: Run::DoneHasSpec"), run.stderr());
		assertEquals(GENERATED_FILES, run.files());
	}

	@Test
	void theForbiddenEdgeFromCoreToReadExitsThreeNamingR2AndShowsTheEdgeInTheTable() {
		Path model = Generated.editedModel(t -> t.replace("insert (shell, modelReader) into Uses;",
				"insert (shell, modelReader) into Uses; insert (core, modelReader) into Uses;"));
		Generated.Run run = Generated.generate(model, Env.tempDir("edge"));
		assertEquals(3, run.exit(), () -> "stderr: " + run.stderr());
		assertTrue(run.stderr().contains("generate: model check failed: Component::R2_OnlyShellUsesPorts"), run.stderr().toString());
		assertTrue(run.file("src/test/resources/components.tsv").contains("core\torg.tzi.use.tla.core\torg.tzi.use.tla.read.ModelReader\t\n"));
	}

	@Test
	void anAllowedEditChangesOnlyTheTableThatReadsTheEditedColumn() {
		Path model = Generated.editedModel(t -> t.replace("read.mayUse := Set{'org.tzi.use.uml..', 'org.tzi.use.main..', 'com.google.common.base.Optional'};",
				"read.mayUse := Set{'org.tzi.use.uml..', 'org.tzi.use.main..', 'com.google.common.base.Optional', 'org.tzi.use.util.Log'};"));
		Generated.Run run = Generated.generate(model, Env.tempDir("allowed"));
		Generated.Run base = Generated.ofCommittedModel();
		assertEquals(0, run.exit(), () -> "stderr: " + run.stderr());
		for (String path : GENERATED_FILES) {
			if (path.endsWith("components.tsv")) {
				assertTrue(run.file(path).contains("read\torg.tzi.use.tla.read\torg.tzi.use.tla.read.slice.Slicer\tcom.google.common.base.Optional,org.tzi.use.main..,org.tzi.use.uml..,org.tzi.use.util.Log\n"));
			} else {
				assertEquals(base.file(path), run.file(path), path + " must not change");
			}
		}
	}

	@Test
	void anExtraRefusalInTheModelAddsOneConstantToTheEnumAndChangesNothingElse() {
		Path model = Generated.editedModel(t -> t.replace("    run := new Run;", "    r := new Refusal; r.name := 'ZZ_EXTRA'; r.template := 'x';\n    run := new Run;"));
		Generated.Run run = Generated.generate(model, Env.tempDir("extra"));
		Generated.Run base = Generated.ofCommittedModel();
		assertEquals(0, run.exit(), () -> "stderr: " + run.stderr());
		List<String> names = constantNames(run.file(GENERATED_FILES.get(0)));
		assertEquals(RefusalCode.values().length + 1, names.size());
		assertEquals("ZZ_EXTRA", names.get(names.size() - 1));
		for (String path : GENERATED_FILES.subList(1, 5)) {
			assertEquals(base.file(path), run.file(path), path + " must not change");
		}
	}

	@Test
	void aSignatureChangedInTheModelChangesTheRowOfThatMethodOnly() {
		Path model = Generated.editedModel(t -> t.replace("m.params := 'java.lang.String,java.nio.file.Path'; insert (specWriter, m)",
				"m.params := 'java.nio.file.Path'; insert (specWriter, m)"));
		Generated.Run run = Generated.generate(model, Env.tempDir("signature"));
		assertEquals(0, run.exit(), () -> "stderr: " + run.stderr());
		List<String> base = new ArrayList<>(List.of(expected("port-signatures.tsv").split("\n")));
		List<String> now = new ArrayList<>(List.of(run.file("src/test/resources/port-signatures.tsv").split("\n")));
		List<String> removed = new ArrayList<>(base);
		removed.removeAll(now);
		List<String> added = new ArrayList<>(now);
		added.removeAll(base);
		assertEquals(1, removed.size());
		assertTrue(removed.get(0).startsWith("org.tzi.use.tla.store.SpecWriter\tclear\t") && removed.get(0).endsWith("\tjava.lang.String,java.nio.file.Path"));
		assertEquals(List.of(removed.get(0).replace("java.lang.String,java.nio.file.Path", "java.nio.file.Path")), added);
	}

	@Test
	void theGeneratedVerdictOutcomeHoldsTheTwelveOutcomesOfTheSpecInStatusOrder() {
		String text = Generated.ofCommittedModel().file(GENERATED_FILES.get(1));
		List<String> rows = new ArrayList<>();
		Matcher m = Pattern.compile("(?m)^\t([A-Z][A-Z0-9_]*)\\(\"([a-z_]+)\", (\\d+)\\)[,;]$").matcher(text);
		while (m.find()) {
			rows.add(m.group(1) + " " + m.group(2) + " " + m.group(3));
		}
		assertEquals(List.of("GENERATED generated 0", "PASS pass 0", "INTERNAL_ERROR internal_error 2", "GENERATED_PARTIAL generated_partial 3", "PARTIAL_PASS partial_pass 3", "REFUSED refused 4",
				"TIMEOUT timeout 5", "ASSUMPTION_FALSE assumption_false 10", "DEADLOCK deadlock 11",
				"INVARIANT_VIOLATED invariant_violated 12", "PROPERTY_VIOLATED property_violated 13",
				"EVALUATION_ERROR evaluation_error 14"), rows);
		assertTrue(text.contains("public String json()") && text.contains("public int status()"), text);
	}

	@Test
	void twoOutcomesWithTheSameStatusAreRefusedByTheInvariantOfTheModel() {
		Path model = Generated.editedModel(t -> t.replaceFirst("\\be : Entry", "e : Entry, vx : VerdictOutcome").replace("    run := new Run;",
				"    vx := new VerdictOutcome; vx.name := 'zz_extra'; vx.status := 4;\n    run := new Run;"));
		Generated.Run run = Generated.generate(model, Env.tempDir("same-status"));
		assertEquals(3, run.exit(), () -> "stderr: " + run.stderr());
		assertTrue(run.stderr().contains("generate: model check failed: VerdictOutcome::OneStatusPerOutcome"), run.stderr().toString());
	}

	@Test
	void aThirdOutcomeWithStatusThreeIsRefusedByTheInvariantOfTheModel() {
		Path model = Generated.editedModel(t -> t.replaceFirst("\\be : Entry", "e : Entry, vx : VerdictOutcome").replace("    run := new Run;",
				"    vx := new VerdictOutcome; vx.name := 'zz_extra'; vx.status := 3;\n    run := new Run;"));
		Generated.Run run = Generated.generate(model, Env.tempDir("third-partial"));
		assertEquals(3, run.exit(), () -> "stderr: " + run.stderr());
		assertTrue(run.stderr().contains("generate: model check failed: VerdictOutcome::OneStatusPerOutcome"), run.stderr().toString());
	}

	private static List<String> constantNames(String javaSource) {
		List<String> names = new ArrayList<>();
		Matcher m = Pattern.compile("(?m)^\t([A-Z][A-Z0-9_]*)\\(\"").matcher(javaSource);
		while (m.find()) {
			names.add(m.group(1));
		}
		return names;
	}
}
