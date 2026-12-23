# The tla command

`tla [-check] [-tlc <jar>] [-timeout <seconds>] [-expect <file>] <outDir>` generates the TLA+ spec of the loaded model into `outDir`. Any other argument list gives one usage line that quotes the word it could not read or says what is missing, writes no file and exits 4 under `-q`. It deletes a stale `tla-verdict.json` in each folder that the line may name, so no verdict of an earlier run survives it.

## Sub-features

- `cmd-usage` gives `tla: TLA_USAGE <reason>: usage: tla [-check] [-tlc <jar>] [-timeout <seconds>] [-expect <file>] <outDir>`. The reason is `no output folder` for no argument, `unknown option -x` for the unknown option `-x`, and `-tlc without a value` for `-tlc` with no jar.
- `cmd-internal-error` ends a run where a component throws with `tla: INTERNAL_ERROR <stage>: <throwable>`, exit 2 under `-q`, `tla-verdict.json` with `internal_error` and the throwable in `message`, and no spec file.
- `cmd-registered` adds the command to the shell when the plugin jar is in `lib/plugins`.

## How to get to it (user POV)

- Type `tla ...` at the `use>` prompt.
- Put `tla ...` in a command file given after the model file.

## Driving it with drive.sh

Preconditions: doctor passes.

- **Usage.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/usage <evidence>`. Each of `tla`, `tla -x out` and `tla -tlc` prints one line `Error: tla: TLA_USAGE <reason>: usage: tla [-check] [-tlc <jar>] [-timeout <seconds>] [-expect <file>] <outDir>`. The reasons are `no output folder`, `unknown option -x` and `-tlc without a value`, in this order. No `out/` folder appears, because the journey starts with no folder. The deleted verdict file, which needs a stale file in place, and the same line in a `-q` run, are judged by `verify-tla-plugin-pipeline`.

- **Internal error.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/internal-error <evidence>`. The invariant of the model is a sum of 1501 literals, and `jvm-flags` sets `-Xss1m`, so lowering it overflows the stack. The run prints `Error: tla: INTERNAL_ERROR read: java.lang.StackOverflowError`, deletes the `out/Deep.tla` of an earlier run and leaves `out/tla-verdict.json` alone. The other two inputs, a small heap and a missing temporary folder, are judged by `verify-tla-plugin-pipeline`.

## Gotchas

- USE compiles the model in the same stack before `tla` runs. A smaller `-Xss` in `internal-error` makes the load itself overflow in some runs, which exits 1.
- The command checks its arguments before it reads the model, so the usage line is the same with or without a model.
- Without a model file, USE exits 0 even after the usage error. Exit 4 needs `-q` and a model file.
