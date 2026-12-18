# Spec 15c: a stale verdict file survives a usage error

Goal: the TLA+ plugin is never wrong in silence. A CI job reads the outcome of a `tla` run from `tla-verdict.json` in the output folder. Today a usage error returns before the stale file is deleted, so the file of an earlier run survives and can say `pass` while the run exits 4.

Files sit in `spec-15c-files/` next to this spec. `repro.sh <use_home> <label>` runs every case below in a fresh folder, with the models `fire.use` (passes) and `inv.use` (violates an invariant) of `plugins/TlaPlugin/src/test/resources/verdict/`. Each run is `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr -q <model> s.cmd`, where `s.cmd` holds the command line and `exit`. "Stage" means a passing run `tla -check -tlc $TLC_JAR <folder>` on `fire.use` first (exit 0, `<folder>/tla-verdict.json` says `pass`).

## 1. Behavior today

Measured at `7aef6ade` (head of `claude/u15-1797534573`), Bazel-built home. Transcript: `measure-head.txt`.

| Case | Stage | Model, command line | `-q` exit | Files left |
| --- | --- | --- | --- | --- |
| c1 | `out` | `inv.use`, `tla -check -timeout 5s -tlc $TLC_JAR out` | 4 | `out/`: `Fire.cfg`, `Fire.tla`, `tla-verdict.json` with `"outcome":"pass"` |
| c2 | `out` | `inv.use`, `tla -bogus out` | 4 | same as c1 |
| c3 | `out` | `inv.use`, `tla -check -tlc $TLC_JAR` | 4 | same as c1 |
| c4 | `out`, `other` | `inv.use`, `tla out other` | 4 | `out/` and `other/` each keep a `pass` verdict file |
| c5 | none | `inv.use`, `tla -bogus out` | 4 | `out/` absent |
| c6 | none, `out/tla-verdict.json/x` created as folders | `inv.use`, `tla -bogus out` | 4 | `out/tla-verdict.json/` kept; one console line `TLA_USAGE` |
| c7 | `out` | `inv.use`, `tla -check -tlc $TLC_JAR out` | 12 | `out/`: `Fire.*`, `Inv.*`, verdict `invariant_violated` |
| c8 | none | `fire.use`, `tla -check -tlc $TLC_JAR out` | 0 | `out/`: `Fire.*`, verdict `pass` |
| c9 | `out` | `inv.use`, `tla -check -timeout out` | 4 | `out/` keeps the `pass` verdict file |

The console line of every usage error is `Error: tla: TLA_USAGE -: usage: tla [-check] [-tlc <jar>] [-timeout <seconds>] <outDir>`. c1, c2, c4 and c9 are the defect: the line names `out` and the `pass` file of the earlier run survives a run that exits 4.

## 2. Behavior required

### Decision

Keep the plan: a usage error writes no verdict file, and status 4 alone gives its outcome. Add one step: before it reports, the usage error deletes `tla-verdict.json` in every word of the line that may name a folder. Such a word is any word that does not start with `-` and is not the value of `-tlc`. The value of `-timeout` counts, because a missing bound can make the folder read as the bound (c9). The run deletes nothing else, creates no folder, and touches no `.tla` or `.cfg` file.

Rejected: "the last word only". It leaves `out/` stale in `tla out other` (c4) and in `tla out -bogus`. Deleting in every candidate word costs the same code and touches only a file the plugin itself writes.

When the line names no folder (c3), no folder is the run's, so nothing is deleted. The run stays explicit through status 4 and the `TLA_USAGE` line. A reader of `out/` reads a folder the line never named.

When a delete fails, the run adds an `OUTPUT_UNWRITABLE` refusal with the folder as its site to the `TLA_USAGE` refusal. Both print, in that order, and the status stays 4.

### Claims

Judge of every claim: the file system after the run, and the `-q` status against the outcome table of `shape.md` ("Outcomes and the verdict file": `refused` is 4). No TLC judge is needed: no claim runs TLC after the stage.

