package org.tzi.use.tla.model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.tzi.use.tla.support.Env;

/** Runs SelfModelGenerator as a command, the way the gate does, and reads what it wrote. */
public final class Generated {
	/** The exit code and the stderr lines of one run. */
	public record Run(int exit, List<String> stderr, Path out) {
		public String file(String relative) {
			try {
				return Files.readString(out.resolve(relative), StandardCharsets.UTF_8);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}

		/** Every file under the out folder, by relative path with / separators. */
		public List<String> files() {
			if (!Files.isDirectory(out)) {
				return List.of();
			}
			try (Stream<Path> walk = Files.walk(out)) {
				return walk.filter(Files::isRegularFile).map(p -> out.relativize(p).toString().replace('\\', '/')).sorted().toList();
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
	}

	private static Run committed;

	private Generated() {
	}

	/** The folder TlaPlugin/model of the plugin under test; the gate runs the tests from TlaPlugin. */
	public static Path modelDir() {
		return Path.of("model").toAbsolutePath();
	}

	/** One run on the committed model, cached for the JVM. */
	public static synchronized Run ofCommittedModel() {
		if (committed == null) {
			committed = generate(modelDir(), Env.tempDir("generated"));
		}
		return committed;
	}

	/** Runs the generator on a model dir into a fresh out folder under {@code out}. */
	public static Run generate(Path modelDir, Path outParent) {
		Path out = outParent.resolve("out");
		try {
			String classpath = Path.of(SelfModelGenerator.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
			ProcessBuilder pb = new ProcessBuilder("java", "-cp", classpath, SelfModelGenerator.class.getName(),
					Env.useHome().toString(), modelDir.toString(), out.toString());
			Path err = Files.createTempFile(outParent, "stderr", ".txt");
			pb.redirectError(err.toFile());
			pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
			Process p = pb.start();
			p.getOutputStream().close();
			if (!p.waitFor(240, TimeUnit.SECONDS)) {
				p.destroyForcibly();
				throw new AssertionError("SelfModelGenerator did not end in 240 seconds");
			}
			List<String> lines = Files.readAllLines(err, StandardCharsets.UTF_8).stream().filter(l -> !l.startsWith("Picked up")).toList();
			return new Run(p.exitValue(), lines, out);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (java.net.URISyntaxException e) {
			throw new AssertionError(e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError(e);
		}
	}

	/** A copy of the committed model dir whose model text went through {@code edit}. */
	public static Path editedModel(java.util.function.UnaryOperator<String> edit) {
		try {
			Path dir = Files.createDirectories(Env.tempDir("model").resolve("model"));
			Files.copy(modelDir().resolve("generate.cmd"), dir.resolve("generate.cmd"));
			String text = Files.readString(modelDir().resolve("tla-plugin.use"), StandardCharsets.UTF_8);
			String edited = edit.apply(text);
			if (edited.equals(text)) {
				throw new AssertionError("the edit changed nothing");
			}
			Files.writeString(dir.resolve("tla-plugin.use"), edited, StandardCharsets.UTF_8);
			return dir;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
