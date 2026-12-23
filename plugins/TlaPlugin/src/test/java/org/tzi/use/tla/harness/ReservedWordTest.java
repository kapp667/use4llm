package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.StringReader;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Judged;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.XModel;

/**
 * A name of the model that TLA+ or TLC reserves is never written where it changes what TLC checks. An element whose name no
 * module can declare is refused by name. The reserved words are those of the pinned jar, so this class holds no list of
 * them: a jar with a new word fails here until the plugin knows it.
 */
class ReservedWordTest {
	/** Ten names of invariants: words of the configuration file, then TLA+ keywords. */
	private static final List<String> INVARIANT_NAMES = List.of("CONSTRAINT", "INVARIANT", "PROPERTY", "POSTCONDITIONS",
			"_POSSIBLE", "SPECIFICATION", "INIT", "LAMBDA", "NEW", "WITNESS");

	private static XModel invariantsNamed(List<String> names) {
		return XModel.of(names.stream().map(n -> n + ": self.x < 1").toArray(String[]::new));
	}

	private static List<String> refusedInvariants(List<String> names) {
		return names.stream().map(n -> Judged.nameReserved("C::" + n, n)).toList();
	}

	/** USE rejects I after the call, and the plugin reports it after that one step. */
	private static void assertViolatedAfterTheCall(Judged run) {
		run.assertRejects("I").assertStops("Error: tla: INVARIANT_VIOLATED I after 1 steps", 12);
	}

	@Test
	void R1_anInvariantNamedAsAReservedWordIsRefusedByName() {
		invariantsNamed(INVARIANT_NAMES).bumped()
				.assertRejects(INVARIANT_NAMES.toArray(String[]::new))
				.assertStopsWithEach(refusedInvariants(INVARIANT_NAMES), 4);
	}

	@Test
	void R2_aConstantNamedAsAConfigurationWordIsDefinedInTheModule() throws IOException {
		List<String> names = List.of("INIT", "CONSTRAINT", "SYMMETRY");
		XModel model = XModel.of("I: self.x < INIT and self.x < CONSTRAINT and self.x < SYMMETRY")
				.withHead("constants INIT : Integer\nconstants CONSTRAINT : Integer\nconstants SYMMETRY : Integer");
		List<String> commands = new ArrayList<>(List.of("constants INIT = 1, CONSTRAINT = 1, SYMMETRY = 1"));
		commands.addAll(List.of(model.after("!c.bump()", "check")));
		Judged run = Judged.of(model.text(), commands.toArray(String[]::new));
		assertViolatedAfterTheCall(run);
		List<String> module = Files.readAllLines(run.cwd().resolve("out/M.tla"));
		List<String> cfg = Files.readAllLines(run.cwd().resolve("out/M.cfg"));
		for (String name : names) {
			assertTrue(module.contains(name + " == 1"), name + " is not defined in\n" + String.join("\n", module));
			assertEquals(List.of(), cfg.stream().filter(l -> l.matches("\\s*" + name + "\\s*=.*")).toList(), name);
		}
	}

	@Test
	void R3_anAttributeNamedAsAReservedWordPasses() {
		XModel.of("I: self.CONSTRAINT < 4")
				.withAttributes("""
						  CONSTRAINT : Integer init: 3
						  LAMBDA : Integer init: 3
						  IF : Integer init: 3
						""")
				.bumped()
				.assertPassAsInUse();
	}

	@Test
	void R4_aClassNamedAsAConfigurationWordIsChecked() {
		assertViolatedAfterTheCall(XModel.of("I: self.x < 1").withClass("VIEW").bumped());
	}

	@Test
	void R5_aModelNamedAsAWordThatCannotNameAModuleIsRefusedByName() {
		XModel.of("I: self.x < 1").withName("THEOREM").bumped()
				.assertRejects("I")
				.assertStops(Judged.nameReserved("model THEOREM", "THEOREM"), 4);
	}

	@Test
	void R6_aModelNamedAsAKeywordThatCanNameAModuleIsChecked() {
		assertViolatedAfterTheCall(XModel.of("I: self.x < 1").withName("LAMBDA").bumped());
	}

	@Test
	void R7_everyReservedWordOfTheJarIsRefusedAsTheNameOfAnInvariant() throws Exception {
		try (Jar jar = new Jar()) {
			List<String> configuration = jar.configurationWords();
			assertTrue(configuration.size() >= 22, "configuration words of the jar: " + configuration);
			TreeSet<String> words = new TreeSet<>(configuration);
			for (String word : jar.languageWords()) {
				// A built-in name reads as an identifier, and SANY still lets no module define it.
				if (!jar.readsAsIdentifier(word) || !sanyParses("Defines", word + " == 1")) {
					words.add(word);
				}
			}
			assertTrue(words.size() > configuration.size(), "no TLA+ word read from the jar: " + words);
			List<String> names = List.copyOf(words);
			Judged.of(invariantsNamed(names).text()).assertStopsWithEach(refusedInvariants(names), 4);
		}
	}

