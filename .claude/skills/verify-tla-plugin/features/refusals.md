# Refusals before any file is written

The command reads the session, checks it, lowers the model, and stops at the first stage that refuses. Each refusal is one line `Error: tla: <CODE> <element>: <message>` in USE's error log, so a `-q` run exits 2. The command writes no spec file.

## Sub-features

- `ref-no-model` prints `tla: NO_MODEL -: no model is loaded` when no model is loaded, for example after `open` of a file that fails to parse.
- `ref-constants-unset` prints `tla: CONSTANTS_UNSET ConstProbe: constants without values: N, K. Set them with the constants command first` when the model declares constants and the `constants` command did not run.
- `ref-lowering` prints one `tla: UNKNOWN_MODEL_ELEMENT <element>: <kind> <element> is not lowered yet` line per element. Until a later unit lowers a construct, `Lowering` refuses every element.

## How to get to it (user POV)

- Load a model with `open` or as the model file, then type `tla out`.

## Driving it with drive.sh

Preconditions: doctor passes.

- **No model.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/no-model-parse-error <evidence>`. USE prints its parse error `<run>/mapempty.use:line 13:19 no viable alternative at input '{'`, then `Error: tla: NO_MODEL -: no model is loaded`. No `out/` appears.
- **Constants unset.** Run `scripts/drive.sh ... journeys/constants-unset <evidence>`. The transcript has one `CONSTANTS_UNSET` line. The `-q` run exits 2, and no `out/` appears.
- **The plugin on its own model.** Run `scripts/drive.sh ... journeys/self-model-refused <evidence>`. The journey loads `plugins/TlaPlugin/model/tla-plugin.use` and runs `tla out`. The transcript has one refusal line for each element that the plugin does not lower yet: the `Set(String)` attributes `mayUse` and `effects`, the parameters of `Run::start`, and the unsupported operation or expression of each invariant. It holds 24 lines, 8 of them for the `effects` attribute and the 7 invariants of R7, R10 and R14. The run exits 0 and no `out/` appears. `drive.sh` reads the model from the repository, so a change to the model changes this journey's expectation.
- **Lowering refuses.** Run `scripts/drive.sh ... journeys/check-stops-before-tlc <evidence> <tla2tools.jar>`. After `constants N = 2, K = Set{1}`, the transcript has three `UNKNOWN_MODEL_ELEMENT` lines, for `Counter`, `N` and `K`. The `-q` run exits 2, and no `out/` appears.

## Gotchas

- A failed `open` keeps the model that was loaded before. To reach `NO_MODEL`, start USE with no model file.
- When a later unit lowers a construct, update `check-stops-before-tlc`, `self-model-refused` and this file.
- A model with no element ends in `tla: INTERNAL_ERROR core: ...` in this unit. No journey covers it.
