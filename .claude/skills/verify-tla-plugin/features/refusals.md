# Refusals before any file is written

The command reads the session, checks it, lowers the model, and stops at the first stage that refuses. Each refusal is one line `Error: tla: <CODE> <element>: <message>` in USE's error log, so a `-q` run exits 4 with the status of its outcome, or 2 when USE reports an error of its own, such as the failed `check` of a model whose constants have no values. The command writes no spec file.

## Sub-features

- `ref-no-model` prints `tla: NO_MODEL -: no model is loaded` when no model is loaded, for example after `open` of a file that fails to parse.
- `ref-constants-unset` prints `tla: CONSTANTS_UNSET ConstProbe: constants without values: N, K. Set them with the constants command, which sets none when it reports an error` when the model declares constants and the `constants` command did not run.
- `ref-lowering` prints one `tla: UNKNOWN_MODEL_ELEMENT <element>: <kind> <element> is not lowered yet` line per element. Until a later unit lowers a construct, `Lowering` refuses every element.

- `ref-process` prints a refusal that names the process shape the plugin does not lower. The codes are `AWAIT_NOT_FIRST` for an `await` that does not open its step, `PROCESS_WITHOUT_INIT` for a process operation in a model with no `init` operation, and `LATE_PROCESS_CREATION` for a step that creates an instance of a process class.

## How to get to it (user POV)

- Load a model with `open` or as the model file, then type `tla out`.

## Driving it with drive.sh

Preconditions: doctor passes.

- **No model.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/no-model-parse-error <evidence>`. USE prints its parse error `<run>/mapempty.use:line 13:19 no viable alternative at input '{'`, then `Error: tla: NO_MODEL -: no model is loaded`. No `out/` appears.
- **Constants unset.** Run `scripts/drive.sh ... journeys/constants-unset <evidence>`. The transcript has one `CONSTANTS_UNSET` line. The `-q` run exits 2, because USE's own final check of a model with unset constants is an error with no status, and `out/` holds only `tla-verdict.json`.
- **The plugin on its own model.** Run `scripts/drive.sh ... journeys/self-model-refused <evidence>`. The journey loads `plugins/TlaPlugin/model/tla-plugin.use` and runs `tla out`. The transcript has one refusal line for each element that the plugin does not lower yet: the `Set(String)` attributes `mayUse` and `effects`, the parameters of `Run::start`, and the unsupported operation or expression of each invariant. It holds 24 lines, 8 of them for the `effects` attribute and the 7 invariants of R7, R10 and R14. The run exits 0 and no `out/` appears. `drive.sh` reads the model from the repository, so a change to the model changes this journey's expectation.
- **Lowering refuses.** Run `scripts/drive.sh ... journeys/check-stops-before-tlc <evidence> <tla2tools.jar>`. After `constants N = 2, K = Set{1}`, the transcript has three `UNKNOWN_MODEL_ELEMENT` lines, for `Counter`, `N` and `K`. The `-q` run exits 2, and no `out/` appears.

- **An await in a nested block.** Run `scripts/drive.sh ... journeys/await-in-block-refused <evidence> <tla2tools.jar>`. The journey loads `u8-block.use` from `p2p/tla-plugin/handover/models/b/`, whose operation `Buf::blockwait` awaits inside a `begin ... end` block. The transcript has the single line `Error: tla: AWAIT_IN_NESTED_BLOCK Buf::blockwait: an await inside a nested begin ... end block is not supported.` The run exits 4 and the only file under `out/` is `tla-verdict.json`.

- **A process shape the spec refuses.** Run `scripts/drive.sh ... journeys/process-refused <evidence>`. The journey loads `refuse-late-await.use` from `p2p/tla-plugin/handover/models/b/`, whose process `Inc::run` has an `await` after an assignment in the same step. The transcript has the single line `Error: tla: AWAIT_NOT_FIRST Inc::run: an await that does not open its step (an await of a process must be the first statement of its step) is not supported.` The run exits 2 and no `out/` appears. `refuse-noinit.use` gives `PROCESS_WITHOUT_INIT` and `refuse-spawn.use` gives `LATE_PROCESS_CREATION` the same way.

- **A choice outside a process step.** Run `scripts/drive.sh ... journeys/choice-refused <evidence>`. The journey loads `refuse-either-outside.use` from `p2p/tla-plugin/handover/models/b/`, whose `World::setup` holds an `either`. The transcript has one `Error:` line, `Error: tla: CHOICE_OUTSIDE_PROCESS World::setup: an either outside a process step is not supported.` The run exits 2 and no `out/` appears.

- **A recursive procedure.** Run `scripts/drive.sh ... journeys/procedure-recursive-refused <evidence>`. The journey loads `refuse-recursive-procedure.use` from `p2p/tla-plugin/handover/models/b/`, whose procedure `Lock::rec` can call itself. The transcript has the single line `Error: tla: RECURSIVE_PROCEDURE Lock::rec: a recursive procedure, Lock::rec (a procedure that can call itself) is not supported.` The run exits 2 and no `out/` appears.

- **`oclIsEnabled()` outside an invariant.** Run `scripts/drive.sh ... journeys/enabled-refused <evidence>`. The journey loads `refuse-enabled-body.use` from `p2p/tla-plugin/handover/models/b/`, where the step `W::run` assigns `self.oclIsEnabled()` and three invariants read `oclIsEnabled()` of `W::run`. The transcript has four `Error:` lines: `ENABLED_OUTSIDE_INVARIANT W::run: ...`, then `ENABLED_OF_REFUSED_STEP Lock::SomeoneCanMove`, `Lock::EnP1` and `Lock::EnP2`. The run exits 2 and no `out/` appears.

## Gotchas

- A failed `open` keeps the model that was loaded before. To reach `NO_MODEL`, start USE with no model file.
- When a later unit lowers a construct, update `check-stops-before-tlc`, `self-model-refused` and this file.
- A model with no element ends in `tla: INTERNAL_ERROR core: ...` in this unit. No journey covers it.
- **A bare `pow`.** Run `scripts/drive.sh ... journeys/expr-refused <evidence>`. The journey loads `barepow.use` from `p2p/tla-plugin/handover/models/a/`, where the query `C::barePow` compares `pow` of two Integers with a Real. The transcript has one `Error:` line, `BARE_POW C::barePow: operation pow(Integer, Integer), whose result is a Real, is not supported.`, and the `-q` run exits 2. `out/` holds no file.
