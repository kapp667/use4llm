# Refusals

The command reads the session, checks it, lowers the model, and writes the spec. Each refusal is one line `Error: tla: <CODE> <element>: <message>` in USE's error log. A refusal of one element removes it, and what depends on it, from the slice. The command then prints `tla: slice removed=<element>(<CODE>),...`, writes the spec of the rest, and ends with `GENERATED_PARTIAL`, or `PARTIAL_PASS` under `-check`, with status 3. A refusal of the whole run ends with status 4, and the command writes no spec file. Under `-q`, a failed `check` of a model whose constants have no values is an error of USE's own, with status 2.

## Sub-features

- `ref-no-model` prints `tla: NO_MODEL -: no model is loaded` when no model is loaded, for example after `open` of a file that fails to parse.
- `ref-constants-unset` prints `tla: CONSTANTS_UNSET ConstProbe: constants without values: N, K. Set them with the constants command first` when the model declares constants and the `constants` command did not run.
- `ref-slice` names each removed element with its refusal code, or with the removed element that it depends on.
- `ref-process` removes a process whose shape the plugin does not lower. The codes are `AWAIT_NOT_FIRST` for an `await` that does not open its step, `PROCESS_WITHOUT_INIT` for a process operation in a model with no `init` operation, and `LATE_PROCESS_CREATION` for a step that creates an instance of a process class.
- `ref-name` refuses a name of the model that no TLA+ module can declare with `NAME_RESERVED` and its element. An invariant named with a word of TLC's configuration file is refused too, because TLC would not check it.
- `ref-built-types` removes an element that compares two values with `=` when the types that can build them do not conform. USE's `=` is false for such values, and TLA+ compares contents only. The code is `UNKNOWN_OPERATION`.

## How to get to it (user POV)

- Load a model with `open` or as the model file, then type `tla out`.

## Driving it with drive.sh

Preconditions: doctor passes.

