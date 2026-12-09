package org.tzi.use.tla.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Plants entries in an output folder that cannot be read, and takes a snapshot of a folder. */
public final class Folder {
	/** Bytes that are not UTF-8, so reading the entry as text fails for every user, root included. */
	private static final byte[] NOT_TEXT = { (byte) 0xFF, (byte) 0xFE, (byte) 0xFD, '\n' };

	private Folder() {
	}

	/** A regular file at dir/name whose text read fails. */
	public static Path plantUnreadableFile(Path dir, String name) {
		try {
			return Files.write(Files.createDirectories(dir).resolve(name), NOT_TEXT);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** A directory at dir/name: it exists, and reading it as a file fails for every user. */
	public static Path plantDirectory(Path dir, String name) {
		try {
			return Files.createDirectories(Files.createDirectories(dir).resolve(name));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Every entry under dir, by relative path: the sha256 of a file, or "dir" for a directory. */
	public static Map<String, String> snapshot(Path dir) {
		Map<String, String> entries = new TreeMap<>();
		try (Stream<Path> walk = Files.walk(dir)) {
			for (Path p : walk.toList()) {
				String key = dir.relativize(p).toString();
				entries.put(key, Files.isDirectory(p) ? "dir" : Env.sha256Hex(new String(Files.readAllBytes(p), StandardCharsets.ISO_8859_1)));
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return entries;
	}
}