| # | Case | Expected `-q` exit | Expected files | Broken variant that fails it |
| --- | --- | --- | --- | --- |
| C1 | c1: stale `pass`, bound `5s` is not an integer | 4 | `out/`: `Fire.cfg`, `Fire.tla`; no `tla-verdict.json` | the head (no delete on a usage error) |
| C2 | c2: stale `pass`, unknown option `-bogus` | 4 | same as C1 | the head |
| C3 | c4: stale `pass` in `out/` and `other/`, two folders | 4 | `out/` and `other/` keep `Fire.*`; neither has `tla-verdict.json` | delete in the last word only (`out/` survives) |
| C4 | c9: stale `pass`, `-timeout` with no bound before `out` | 4 | `out/`: `Fire.*`; no `tla-verdict.json` | skip the value of `-timeout` as well as of `-tlc` |
| C5 | c3: stale `pass`, no folder on the line | 4 | `out/` unchanged, verdict still `pass`; console `TLA_USAGE` line | treat the `-tlc` value as a folder: the jar is a file, the delete fails, and a second line `OUTPUT_UNWRITABLE` appears |
| C6 | c5: no stale file, `tla -bogus out` | 4 | `out/` absent: a usage error writes no file and creates no folder | delete through `SpecWriter.writeVerdict` or any path that calls `prepareDirectory` |
| C7 | c6: `out/tla-verdict.json` cannot be deleted | 4 | `out/tla-verdict.json/` kept; console lines `Error: tla: TLA_USAGE -: usage: ...` then `Error: tla: OUTPUT_UNWRITABLE out: output directory cannot be written` | ignore the delete's refusal (only the `TLA_USAGE` line prints) |
| C8 | c7: stale `pass`, valid `tla -check -tlc $TLC_JAR out` on `inv.use` | 12 | verdict `invariant_violated` | any change to the valid path |
| C9 | c8: valid passing run on `fire.use` | 0 | verdict `pass` | any change to the valid path |

C1 to C4 fail on the head (measured). C5 to C9 hold on the head and on the fix (measured). The broken variants of C3 to C7 are inferred, not run. A test for C7 makes the delete fail with a non-empty folder named `tla-verdict.json`; `chmod` does not stop a root user.

Gate line: no row is added to `coverage.tsv`, so `claims live=72 pending=4 failed=0 surviving-mutants=0` stays.

Test class to extend: `plugins/TlaPlugin/src/test/java/org/tzi/use/tla/shell/VerdictFileTest.java` (target `//plugins/TlaPlugin:it_VerdictFileTest`). Its helpers `stage`, `quiet`, `files` and `consoleErrors` cover every claim. `TimeoutShellTest.T3_*` already checks that a bad bound is a usage error with exit 4 and no spec; it needs no change.

## 3. Where the change goes

- Component: shell. File: `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/shell/TlaCommand.java`.
- Root cause: `performCommand`, lines 56 to 61 at `7aef6ade`. The `catch (IllegalArgumentException e)` around `Args.parse` reports `TLA_USAGE` and returns. `SpecWriter.deleteVerdict(args.outDir())` runs only at line 63, after a parse that succeeded. Every case that reaches the catch (c1, c2, c4, c9) keeps the stale file; c7 and c8, which parse, replace it.
- Port used: `SpecWriter.deleteVerdict(Path outDir) -> Outcome<List<Path>>` (`shape.md`, store component). It already returns `Ok` when the file or the folder is missing, and `OUTPUT_UNWRITABLE` on an `IOException`. No port signature changes. The self-model needs no change (`it_ModelConformanceTest` passes on the fix).
- Document: `p2p/tla-plugin/shape.md`, "Outcomes and the verdict file", last paragraph: "A usage error names no folder, and an unwritable folder cannot hold the file, so the exit status alone gives the outcome in those two runs." Replace the first clause with the rule of the Decision above. The line in "SpecWriter" ("removes a stale `tla-verdict.json` when a run starts") then holds for a usage error too.

## 4. Smallest change

In the catch of `performCommand`, collect the `TLA_USAGE` refusal into a list, then call `SpecWriter.deleteVerdict` on each path of a new `Args.folders(String[] words)` and append any refusal. Report the list once. `Args.folders` sits next to `Args.parse`, so one record knows the option arity: it skips the word after `-tlc` and every word that starts with `-`, and returns the rest as paths. 24 lines, `src/main` only: `fix-15c.diff`.

Tried at `7aef6ade`:
- `bazel build //use-assembly:use_home`: exit 0.
- `repro.sh` on the fixed home: C1 to C9 hold (`measure-fix.txt`).
- `bazel test --config=ci //plugins/TlaPlugin:unit //plugins/TlaPlugin:gate_test //plugins/TlaPlugin:it_TlaCommandTest //plugins/TlaPlugin:it_VerdictFileTest //plugins/TlaPlugin:it_TimeoutShellTest`: exit 0, 5 of 5 pass.
- `bazel test --config=ci` on `it_ArchitectureTest`, `it_ArchitectureCaseTest`, `it_ArchRulesTableTest`, `it_ClosingRulesTest`, `it_ComponentTableTest`, `it_ModelConformanceTest`, `it_TlaCommandIoFailureTest`: exit 0, 7 of 7 pass.

## 5. Found, not fixed

- A run on one model leaves the `.tla` and `.cfg` of another model in the same folder (c7: `Fire.*` next to `Inv.*`). `clear` deletes only the current model's files. Harmless to the verdict, since the file names the model; noted only.
