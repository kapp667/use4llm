---
name: verify-tla-plugin-model
description: Check the promise of the TLA+ plugin's self-model, plugins/TlaPlugin/model/tla-plugin.use, with the real USE shell and the real ModelValidator. The object diagram after init satisfies R1 to R7, R10, R14 and the run invariants, each invariant group rejects its own broken variant, and no state of a stated scope has a port used by a component other than the shell, a console effect outside the shell, or a second shell command. Use after any change to plugins/TlaPlugin/model/tla-plugin.use, or when asked whether the plugin's design still holds its own architecture rules.
---

# Verify the self-model of the TLA+ plugin

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home` (the `use-gui.jar` and the plugin jars of `lib/`).

The plugin's design is a USE model. `components.tsv`, `arch-rules.tsv`, `port-signatures.tsv`, `effects.tsv`, `entries.tsv`, `useplugin.xml` and `RefusalCode.java` are generated from it, so a wrong rule in the model becomes a wrong rule in the build. This skill checks the model itself, over every case of a stated scope.

Paths are relative to the repository root. `<evidence>` is a new folder outside the checkout.

## The promise

- **Property.** After `Plugin::build`, USE accepts the object diagram. R1 to R6, the effect rules R7 and R14, the entry rules R10, `UniqueCode`, `UniqueMethod`, `RefusedLeavesNoSpec` and `DoneHasSpec` all hold. In every diagram of the scopes below, no component other than `shell` uses a port, no component other than `shell` has the `console` effect, and the shell has at most one command.
- **Harm if it breaks.** A forbidden dependency, a file write in the core, a second shell command or a console write outside the shell's owner class passes the generated architecture tests, or a refused run leaves a spec behind. The plugin is then wrong in silence.

## Tools and why

- USE's `check` judges one state against every invariant. It is the oracle.
- The ModelValidator (`mv -validate`) searches every state inside given bounds. A SAT state counts only when USE's `check` accepts it. An UNSAT answer means that no state of the bounds exists. It cannot translate `String.size`, `substring` and `concat`, so its rows run on a variant of the model without the bodies of `R14_ConsoleOwner` and `R10_CommandIsThePortAndItsUsage` (the mutants `no-r14` and `no-r10-usage`). The row `mv-refuses-string-ops` shows that the real model is refused with an explicit error.
- There is no TLC run. No TLA+ spec of the self-model exists before the plugin generates one, so `/statechart` has no state graph to read.

## Launch

You need a USE home of the fork's `TLA+` build (it holds `lib/use-gui.jar`), Java 21 and a JDK.

1. Build the ModelValidator jar once per ModelValidator change: `bazel build //plugins/ModelValidator:ModelValidator_plugin`. It writes `bazel-bin/use-assembly/use_home/lib/plugins/ModelValidatorPlugin.jar`.
2. Ready means that step 1 exited 0. `check.py` builds its own private USE home from the two arguments and leaves the USE home you pass unchanged.

## Run

`.claude/skills/verify-tla-plugin-model/check.py <USE home> bazel-bin/use-assembly/use_home/lib/plugins/ModelValidatorPlugin.jar <evidence>`

The run takes about 10 seconds. It prints one `PASS <case>` or `FAIL <case>` line per row of `cases.tsv`, then `model-check: N of N cases passed`. A run counts only when it prints that last line with N equal to the row count and exits 0. Pass `--model <file>` to check another model file, such as a scratch copy with a change under test.

## The table

`cases.tsv` holds one row per check, with the columns `case`, `model`, `cmds`, `require` and `forbid`.

- `model` is `real` (the committed model), a mutant of `mutants.tsv`, or mutants joined by `+`, applied from left to right. A mutant replaces text that must occur exactly once in the model. In `old` and `new`, the two characters `\n` stand for a line break.
- `cmds` is a command file under `cmds/`.
- A row passes when USE exits 0, every `require` pattern matches a transcript line, and no `forbid` pattern matches. The common patterns `Error`, `Exception` and `N/A` always count as forbidden.
- Patterns are separated by `;;`.

