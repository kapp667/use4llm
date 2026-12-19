package org.tzi.use.tla.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.core.TlaGenerator;
import org.tzi.use.tla.read.ConstantValues;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.uml.mm.MModel;

/** Reads a model, generates its spec and parses it with SANY. The text is what a test asserts on. */
public final class Gen {
	private Gen() {
	}

	public static LoweredModel lowered(MModel model, ConstantValues constants) {
		return Out.ok(Steps.read(model, constants, Set.of()));
	}

	public static GeneratedSpec spec(MModel model, ConstantValues constants) {
		return Out.ok(TlaGenerator.generate(lowered(model, constants)));
	}

	public static GeneratedSpec spec(String useText) {
		return spec(Models.compile(useText), new NoConstants());
	}

	public static GeneratedSpec handover(String relative) {
		return spec(Models.compile(Env.model(relative)), new NoConstants());
	}

	public static GeneratedSpec copy() {
		return spec(Models.compile(Env.resource("models/probe-soil-steps.use")), new NoConstants());
	}

	public static String module(GeneratedSpec spec) {
		return spec.main().tla();
	}

	/** The definition of an operator: from its name to the next line that starts in column 0. */
	public static String operator(String module, String name) {
		int start = module.indexOf("\n" + name + " == ");
		if (start < 0) {
			start = module.indexOf("\n" + name + "(");
		}
		if (start < 0) {
			throw new AssertionError("no operator " + name + " in\n" + module);
		}
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("\n(?=[A-Za-z\\\\=\\-])").matcher(module);
		int end = module.length();
		if (m.find(start + 1)) {
			end = m.start();
		}
		return module.substring(start + 1, end);
	}

	/** SANY's exit code and output for the main module. */
	public record Sany(int exit, String output) {
	}

	public static Sany sany(GeneratedSpec spec) {
		try {
			Path dir = Files.createTempDirectory("sany");
			Path file = dir.resolve(spec.main().name().value() + ".tla");
			Files.writeString(file, spec.main().tla());
			Process p = new ProcessBuilder(Env.java("-cp", Env.tlcJar().toString(), "tla2sany.SANY", file.toString()))
					.directory(dir.toFile()).redirectErrorStream(true).start();
			String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			if (!p.waitFor(120, TimeUnit.SECONDS)) {
				p.destroyForcibly();
				throw new AssertionError("SANY did not end:\n" + out);
			}
			return new Sany(p.exitValue(), out);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError(e);
		}
	}

	public static Outcome<GeneratedSpec> generate(LoweredModel lowered) {
		return TlaGenerator.generate(lowered);
	}
}