	@Test
	void R8_aModelNamedAsAKeywordIsRefusedExactlyWhereSanyRefusesTheModule() throws Exception {
		List<String> keywords = new ArrayList<>();
		try (Jar jar = new Jar()) {
			for (String word : jar.languageWords()) {
				// Letters only: the tokens _, WF_ and SF_ are operators of TLA+, not words.
				if (word.matches("[A-Za-z]+") && !jar.readsAsIdentifier(word)) {
					keywords.add(word);
				}
			}
		}
		assertTrue(sanyParses("Ordinary", "X == 1"), "SANY does not parse a module with an ordinary name");
		Path cwd = Env.tempDir("model-names");
		List<String> commands = new ArrayList<>();
		List<String> refused = new ArrayList<>();
		for (String word : keywords) {
			Path file = Files.writeString(cwd.resolve(word + ".use"), XModel.of("I: self.x < 1").withName(word).text());
			commands.add("open " + file);
			commands.add("tla out_" + word);
			if (!sanyParses(word, "X == 1")) {
				refused.add(word);
			}
		}
		assertTrue(!refused.isEmpty() && refused.size() < keywords.size(), "SANY refuses " + refused + " of " + keywords);
		UseShell.Run run = UseShell.run(cwd, Optional.of(cwd.resolve(keywords.get(0) + ".use")), false,
				commands.toArray(String[]::new));
		for (String word : keywords) {
			assertEquals(1, run.lines().stream().filter(l -> l.startsWith("Model " + word + " (")).count(),
					"USE did not open " + word + "\n" + run.transcript());
		}
		assertEquals(refused.stream().map(w -> Judged.nameReserved("model " + w, w)).sorted().toList(),
				run.matching("Error:").stream().sorted().toList(), run.transcript());
		assertEquals(keywords.stream().filter(w -> !refused.contains(w)).toList(),
				keywords.stream().filter(w -> Files.exists(cwd.resolve("out_" + w).resolve(w + ".tla"))).toList(),
				"modules written\n" + run.transcript());
	}

	/** Whether SANY of the pinned jar accepts a module with this name and this one definition. */
	private static boolean sanyParses(String name, String definition) throws IOException, InterruptedException {
		Path folder = Env.tempDir("sany");
		Files.writeString(folder.resolve(name + ".tla"), "---- MODULE " + name + " ----\n" + definition + "\n====\n");
		Path log = folder.resolve("sany.log");
		Process p = new ProcessBuilder(Env.java("-XX:TieredStopAtLevel=1", "-cp", Env.tlcJar().toString(), "tla2sany.SANY",
				"-error-codes", name + ".tla")).directory(folder.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
		if (!p.waitFor(60, TimeUnit.SECONDS)) {
			p.destroyForcibly();
			throw new AssertionError("SANY did not end in 60 seconds: " + name);
		}
		return p.exitValue() == 0;
	}

	/** The members of the pinned tla2tools.jar that hold its reserved words. */
	private static final class Jar implements AutoCloseable {
		private final URLClassLoader loader;

		Jar() throws IOException {
			loader = new URLClassLoader(new URL[] { Env.tlcJar().toUri().toURL() }, ClassLoader.getPlatformClassLoader());
		}

		/** The words of TLC's configuration file. */
		List<String> configurationWords() throws ReflectiveOperationException {
			return List.of((String[]) loader.loadClass("tlc2.tool.impl.ModelConfig").getField("ALL_KEYWORDS").get(null));
		}

		/** The words that SANY's tokens and the typesetter's table of built-in symbols spell, sorted. */
		List<String> languageWords() throws ReflectiveOperationException {
			TreeSet<String> words = new TreeSet<>();
			for (String image : (String[]) constants().getField("tokenImage").get(null)) {
				if (image.matches("\"\\w+\"")) {
					words.add(image.substring(1, image.length() - 1));
				}
			}
			Class<?> symbols = loader.loadClass("tla2tex.BuiltInSymbols");
			symbols.getMethod("Initialize").invoke(null);
			var table = symbols.getDeclaredField("builtInHashTable");
			table.setAccessible(true);
			for (Object key : ((Map<?, ?>) table.get(null)).keySet()) {
				if (key.toString().matches("\\w+")) {
					words.add(key.toString());
				}
			}
			return List.copyOf(words);
		}

		/** Whether SANY's lexer, inside a specification, reads the whole word as one identifier. */
		boolean readsAsIdentifier(String word) throws ReflectiveOperationException {
			Class<?> stream = loader.loadClass("tla2sany.parser.SimpleCharStream");
			Class<?> lexer = loader.loadClass("tla2sany.parser.TLAplusParserTokenManager");
			int state = List.of((String[]) lexer.getField("lexStateNames").get(null)).indexOf("SPEC");
			Object chars = stream.getConstructor(java.io.Reader.class).newInstance(new StringReader(word));
			Object token = lexer.getMethod("getNextToken").invoke(lexer.getConstructor(stream, int.class).newInstance(chars, state));
			return token.getClass().getField("kind").getInt(token) == constants().getField("IDENTIFIER").getInt(null)
					&& word.equals(token.getClass().getField("image").get(token));
		}

		private Class<?> constants() throws ClassNotFoundException {
			return loader.loadClass("tla2sany.parser.TLAplusParserConstants");
		}

		@Override
		public void close() throws IOException {
			loader.close();
		}
	}
}