| Case | Model | What it proves |
| --- | --- | --- |
| `init` | real | `check` after `init` gives 20 invariants and 0 failures, with no `N/A`. The diagram has 7 components, 72 refusals, 14 methods and 2 entries |
| `steps` | real | The `Run` steps reach `refused` with `files=false` and `exitCode=4`, then `done` with `files=true` and `exitCode=0`, with 0 failures |
| `sat` | `no-r14`, `no-r10-usage` | `cmds/sat.properties` is SATISFIABLE and USE's `check` on that state prints 0 failures. The bounds are 2 to 3 components named from `shell`, `core` and `read`, 2 to 3 ports, and 2 to 3 `Uses` links |
| `unsat` | same | `cmds/unsat.properties` is UNSATISFIABLE. The bounds are the components `core`, `read` and `store` with at least one `Uses` link, so R2 holds over every state of that scope |
| `mv-refuses-string-ops` | real | The ModelValidator refuses the real model and names `R14_ConsoleOwner` and `R10_CommandIsThePortAndItsUsage`. It prints no verdict |
| `effects-sat` | `need-console` and the two above | `cmds/effects.properties` (2 to 4 components, the effects `console` and `fs`) is SATISFIABLE when a component must have `console`. The state has `console` in `shell` only, and `check` prints 0 failures |
| `effects-unsat` | `need-console-outside-shell` and the two above | The same bounds are UNSATISFIABLE when a component other than `shell` must have `console`, so R7 holds for the console over every state of that scope |
| `entries-unsat` | `need-two-commands` and the two above | `cmds/entries.properties` (1 component, 2 to 3 entries) is UNSATISFIABLE when two entries must be shell commands, so R10 holds for commands over every state of that scope |
| `broken-edge` | `edge-core-read` | The edge from `core` to `read` makes `check` report `R2_OnlyShellUsesPorts` FAILED |
| `broken-r2-dropped` | `r2-dropped` and the two above | Without R2, `unsat.properties` becomes SATISFIABLE, so the `unsat` row depends on R2 |
| `broken-contradiction` | `contradiction` and the two above | An invariant that never holds makes `sat.properties` unsatisfiable, so the `sat` row can fail |
| `broken-step` | `step-wrong-exit` | A `writeOk` that sets exit code 2 breaks `DoneHasSpec` |
| `broken-outcome-status` | `outcome-duplicate-status` | A `timeout` outcome with status 4, the status of `refused`, breaks `OneStatusPerOutcome`. Only status 0 and status 3 may repeat, each for two outcomes: `pass` and `generated`, `partial_pass` and `generated_partial` |
| `broken-partial-status` | `partial-status` | `generated_partial` with status 6 breaks `PartialOutcomesExit3` alone |
| `broken-third-partial` | `third-partial` | A third outcome with status 3 breaks `OneStatusPerOutcome` alone |
| `broken-r2-read-other-port` | `read-other-port` | `read` using the port `TlaGenerator` as well as `Slicer` breaks `R2_OnlyShellUsesPorts` alone |
| `broken-r7-slice-fs` | `slice-fs` | `slice.effects := Set{'fs'}` fails `R7_EffectHomes` and `R7_PureCoreAndApi`, and no other invariant |
| `broken-r7-core-fs` | `core-fs` | `core.effects := Set{'fs'}` fails `R7_EffectHomes` and `R7_PureCoreAndApi`, and no other invariant |
| `broken-r7-effect-open` | `effect-open` | An effect outside the closed list (`network` in `store`) fails `R7_EffectsClosed` alone |
| `broken-r7-console-in-read` | `console-in-read` | `console` in `read` fails `R7_EffectHomes` and `R14_ConsoleOwner` (`read` has no owner class) |
| `broken-r7-homes-dropped` | `effect-homes-dropped` and the rest | Without `R7_EffectHomes`, the `effects-unsat` bounds become SATISFIABLE with `console` in `read` or `store`, and `check` accepts that state. So the `effects-unsat` row depends on `R7_EffectHomes` |
| `broken-r14-owner-empty` | `owner-empty` | A shell with the console and no owner class fails `R14_ConsoleOwner` |
| `broken-r14-owner-outside` | `owner-outside-shell` | An owner class in another package fails `R14_ConsoleOwner` |
| `broken-r10-second-command` | `second-command` | A second `Entry` with a shell command fails `R10_OneMainOneCommand` alone |
| `broken-r10-one-command-dropped` | `one-command-dropped` and the rest | Without the command count of `R10_OneMainOneCommand`, the `entries-unsat` bounds become SATISFIABLE and `check` accepts the state. So the `entries-unsat` row depends on that count |
| `broken-r10-entry-outside-shell` | `entry-outside-shell` | The command entered in `core` fails `R10_EntryInShell` and `R10_CommandIsThePortAndItsUsage` |
| `broken-r10-usage` | `usage-mismatch` | A help text that differs from the `TLA_USAGE` template fails `R10_CommandIsThePortAndItsUsage` alone |

