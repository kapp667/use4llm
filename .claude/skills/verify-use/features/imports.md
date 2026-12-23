# Import with an error

A model can import elements from another `.use` file. When the imported file has an error, the importing model does not load. USE prints the errors of the imported file with that file and the position, then one error for the importing model that names the import. The exit status is 1, as for an error in the main file.

## Sub-features

- `import-error` prints the error of the imported file, then the error of the importing model, and exits with status 1. No shell command runs.
- `import-error-quiet` runs the same files with `-q`. It prints nothing and exits with status 1.
- `import-error-open` opens such a model in a shell that already holds a model. USE prints both errors, and the loaded model and its object stay.

## How to get to it (user POV)

- Write `import Lamp from "type.use"` before the `model` line, and start USE with that model.
- Type `open importer.use` at the shell.
- A script reads the exit status `$?` of the run.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.
- Each journey holds `type.use`, whose class `Lamp` has an attribute of the unknown type `Missing` on line 4.

- **Error at the start.** Run `drive.sh .claude/skills/verify-use/journeys/import-error <evidence>/import-error`. After the banner, the transcript holds ``type.use:4:8: Expected type name, found `Missing'.`` and `model.use:2:6: Could not import model at specified file path: type.use. The imported model has errors.` The status is 1, and `info model` of the command file never appears.
- **Quiet run.** Run `drive.sh .claude/skills/verify-use/journeys/import-error-quiet <evidence>/import-error-quiet`. The transcript is empty and the status is 1.
- **Open in a running shell.** Run `drive.sh .claude/skills/verify-use/journeys/import-error-open <evidence>/import-error-open`. The command `open importer.use` prints both errors, then `done`. After it, `?c.n` still gives `-> 7 : Integer`, `?Counter.allInstances()` gives `-> Set{c} : Set(Counter)` and `info model` prints `model Loaded` with one object. The status is 0.
- **Proof.** `drive.sh` prints `PASS` for the three journeys. On a jar where a failed import returns with no error, `import-error` and `import-error-quiet` fail with exit status 0, and `import-error-open` fails because `Importer` replaces the loaded model.

## Gotchas

- The position in the second error is the name after `model`, not the `import` line. The path in the message names the import.
- USE prints `done` after `open` also when the model does not load. Read the errors, or query the loaded model.
- USE names an imported file by its absolute path. It names the main file as given on the command line, but by its absolute path after `open`. `drive.sh` drops the path of the run folder, so these journeys do not show the difference.
- An empty transcript is correct for `import-error-quiet`. The exit status is its only evidence.
- An import that compiles can still lose parts of the imported file with no message (#345). An invariant of a superclass that the import does not name is not checked. Constants and assumptions are lost, and an invariant that reads a lost constant is `N/A`. An association that is imported by name is lost when it also ends at a class that the import does not name. No journey shows these losses.
- USE refuses one kind of valid model as an import (#346). The imported file imports two files, and each of them gives the same class the same role name. The file loads as the main model, and USE refuses a model that imports it.
- The shell pairs `t280` to `t284` and `USECompilerTest` drive the other cases, such as a cycle, a missing file one import down, a folder in place of a file, and a diamond of valid imports. The formal check `verify-imports` drives every import graph of up to three files.
