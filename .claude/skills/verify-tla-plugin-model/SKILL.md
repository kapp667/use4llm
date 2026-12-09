---
name: verify-tla-plugin-model
description: Check the promise of the TLA+ plugin's self-model, TlaPlugin/model/tla-plugin.use, with the real USE shell and the real ModelValidator. The object diagram after init satisfies R1 to R6 and the run invariants, the invariants reject the edge from core to read, and no state of a stated scope has a port used by a component other than the shell. Use after any change to TlaPlugin/model/tla-plugin.use, or when asked whether the plugin's design still holds its own architecture rules.
---

# Verify the self-model of the TLA+ plugin

The plugin's design is a USE model. `components.tsv`, `arch-rules.tsv`, `port-signatures.tsv` and `RefusalCode.java` are generated from it, so a wrong rule in the model becomes a wrong rule in the build. This skill checks the model itself, over every case of a stated scope.

Paths are relative to the repository root. `<evidence>` is a new folder outside the checkout.

## The promise

- **Property.** After `Plugin::build`, USE accepts the object diagram. R1 to R6, `UniqueCode`, `UniqueMethod`, `RefusedLeavesNoSpec` and `DoneHasSpec` all hold. In every diagram of the scope below, no component other than `shell` uses a port.
- **Harm if it breaks.** A forbidden dependency passes the generated architecture tests, or a refused run leaves a spec behind. The plugin is then wrong in silence.

## Tools and why

- USE's `check` judges one state against every invariant. It is the oracle.
- The ModelValidator (`mv -validate`) searches every state inside given bounds. A SAT state counts only when USE's `check` accepts it. An UNSAT answer means that no state of the bounds exists.
- There is no TLC run. No TLA+ spec of the self-model exists before the plugin generates one, so `/statechart` has no state graph to read.

## Launch

You need a USE home of the fork's `TLA+` build (it holds `lib/use-gui.jar`), Java 21 and a JDK.

1. Build the ModelValidator jar once per ModelValidator change: `ci/build-and-test.sh --build-only <USE home> <jar dir>`. It writes `<jar dir>/ModelValidatorPlugin.jar`.
2. Ready means that step 1 exited 0. `check.py` builds its own private USE home from the two arguments and leaves the USE home you pass unchanged.

## Run

`.claude/skills/verify-tla-plugin-model/check.py <USE home> <jar dir>/ModelValidatorPlugin.jar <evidence>`

The run takes about 10 seconds. It prints one `PASS <case>` or `FAIL <case>` line per row of `cases.tsv`, then `model-check: N of N cases passed`. A run counts only when it prints that last line with N equal to the row count and exits 0. Pass `--model <file>` to check another model file, such as a scratch copy with a change under test.

## The table

`cases.tsv` holds one row per check, with the columns `case`, `model`, `cmds`, `require` and `forbid`.

- `model` is `real` (the committed model) or a mutant of `mutants.tsv`. A mutant replaces text that must occur exactly once in the model.
- `cmds` is a command file under `cmds/`.
- A row passes when USE exits 0, every `require` pattern matches a transcript line, and no `forbid` pattern matches. The common patterns `Error`, `Exception` and `N/A` always count as forbidden.
- Patterns are separated by `;;`.

| Case | Model | What it proves |
| --- | --- | --- |
| `init` | real | `check` after `init` gives 11 invariants and 0 failures, with no `N/A`. The diagram has 6 components, 38 refusals and 11 methods |
| `steps` | real | The `Run` steps reach `refused` with `files=false` and `exitCode=2`, then `done` with `files=true` and `exitCode=0`, with 0 failures |
| `sat` | real | `cmds/sat.properties` is SATISFIABLE and USE's `check` on that state prints 0 failures. The bounds are 2 to 3 components named from `shell`, `core` and `read`, 2 to 3 ports, and 2 to 3 `Uses` links |
| `unsat` | real | `cmds/unsat.properties` is UNSATISFIABLE. The bounds are the components `core`, `read` and `store` with at least one `Uses` link, so R2 holds over every state of that scope |
| `broken-edge` | `edge-core-read` | The edge from `core` to `read` makes `check` report `R2_OnlyShellUsesPorts` FAILED |
| `broken-r2-dropped` | `r2-dropped` | Without R2, `unsat.properties` becomes SATISFIABLE, so the `unsat` row depends on R2 |
| `broken-contradiction` | `contradiction` | An invariant that never holds makes `sat.properties` unsatisfiable, so the `sat` row can fail |
| `broken-step` | `step-wrong-exit` | A `writeOk` that sets exit code 2 breaks `DoneHasSpec` |

## Read a result

- A `FAIL` on a `real` row is a finding about the model or the tools. Read `<evidence>/<case>/transcript.txt` and tell the failure in the model's words: which invariant, on which objects. Do not weaken an invariant, a bound or a pattern until the row passes.
- A `sat` row that prints `INFO: SATISFIABLE` and then a failed invariant means the ModelValidator produced a state that USE rejects. That is a ModelValidator bug on this model. Open an issue and keep the row.
- A `FAIL` on a `broken-*` row means the check lost its power. If `mutants.tsv` no longer matches the model text, the runner stops and names the mutant. Fix the mutant, not the `real` rows.
- When you change the model on purpose, update `cases.tsv` in the same change. For example, change the component count of `init`.

## Scope and limits

- Verified: the 11 invariants over the diagram that `build()` makes, the `Run` step table on one run, and, inside the two bounds files, every diagram of 2 to 3 components and 2 to 3 ports.
- Not verified: the generated files (the gate's drift step), the compiled ports against `port-signatures.tsv` (`ModelConformanceTest`), TLC on the model's spec (from unit U11), R3 beyond depth 2, and whether a `mayUse` entry is a USE package (no string operation tests a prefix).
- Known ModelValidator bug, issue #262. With bounds that name more distinct strings than `String_max`, it answers UNSATISFIABLE in silence. The two bounds files name 9 strings under `String_max = 12`. Keep them under the limit when you edit them.
- The `unsat` row says that no state of this scope exists. It does not say that no state exists.

## Coverage record

| File | Covered part |
| --- | --- |
| `TlaPlugin/model/tla-plugin.use` | The classes `Plugin`, `Component`, `Port`, `Method`, `Refusal` and `Run`, the associations `Offers`, `Uses` and `Declares`, `Plugin::build`, the `Run` steps and preconditions, and the 11 invariants |

`TlaPlugin/model/generate.cmd` is not covered. The gate's drift step reads it.

Sync commit: `1aa9e0e3`. To see whether the covered code changed since then, run this command.

```sh
	git diff 1aa9e0e3 -- TlaPlugin/model/tla-plugin.use
```

When it shows a change, read the change and run `check.py`. Edit `cases.tsv` or `mutants.tsv` only for an intended change. Move the sync commit after `check.py` passes on the new commit and you confirmed that the table still describes the model.

## Shown to fail

Each check fails on its own broken variant, and all eight rows pass on the committed model. For the real code, a scratch copy of the model got `insert (core, modelReader) into Uses;` in `build()`. Run with `--model`, that copy made `init` and `steps` fail with `R2_OnlyShellUsesPorts` FAILED and 1 failure. `broken-edge` also failed, because USE refuses the same link twice. `sat`, `unsat` and the three other `broken-*` rows passed, because the ModelValidator builds its own states and does not run `build()`.
