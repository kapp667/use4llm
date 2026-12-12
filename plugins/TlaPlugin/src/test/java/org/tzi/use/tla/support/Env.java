package org.tzi.use.tla.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/** Locations that the plugin's POM passes to the tests as system properties. */
public final class Env {
	private Env() {
	}

	public static String require(String key) {
		String value = System.getProperty(key);
		if (value == null || value.isBlank()) {
			throw new AssertionError("system property " + key + " is not set; the plugin's POM passes it to Surefire and Failsafe");
		}
		return value;
	}

	/** A USE home with etc/ and lib/use-gui.jar of the fork build. */
	public static Path useHome() {
		return Path.of(require("tla.use.home"));
	}

	public static Path pluginJar() {
		return Path.of(require("tla.plugin.jar"));
	}

	public static Path tlcJar() {
		return Path.of(require("tla.tlc.jar"));
	}

	/** Folder that receives claims.txt and other run output. */
	public static Path work() {
		return Path.of(require("tla.work"));
	}

	/** The handover folder with claims-a.tsv, claims-b.tsv and models/. */
	public static Path handover() {
		return Path.of(require("tla.handover"));
	}

	public static Path planFile() {
		return Path.of(require("tla.plan"));
	}

	/** The folder TlaPlugin/model of the plugin under test. */
	public static Path modelDir() {
		return Path.of(require("tla.model"));
	}

	public static Path model(String relative) {
		return handover().resolve("models").resolve(relative);
	}

	public static String resource(String name) {
		try (var in = Env.class.getResourceAsStream("/" + name)) {
			if (in == null) {
				throw new AssertionError("missing test resource " + name);
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public static String sha256Hex(String text) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/**
	 * A java command line with the arguments. The JVM it starts keeps its temporary files and its preferences where this
	 * JVM keeps them, which the POM puts under target/. A JVM reads neither setting from its parent.
	 */
	public static List<String> java(String... args) {
		List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Djava.io.tmpdir=" + System.getProperty("java.io.tmpdir")));
		String prefs = System.getProperty("java.util.prefs.userRoot");
		if (prefs != null) {
			command.add("-Djava.util.prefs.userRoot=" + prefs);
		}
		command.addAll(List.of(args));
		return command;
	}

	public static Path tempDir(String prefix) {
		try {
			return Files.createTempDirectory(prefix);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
