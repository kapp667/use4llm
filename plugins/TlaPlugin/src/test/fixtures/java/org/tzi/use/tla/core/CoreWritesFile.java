package org.tzi.use.tla.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Route 1: the core writes a file. */
public final class CoreWritesFile {
	public void write(Path path) throws IOException {
		Files.writeString(path, "x");
	}
}
