package org.tzi.use.tla.read;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The read component deletes a file, which only store and tlc may. */
public final class ReadWritesFile {
	public void delete(Path path) throws IOException {
		Files.delete(path);
	}
}
