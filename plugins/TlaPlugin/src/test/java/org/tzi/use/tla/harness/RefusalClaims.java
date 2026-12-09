package org.tzi.use.tla.harness;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.read.ReadTestPort;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.UseShell;

/** The live claims of U1: a-17 and b-7. Each runs the real shell and the in-process port. */
public final class RefusalClaims implements Function<CoverageRow, LiveClaim> {
	@Override
	public LiveClaim apply(CoverageRow row) {
		if (!(row.predicate() instanceof ClaimPredicate.Refused expected)) {
			throw new IllegalStateException("U1 has only refused claims live: " + row.id());
		}
		String id = row.id().value();
		return mutant -> {
			Set<RefusalCode> disabled = Set.of();
			if (mutant.isPresent()) {
				if (!(mutant.get() instanceof DisableRule rule)) {
					throw new IllegalStateException("U1 has only DisableRule mutants");
				}
				disabled = Set.of(rule.code());
			}
			boolean inProcess = inProcess(id, expected, disabled);
			// USE cannot disable a rule of the plugin, so the shell run covers the real plugin only.
			return mutant.isPresent() ? inProcess : inProcess && shell(id, expected);
		};
	}

	private static boolean inProcess(String id, ClaimPredicate.Refused expected, Set<RefusalCode> disabled) {
		Outcome<?> outcome = switch (id) {
			case "a-17" -> ReadTestPort.read(Optional.empty(), new NoConstants(), disabled);
			case "b-7" -> ReadTestPort.read(Optional.of(Models.compile(Env.model("b/probe-constants.use"))), new NoConstants(), disabled);
			default -> throw new IllegalStateException("no scenario for " + id);
		};
		if (outcome instanceof Refused<?> refused) {
			for (Refusal r : refused.refusals().toList()) {
				if (r.code() == expected.code() && r.site().element().equals(expected.element())) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean shell(String id, ClaimPredicate.Refused expected) {
		Path cwd = Env.tempDir("claim-" + id);
		var run = switch (id) {
			case "a-17" -> UseShell.run(cwd, Optional.empty(), false, "open " + Env.model("a/mapempty.use"), "tla out");
			case "b-7" -> UseShell.run(cwd, Optional.of(Env.model("b/probe-constants.use")), false, "tla out");
			default -> throw new IllegalStateException("no scenario for " + id);
		};
		boolean line = !run.matching("tla: " + expected.code() + " " + expected.element() + ": ").isEmpty();
		boolean noSpec;
		try (var files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : java.util.stream.Stream.<Path>empty()) {
			noSpec = files.noneMatch(p -> p.toString().endsWith(".tla") || p.toString().endsWith(".cfg"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return line && noSpec;
	}
}
