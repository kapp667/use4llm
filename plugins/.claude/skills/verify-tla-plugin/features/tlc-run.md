# The TLC run of tla -check

`tla -check -tlc <tla2tools.jar> <outDir>` runs TLC on the written spec and reports its verdict. TLC runs only after the command writes a spec. The pinned jar's sha256 is `df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469`.

## Sub-features

- `tlc-not-reached` holds for a model that `Lowering` refuses, such as the self-model. `-check` then never starts TLC.
- `tlc-passes` holds for a lowered model, such as `probe-constants.use` with its constants set. TLC finds no error and the shell prints nothing.
- `tlc-runner` covers the runner's refusals and verdicts: `VACUOUS_RUN`, `TLC_JAR_MISMATCH`, `OUTPUT_MIXED`, `TLC_WARNING`, `TLC_OUTPUT_UNKNOWN`, a passing run, and an invariant violation. JUnit drives them on hand-written specs. No shell path reaches them yet.

## How to get to it (user POV)

- Add `-check -tlc <jar>` to the `tla` command.

## Driving it with drive.sh

Preconditions: doctor passes with the `tla2tools.jar` argument.

- **Stops before TLC.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/check-stops-before-tlc <evidence> <tla2tools.jar>`. `drive.sh` puts the jar path in place of `@TLC_JAR@` in `cmds`. The model is the self-model. The transcript holds the `Lowering` refusals and no TLC message. `files.txt` is empty, so the command wrote no spec and no `states` folder.
- **TLC passes.** Run the same command on `journeys/constants-check-passes`. The transcript has no error line and the exit status is 0. `files.txt` holds `ConstProbe.cfg` and `ConstProbe.tla`. Then run `scripts/reachable.sh` on the `out/` folder of that run. It prints the values of `Counter_n` in the states where the counter exists: `0,1,2,3`.

## Gotchas

- Keep `check-stops-before-tlc` on a model that `Lowering` still refuses. The self-model refuses while it uses `Set(String)`, `allInstances` and navigation.
- Without `-tlc`, `-check` on a written spec refuses with `TLC_JAR_MISMATCH`.
