package org.tzi.use.tla.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Runs the fork's USE shell with the plugin jar in lib/plugins, the way the spec's claims state it. */
public final class UseShell {
	/** The transcript with the JVM's "Picked up" lines removed, and the exit code. */
	public record Run(int exit, List<String> lines) {
		public List<String> matching(String text) {
			return lines.stream().filter(l -> l.contains(text)).toList();
		}

		public String transcript() {
			return String.join("\n", lines);
		}
	}

	private static Path home;

	private UseShell() {
	}

	/** A copy of the USE home whose lib/plugins holds only the plugin jar. Built once per JVM. */
	private static synchronized Path home() {
		if (home != null) {
			return home;
		}
		try {
			Path src = Env.useHome();
			Path dst = Files.createTempDirectory("use-home");
			try (Stream<Path> top = Files.list(src)) {
				for (Path p : top.toList()) {
					if (!p.getFileName().toString().equals("lib")) {
						Files.createSymbolicLink(dst.resolve(p.getFileName().toString()), p.toAbsolutePath());
					}
				}
			}
			Path lib = Files.createDirectories(dst.resolve("lib"));
			try (Stream<Path> libs = Files.list(src.resolve("lib"))) {
				for (Path p : libs.toList()) {
					if (!p.getFileName().toString().equals("plugins")) {
						Files.createSymbolicLink(lib.resolve(p.getFileName().toString()), p.toAbsolutePath());
					}
				}
			}
			Path plugins = Files.createDirectories(lib.resolve("plugins"));
			Files.copy(Env.pluginJar(), plugins.resolve("TlaPlugin.jar"), StandardCopyOption.REPLACE_EXISTING);
			home = dst;
			return dst;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * Runs USE in {@code cwd}. With a spec, the commands go into a command file and the run may be quiet (-q),
	 * which gives the exit code 2 after any error but prints nothing. Without a spec, the commands go to stdin,
	 * the run is never quiet, and USE exits 0 after an error.
	 */
	public static Run run(Path cwd, Optional<Path> spec, boolean quiet, String... commands) {
		return run(cwd, spec, quiet, List.of(), commands);
	}

	/** Like the run above, with JVM flags for the USE process. They follow those of {@link Env#java}, so they win. */
	public static Run run(Path cwd, Optional<Path> spec, boolean quiet, List<String> jvmFlags, String... commands) {
		if (spec.isEmpty() && quiet) {
			throw new IllegalArgumentException("USE needs a specification file with -q");
		}
		try {
			Path h = home();
			List<String> cmd = Env.java();
			cmd.addAll(jvmFlags);
			cmd.addAll(List.of("-jar", Env.useHome().resolve("lib/use-gui.jar").toString(), "-H=" + h, "-nogui", "-nr"));
			if (quiet) {
				cmd.add("-q");
			}
			String script = String.join("\n", commands) + "\n";
			if (spec.isPresent()) {
				Path file = Files.createTempFile(cwd, "cmds", ".cmd");
				Files.writeString(file, script);
				cmd.add(spec.get().toString());
				cmd.add(file.toString());
			}
			ProcessBuilder pb = new ProcessBuilder(cmd).directory(cwd.toFile()).redirectErrorStream(true);
			Process p = pb.start();
			try (var out = p.getOutputStream()) {
				if (spec.isEmpty()) {
					out.write((script + "quit\n").getBytes(StandardCharsets.UTF_8));
				}
			}
			String text = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			if (!p.waitFor(120, TimeUnit.SECONDS)) {
				p.destroyForcibly();
				throw new AssertionError("USE did not end in 120 seconds:\n" + text);
			}
			List<String> lines = text.lines().filter(l -> !l.startsWith("Picked up")).toList();
			return new Run(p.exitValue(), lines);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError(e);
		}
	}

	/** The names of the files in {@code cwd/out}, sorted. Empty when the folder does not exist. */
	public static List<String> outFiles(Path cwd) {
		Path out = cwd.resolve("out");
		if (!Files.exists(out)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(out)) {
			return files.map(p -> p.getFileName().toString()).sorted().toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The exit code of the quiet run of the same scenario. */
	public static int exitCode(Path cwd, Path spec, String... commands) {
		return run(cwd, Optional.of(spec), true, commands).exit();
	}
}