## Read a result

- A `FAIL` on a `real` row is a finding about the model or the tools. Read `<evidence>/<case>/transcript.txt` and tell the failure in the model's words: which invariant, on which objects. Do not weaken an invariant, a bound or a pattern until the row passes.
- A `sat` row that prints `INFO: SATISFIABLE` and then a failed invariant means the ModelValidator produced a state that USE rejects. That is a ModelValidator bug on this model. Open an issue and keep the row.
- A `FAIL` on a `broken-*` row means the check lost its power. If `mutants.tsv` no longer matches the model text, the runner stops and names the mutant. Fix the mutant, not the `real` rows.
- When you change the model on purpose, update `cases.tsv` in the same change. For example, change the component count of `init`.

## Scope and limits

- Verified: the 20 invariants over the diagram that `build()` makes, the `Run` step table on one run, and the three bounds scopes. Inside `sat.properties` and `unsat.properties`, every diagram of 2 to 3 components and 2 to 3 ports. Inside `effects.properties`, every diagram of 2 to 4 components named from `shell`, `core`, `read` and `store` with the effects `console` and `fs`. Inside `entries.properties`, every diagram of one component and 2 to 3 entries.
- Not verified by the ModelValidator: `R14_ConsoleOwner` and `R10_CommandIsThePortAndItsUsage`, which use `size`, `substring` and `concat`. Only USE's `check` judges them, on the diagram that `build()` makes and on the broken variants of `init.cmd`.
- Not verified: the generated files (`DriftTest` of the plugin's Maven build), the compiled ports against `port-signatures.tsv` (`ModelConformanceTest`), TLC on the model's spec (from unit U11), R3 beyond depth 2, and whether a `mayUse` entry is a USE package (no string operation tests a prefix).
- Gap in the model, found with `entries.properties`. `R10_OneMainOneCommand` counts the `IPlugin` entries whose `shellCmd` is empty, and the `Delegate` entries whose `shellCmd` is not. A third entry with the `IPlugin` interface and a non-empty `shellCmd` counts in neither group, so the validator finds a state with two non-empty `shellCmd` values that `check` accepts. The skill has no row for it, because a row would pass on the gap and fail when the model closes it.
- Known ModelValidator bug, issue #262. With bounds that name fewer string atoms than the model needs, it answers UNSATISFIABLE in silence. A second behavior shows on this model: when `String_max` is above a window, it prints `ERROR ... no this.atoms.String_stringN` and no verdict. Measured with the variants of the rows: `sat.properties` is SATISFIABLE for `String_max` 10 to 12, UNSATISFIABLE at 8 and 9, and an error from 13. `effects.properties` is SATISFIABLE for 9 to 13, UNSATISFIABLE at 8 and an error from 14. `entries.properties` is SATISFIABLE at 9 and 10 in its broken variant and an error from 11. `unsat.properties` is UNSATISFIABLE up to 12 and an error from 13. The four files set 12, 13, 10 and 12. Every UNSATISFIABLE row has a broken-variant row on the same file that is SATISFIABLE, so a silent UNSATISFIABLE from too few atoms would fail that row. Set `String_max` again when you add a string to a bounds file.
- The `unsat` rows say that no state of their scope exists. They do not say that no state exists.

## Planted routes

The plugin's Maven build, `bazel test //plugins/TlaPlugin/...`, refuses the routes around the self-model. A row appended to `components.tsv` fails `DriftTest`. A reference from `core` to `shell` fails ArchUnit rule R2. A dropped result in the main sources fails Error Prone with `[CheckReturnValue]`. `ci.sh` runs only `check.py`.

## Coverage record

| File | Covered part |
| --- | --- |
| `plugins/TlaPlugin/model/tla-plugin.use` | The classes `Plugin`, `Component`, `Port`, `Method`, `Refusal`, `Run`, `Entry` and `VerdictOutcome`, the associations `Offers`, `Uses`, `Declares` and `Enters`, `Plugin::build`, the `Run` steps and preconditions, the attributes `Component.effects` and `Component.effectOwner`, and the 19 invariants, among them R7, R10 and R14 |

`plugins/TlaPlugin/model/generate.cmd` is not covered. `DriftTest` reads it.

Sync commit: `e4e998f6`. U16 added the component `slice` with its port `Slicer`, which only `read` may use, the refusal codes `EMPTY_SLICE`, `SETTING_READS_REMOVED`, `DEADLOCK_ON_SLICE` and `PROPERTY_ON_SLICE`, and the outcome `generated_partial`, status 3. `R2_OnlyShellUsesPorts` allows that one port for `read`, `R7_PureCoreAndApi` covers `slice`, `OneStatusPerOutcome` lets status 3 repeat for two outcomes, and the new invariant `PartialOutcomesExit3` ties the two partial outcomes to status 3. The diagram has 7 components, 8 ports, 14 methods, 72 refusals and 12 outcomes, and the model has 20 invariants. The pools of `Component`, `Port`, `Method`, `Refusal` and `VerdictOutcome` match those counts. The change is intended, and the counts come from the model, not from the result. The mutant `r2-dropped` follows the new text of `R2_OnlyShellUsesPorts`. The rows `effects-sat`, `broken-r7-homes-dropped` and `broken-r10-one-command-dropped` count 21 invariants, because their mutants add one. All 27 cases pass on `e4e998f6`. To see whether the covered code changed since the sync commit, run this command.

```sh
	git diff e4e998f6 -- plugins/TlaPlugin/model/tla-plugin.use
```

When it shows a change, read the change and run `check.py`. Edit `cases.tsv` or `mutants.tsv` only for an intended change. Move the sync commit after `check.py` passes on the new commit and you confirmed that the table still describes the model.

## Shown to fail

All 27 rows pass on the committed model. Each `broken-*` row fails the invariant group it names, and `broken-r7-homes-dropped`, `broken-r10-one-command-dropped`, `broken-r2-dropped` and `broken-contradiction` turn an UNSATISFIABLE or SATISFIABLE verdict, so the rows that depend on them can fail.

For the real code, a scratch copy of the model got `insert (core, modelReader) into Uses;` in `build()`. Run with `--model`, that copy made `init` and `steps` fail with `R2_OnlyShellUsesPorts` FAILED and 1 failure. It made `broken-edge` fail, because USE refuses the same link twice, and every `broken-r7-*`, `broken-r14-*` and `broken-r10-*` row that counts failures, because each saw one more. The 11 other rows passed, because the ModelValidator builds its own states and does not run `build()`.
