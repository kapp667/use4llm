# The TLC run of tla -check

`tla -check -tlc <tla2tools.jar> <outDir>` runs TLC on the written spec and reports its verdict. TLC runs only after the command writes a spec. The pinned jar's sha256 is `df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469`.

## Sub-features

- `tlc-not-reached` holds in this unit. `Lowering` refuses every model, so `-check` never starts TLC from the shell.
- `tlc-runner` covers the runner's refusals and verdicts: `VACUOUS_RUN`, `TLC_JAR_MISMATCH`, `OUTPUT_MIXED`, `TLC_WARNING`, `TLC_OUTPUT_UNKNOWN`, a passing run, and an invariant violation. JUnit drives them on hand-written specs. No shell path reaches them yet.

## How to get to it (user POV)

- Add `-check -tlc <jar>` to the `tla` command.

## Driving it with drive.sh

Preconditions: doctor passes with the `tla2tools.jar` argument.

- **Stops before TLC.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/check-stops-before-tlc <evidence> <tla2tools.jar>`. `drive.sh` puts the jar path in place of `@TLC_JAR@` in `cmds`. The transcript holds the `Lowering` refusals and no TLC message. `files.txt` is empty, so the command wrote no spec and no `states` folder.

## Gotchas

- When a later unit lowers a whole model, add a journey that reaches TLC. Keep this journey on a model that still refuses.
- Without `-tlc`, `-check` on a written spec refuses with `TLC_JAR_MISMATCH`.