- **No model.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/no-model-parse-error <evidence>`. USE prints its parse error `<run>/mapempty.use:line 13:19 no viable alternative at input '{'`, then `Error: tla: NO_MODEL -: no model is loaded`. No spec file appears.
- **Constants unset.** Run `scripts/drive.sh ... journeys/constants-unset <evidence>`. The transcript has one `CONSTANTS_UNSET` line. The `-q` run exits 2, because USE's own final check of a model with unset constants is an error with no status, and `out/` holds only `tla-verdict.json`.
- **The plugin on its own model.** Run `scripts/drive.sh ... journeys/self-model-refused <evidence>`. The journey loads `plugins/TlaPlugin/model/tla-plugin.use` and runs `tla out`. The slice line names each element that the plugin does not lower, the run ends with `GENERATED_PARTIAL`, and `out/` holds the spec of the rest. `drive.sh` reads the model from the repository, so a change to the model changes this journey's expectation.
- **The slice reaches TLC.** Run `scripts/drive.sh ... journeys/check-stops-before-tlc <evidence> <tla2tools.jar>`. The same model under `tla -check` prints the slice line and the scope line, then `PARTIAL_PASS`, and exits 3.
- **A reserved name.** Run `scripts/drive.sh ... journeys/reserved-name-refused <evidence>`. The journey loads `reserved-name.use` from its `in/` folder, with an invariant named `WF_a`. The transcript has `Error: tla: NAME_RESERVED C::WF_a: C::WF_a has the reserved name WF_a is not supported.`, the run exits 4, and no spec file is written.

- **An invariant named with a TLC configuration word.** Run `scripts/drive.sh ... journeys/configuration-word-refused <evidence> <tla2tools.jar>`. The journey loads `configuration-word.use` from its `in/` folder, with an invariant named `CONSTRAINT` that USE's `check` fails after `bump`. The transcript has `Error: tla: NAME_RESERVED C::CONSTRAINT: C::CONSTRAINT has the reserved name CONSTRAINT is not supported.`, the run exits 4, and no spec file is written.
- **An equality that the built types make false.** Run `scripts/drive.sh ... journeys/runtime-type-refused <evidence> <tla2tools.jar>`. The journey loads `runtime-type.use` from its `in/` folder. Two attributes of one tuple type hold `Tuple{p = null, q = self.n}` and `Tuple{p = self.n, q = null}`, and USE's `check` fails `self.t = self.k`. The transcript has `tla: slice removed=C::I(UNKNOWN_OPERATION) omitted=none`, a scope line with `invariants=none`, and `Error: tla: PARTIAL_PASS the run did not cover C::I`. The run exits 3.

- **An await in a nested block.** Run `scripts/drive.sh ... journeys/await-in-block-refused <evidence> <tla2tools.jar>`. The journey loads `u8-block.use` from `p2p/tla-plugin/handover/models/b/`, whose operation `Buf::blockwait` awaits inside a `begin ... end` block. The slice line names `Buf::blockwait(AWAIT_IN_NESTED_BLOCK)`, and the run ends with `PARTIAL_PASS`, status 3.

- **A process shape the spec refuses.** Run `scripts/drive.sh ... journeys/process-refused <evidence>`. The journey loads `refuse-late-await.use` from `p2p/tla-plugin/handover/models/b/`, whose process `Inc::run` has an `await` after an assignment in the same step. The slice line names `Inc::run(AWAIT_NOT_FIRST)`, and the run ends with `GENERATED_PARTIAL`, status 3. `refuse-noinit.use` gives `PROCESS_WITHOUT_INIT` and `refuse-spawn.use` gives `LATE_PROCESS_CREATION` the same way.

- **A choice outside a process step.** Run `scripts/drive.sh ... journeys/choice-refused <evidence>`. The journey loads `refuse-either-outside.use` from `p2p/tla-plugin/handover/models/b/`, whose init operation `World::setup` holds an `either`. The transcript has `Error: tla: EMPTY_SLICE World::setup: ...` and `Error: tla: CHOICE_OUTSIDE_PROCESS World::setup: an either outside a process step is not supported.` The run exits 4 and no spec file is written.

- **A recursive procedure.** Run `scripts/drive.sh ... journeys/procedure-recursive-refused <evidence>`. The journey loads `refuse-recursive-procedure.use` from `p2p/tla-plugin/handover/models/b/`, whose procedure `Lock::rec` can call itself. The transcript has `Error: tla: RECURSIVE_PROCEDURE Lock::rec: a recursive procedure, Lock::rec (a procedure that can call itself) is not supported.` The run exits 4 and no spec file is written.

- **`oclIsEnabled()` outside an invariant.** Run `scripts/drive.sh ... journeys/enabled-refused <evidence>`. The journey loads `refuse-enabled-body.use` from `p2p/tla-plugin/handover/models/b/`, where the step `W::run` assigns `self.oclIsEnabled()` and three invariants read `oclIsEnabled()` of `W::run`. The slice line names `W::run(ENABLED_OUTSIDE_INVARIANT)` and the three invariants with `ENABLED_OF_REFUSED_STEP`, and the run ends with `GENERATED_PARTIAL`, status 3.

- **A bare `pow`.** Run `scripts/drive.sh ... journeys/expr-refused <evidence>`. The journey loads `barepow.use` from `p2p/tla-plugin/handover/models/a/`, where the query `C::barePow` compares `pow` of two Integers with a Real. The slice line names `C::barePow(BARE_POW)`, and the run ends with `GENERATED_PARTIAL`, status 3.

## Gotchas

- A failed `open` keeps the model that was loaded before. To reach `NO_MODEL`, start USE with no model file.
- When a later unit lowers a construct, update the journeys whose slice line names it, `check-stops-before-tlc`, `self-model-refused` and this file.
- A model with no element ends in `tla: INTERNAL_ERROR core: ...` in this unit. No journey covers it.
