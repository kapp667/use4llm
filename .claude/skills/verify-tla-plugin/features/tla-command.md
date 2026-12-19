# The tla command

`tla [-check] [-tlc <jar>] <outDir>` generates the TLA+ spec of the loaded model into `outDir`. Any other argument list gives one usage line, writes no file and exits 4 under `-q`. It deletes a stale `tla-verdict.json` in each folder that the line may name, so no verdict of an earlier run survives it.

## Sub-features

- `cmd-usage` gives `tla: TLA_USAGE -: usage: tla [-check] [-tlc <jar>] <outDir>` for no argument, for an unknown flag, and for `-tlc` with no jar.
- `cmd-registered` adds the command to the shell when the plugin jar is in `lib/plugins`.

## How to get to it (user POV)

- Type `tla ...` at the `use>` prompt.
- Put `tla ...` in a command file given after the model file.

## Driving it with drive.sh

Preconditions: doctor passes.

- **Usage.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/usage <evidence>`. Each of `tla`, `tla -x out` and `tla -tlc` prints `Error: tla: TLA_USAGE -: usage: tla [-check] [-tlc <jar>] <outDir>`. No `out/` folder appears, because the journey starts with no folder. The deleted verdict file, which needs a stale file in place, is judged by `verify-tla-plugin-pipeline`.

## Gotchas

- The command checks its arguments before it reads the model, so the usage line is the same with or without a model.
- Without a model file, USE exits 0 even after the usage error. Exit 2 needs `-q` and a model file.
