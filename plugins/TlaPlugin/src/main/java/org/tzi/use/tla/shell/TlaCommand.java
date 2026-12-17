package org.tzi.use.tla.shell;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.tzi.use.main.Session;
import org.tzi.use.main.shell.runtime.IPluginShellCmd;
import org.tzi.use.runtime.shell.IPluginShellCmdDelegate;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.SpecFiles;
import org.tzi.use.tla.api.TlcRunOptions;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.core.TlaGenerator;
import org.tzi.use.tla.read.ModelReader;
import org.tzi.use.tla.store.SpecWriter;
import org.tzi.use.tla.tlc.TlcRunner;

/**
 * The shell command {@code tla [-check] [-tlc <jar>] <outDir>}. It calls the ports in order and stops at the first
 * refusal. On a refusal or an internal error it removes the spec files of the loaded model.
 */
public final class TlaCommand implements IPluginShellCmdDelegate {
	private static final int TIMEOUT_SECONDS = 600;

	@Override
	public void performCommand(IPluginShellCmd cmd) {
		Session session = cmd.getSession();
		Optional<String> name = ModelReader.modelName(session);
		Args args;
		try {
			args = Args.parse(cmd.getCmdArgumentList());
		} catch (IllegalArgumentException e) {
			Reporter.refusals(List.of(usage()));
			return;
		}
		try {
			run(session, name, args);
		} catch (PluginError e) {
			Reporter.internal(stageOf(e), e);
			clear(name, args.outDir());
		}
	}

	private void run(Session session, Optional<String> name, Args args) {
		Outcome<LoweredModel> read = ModelReader.read(session);
		if (read instanceof Refused<LoweredModel> refused) {
			refuse(refused.refusals().toList(), name, args.outDir());
			return;
		}
		LoweredModel lowered = ((Ok<LoweredModel>) read).value();
		Outcome<GeneratedSpec> generated = TlaGenerator.generate(lowered);
		if (generated instanceof Refused<GeneratedSpec> refused) {
			refuse(refused.refusals().toList(), name, args.outDir());
			return;
		}
		GeneratedSpec spec = ((Ok<GeneratedSpec>) generated).value();
		Outcome<SpecFiles> written = SpecWriter.write(spec, args.outDir());
		if (written instanceof Refused<SpecFiles> refused) {
			refuse(refused.refusals().toList(), name, args.outDir());
			return;
		}
		SpecFiles files = ((Ok<SpecFiles>) written).value();
		if (args.check()) {
			checkWith(files, args, name, lowered, spec);
		}
	}

	private void checkWith(SpecFiles files, Args args, Optional<String> name, LoweredModel lowered, GeneratedSpec spec) {
		Path jar = args.tlcJar().orElse(null);
		if (jar == null) {
			refuse(List.of(Refusal.of(RefusalCode.TLC_JAR_MISMATCH, Site.none())), name, args.outDir());
			return;
		}
		Outcome<TlcVerdict> verdict = TlcRunner.check(files, jar, new TlcRunOptions(false, TIMEOUT_SECONDS));
		if (verdict instanceof Refused<TlcVerdict> refused) {
			refuse(refused.refusals().toList(), name, args.outDir());
		} else if (verdict instanceof Ok<TlcVerdict> ok && ok.value() instanceof NoError done) {
			List<String> actions = Reporter.actions(spec);
			Reporter.scope(done, actions, lowered, spec);
			if (done.distinct() == done.initial()) {
				// No step left the initial states, so the run checked them alone: never a full pass (#256).
				refuse(List.of(Refusal.of(RefusalCode.ONLY_INITIAL_STATES, Site.of(spec.main().name().value()), done.distinct(),
						actions.isEmpty() ? "Next declares no action" : "no action of Next leads to a new state")), name, args.outDir());
			}
		} else if (verdict instanceof Ok<TlcVerdict> ok) {
			Reporter.verdict(ok.value());
		}
	}

	private void refuse(List<Refusal> refusals, Optional<String> name, Path outDir) {
		Reporter.refusals(refusals);
		clear(name, outDir);
	}

	private static void clear(Optional<String> name, Path outDir) {
		if (name.isEmpty() || outDir == null) {
			return;
		}
		Outcome<List<Path>> cleared = SpecWriter.clear(name.get(), outDir);
		if (cleared instanceof Ok<List<Path>> ok) {
			Reporter.deleted(ok.value());
		} else if (cleared instanceof Refused<List<Path>> refused) {
			Reporter.refusals(refused.refusals().toList());
		}
	}

	private static Refusal usage() {
		return Refusal.of(RefusalCode.TLA_USAGE, Site.none());
	}

	private static String stageOf(PluginError error) {
		return error.getMessage() != null && error.getMessage().contains("U3") ? "core" : "plugin";
	}

	/** The parsed command line: the output folder, whether to check, and the jar path of -tlc. */
	private record Args(Path outDir, boolean check, Optional<Path> tlcJar) {
		static Args parse(String[] words) {
			boolean check = false;
			Optional<Path> jar = Optional.empty();
			Path out = null;
			for (int i = 0; i < words.length; i++) {
				String w = words[i];
				switch (w) {
					case "-check" -> check = true;
					case "-tlc" -> {
						if (i + 1 >= words.length) {
							throw new IllegalArgumentException(w);
						}
						jar = Optional.of(Path.of(words[++i]));
					}
					default -> {
						if (w.startsWith("-") || out != null) {
							throw new IllegalArgumentException(w);
						}
						out = Path.of(w);
					}
				}
			}
			if (out == null) {
				throw new IllegalArgumentException("no output directory");
			}
			return new Args(out, check, jar);
		}
	}
}
