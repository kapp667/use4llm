package org.tzi.use.tla.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Route 4: a destructive class in api, which only holds records, enums, sealed interfaces and exceptions. */
public final class ApiDeletes {
	private ApiDeletes() {
	}

	public static void delete(Path path) throws IOException {
		Files.delete(path);
	}
}
