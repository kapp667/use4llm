---
name: verify-use
description: Drive the real USE shell built from this checkout (use-gui.jar with -nogui) on a model and a command file, and judge the whole transcript against a reviewed expectation. Use when a change touches use-core or use-gui and a unit test is not enough proof, or when asked to confirm what the shell prints for a SOIL statement, an operation call, a label, an assert, check or info model.
---

# Verify the USE shell

The user drives USE through its shell, a command line. A run loads a model, feeds USE a command file and records what the shell printed. Paths are relative to the repo root. `<evidence>` is a folder you choose outside the checkout.

A run counts only after `drive.sh` printed `PASS` for it. `drive.sh` compares the whole normalized transcript with the journey's `expected.txt`, line by line, and compares USE's exit status with the expected one. A missing error, an extra error, a wrong value and a changed refusal message all fail. Do not judge a transcript by eye.

## Launch

USE here is a short-lived process. Launch means build the jar once per source change. No server stays up.

1. Build the jar. It needs Bazel on `PATH`.
	`bazel build //use-assembly:use_home`
	If the build fails for a missing dependency, run it again with network access. The result is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`.
2. Point `USE_HOME` at a USE 7.5.0 release, the folder that holds `etc/use.properties`.
	`export USE_HOME=<USE 7.5.0 folder>`
	If `USE_HOME` is not set, `ci/journeys/use-home.sh` downloads the release from `github.com/useocl/use`, checks its SHA-256 and caches it in `$HOME/.cache/use4llm-gate`. That is the cache that `ci/lead-gate.sh` also uses.
3. Ready means that `doctor.sh` prints `doctor: worth driving`.

Do not use `bin/use` from the release. It has CRLF line endings and fails on Linux. Run the jar with `java -jar`, as the scripts do.

## Doctor

`.claude/skills/verify-use/scripts/doctor.sh` is read-only and takes a few seconds. Run it before the first drive and whenever a result looks odd. It checks Java 21 or later, `etc/use.properties` under `USE_HOME`, a jar newer than every file under `use-core/src/main` and `use-gui/src/main`, that the jar starts as USE 7.5.0, that `info model` prints the labels of the label journey's model and that it prints the assert of the assert journey's model. The assert check comes last. A stale jar is the most common false result. Rebuild on any `FAIL` line.

## Drive

A journey is a folder in `.claude/skills/verify-use/journeys/` with these files:

- `model.use` is the model that USE loads.
- `commands.cmd` holds USE shell commands, one per line, ending with `exit`.
- Any other `.cmd` file is a file that `commands.cmd` opens.
- `expected.txt` is the whole normalized transcript, reviewed by hand.
- `exit-status` is optional and holds USE's expected exit status. The default is `0`.
- `flags` is optional and holds extra USE options, such as `-q`, on one line.
- Any other `.use` file is optional, for a file that the model imports or that the command `open` reads.

Run one journey:

`.claude/skills/verify-use/scripts/drive.sh .claude/skills/verify-use/journeys/<journey> <evidence>/<name>`

`drive.sh` copies the journey to `<evidence>/<name>/run` and runs `java -jar bazel-bin/use-assembly/use_home/lib/use-gui.jar -H=$USE_HOME -nogui -nr model.use commands.cmd` there, with no input. It removes the JVM's `Picked up` lines and replaces timings such as `in 0.010s` and `in 1,234ms.` with `in <t>`. It drops the path of the `run` folder, so an absolute path to a file of the journey shows as the file name. Then it compares. It prints `PASS` or `FAIL` last and exits `0` only on `PASS`.

To write a new journey, write `model.use` and `commands.cmd`, then run `drive.sh` with an empty `expected.txt`. The run fails. Read `<evidence>/<name>/transcript.txt` line by line and check every value and every message against the model by hand. Only then copy the transcript to `expected.txt`. A copied transcript that nobody checked proves only that USE prints the same thing twice.

The feature files in `.claude/skills/verify-use/features/` say what each feature must show and which journey covers it. Read the index first: `.claude/skills/verify-use/features/README.md`.

## Evidence

Each run leaves these files in `<evidence>/<name>/`:

- `run/` is the copy of the model and the command file that USE ran in.
- `transcript.raw.txt` holds everything USE printed, with the commands echoed.
- `transcript.txt` is the normalized transcript.
- `status` holds USE's exit status. `124` or `137` means a timeout.
- `expected.txt` and `diff.txt` hold the expectation and its difference from the transcript.
- `verdict` holds `PASS` or `FAIL`.

Follow these proof standards:

- Drive the real shell from the built jar. Do not call USE classes from a test harness.
- Keep the action and the state. Follow each `!` statement with a `?` query that shows the state it left.
- Check a refusal twice. The error line must appear, and a `?` query after it must show the state unchanged.
- USE exits `0` after a shell command fails. Only a model that does not load gives exit `1`. Never read success from the exit status alone.
- A judge that never failed proves nothing. Run `prove.sh` after you edit a script, an expectation or the normalization, and on a new machine.

`.claude/skills/verify-use/scripts/prove.sh <evidence root>` runs every journey, which must all pass. It also runs a control, the label journey with one expected value changed, which must fail. It prints `ALL PASS` or `SOME FAIL`. When `drive.sh` cannot run USE, for example without the jar, `prove.sh` prints the message of `drive.sh` and exits 2.

## Cleanup

Nothing runs in the background, so no process needs to be stopped. `drive.sh` writes only under `<evidence>`, and `doctor.sh` removes its temporary folder. The build output under `bazel-bin` is ignored by git, and the next drive needs it. Do not run `bazel clean`, because the next drive then rebuilds the jar. End with `git status --short`, which must list only the files you changed. Keep `<evidence>`, because it is the proof. Never edit or delete the folder that `USE_HOME` names.

## Helpers

The helpers are in `.claude/skills/verify-use/scripts/`. All are executable, and each file's header shows its usage.

- `doctor.sh` takes no arguments.
- `drive.sh <journey dir> <evidence dir>` runs and judges one journey.
- `prove.sh <evidence root>` runs every journey and the control.

`verify-assert-transparency` checks the promise of `assert` over generated models. `ci/journeys/run-all.sh` runs the repository's own end-to-end journeys, which check required and forbidden lines. This skill checks the whole transcript of one journey at a time.

## Isolation

Two drives can run side by side, because each one has its own `<evidence>/<name>/run`. Do not build while a drive runs, because the build rewrites the jar that the drive reads.

## Not covered yet

Every feature in `features/` has a journey. No journey drives `check -v`, `-d` and `-a`, named invariants, the `N/A` result, or structure violations in the `check` summary. The GUI, the `gen` generator commands and plugins have no feature file.
