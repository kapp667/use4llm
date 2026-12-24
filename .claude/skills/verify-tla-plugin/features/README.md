# TLA+ plugin verification map

This folder is the maintained source for verifying what a user of the TLA+ plugin sees in the USE shell. Read the index, then use the matching feature file as the recipe.

| Feature | File | Journeys |
| --- | --- | --- |
| The `tla` command and its arguments | `tla-command.md` | `usage`, `internal-error` |
| Refusals and the slice | `refusals.md` | `no-model-parse-error`, `constants-unset`, `check-stops-before-tlc`, `self-model-refused`, `await-in-block-refused`, `process-refused`, `choice-refused`, `procedure-recursive-refused`, `enabled-refused`, `expr-refused`, `reserved-name-refused`, `configuration-word-refused`, `runtime-type-refused` |
| Files the command deletes or keeps | `output-files.md` | `generated-deleted`, `hand-written-kept`, `no-model-keeps-generated`, `output-unwritable` |
| The TLC run of `tla -check` | `tlc-run.md` | `check-stops-before-tlc`, `constants-check-passes`, `scope-line-pass`, `only-initial-refused`, `property-violated`, `deadlock`, `labelled-body-lowered`, `process-lowered`, `choice-lowered`, `procedure-lowered`, `enabled-invariant-violated`, `two-variables-violated`, `expr-core-checked`, `map-checked`, `powerset-limit`, `undefined-violated`, `query-precondition`, `init-precondition`, `procedure-unlabelled-refused`, `unread-query-refused`, `label-done`, `constant-negative`, `collection-kinds-compared`, `sorted-key-refused`, `assigned-parameter-violated`, `init-link-twice` |

## Baseline preconditions

- A USE 7.5.0 home with the fork's `use-gui.jar` and `use-core-*.jar` of the `TLA+` branch.
- The plugin jar of the Bazel build, `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`, from `bazel build //use-assembly:use_home`.
- `scripts/doctor.sh <USE home> <plugin jar> [tla2tools.jar]` prints `doctor: worth driving`.

## Driving conventions

- Drive only through `scripts/drive.sh`. It runs `java -jar <USE home>/lib/use-gui.jar -H=<private home> -nogui -nr`. The private home's `lib/plugins` holds the plugin jar and nothing else.
- Every run starts in a fresh run folder, and `drive.sh` copies the journey's `in/` there.
- A journey whose `mode` is `spec <file>` runs twice from the same start. The run without `-q` gives the transcript. The run with `-q` gives the exit status, which is 2 after any error line.
- A journey whose `mode` is `stdin` has no model file. USE reads the commands on stdin and always exits 0, so the error lines are the proof.
- USE resolves a relative path given to `open` against another folder than the run folder. Write `@RUN@/<file>` in `cmds`.

## Proof and skip reporting

- A journey counts only when `drive.sh` prints `PASS <journey>`. It compares the whole normalized transcript, the exit status, and the sha256 of every file under `out/`.
- Report a journey that cannot run with the command and the unmet precondition. Do not report a feature as verified through another feature's journey.

## Feature entry contract

Each feature file has an H1 title and one paragraph. The H2s follow in this order: `Sub-features`, `How to get to it (user POV)`, `Driving it with drive.sh`, and `Gotchas`.
