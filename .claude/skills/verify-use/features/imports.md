# Imports

A model can import elements from another `.use` file. An import also brings in what constrains the imported elements: the invariants of superclasses and of the classes that operations create, the multiplicities of associations, and the constants and assumes that the elements read. USE refuses an import that it cannot carry out in full. When the imported file has an error, USE prints the errors of that file with its name and the position, then one error for the importing model that names the import. The exit status is 1, as for an error in the main file.

## Sub-features

- `import-error` prints the error of the imported file, then the error of the importing model, and exits with status 1. No shell command runs.
- `import-error-quiet` runs the same files with `-q`. It prints nothing and exits with status 1.
- `import-error-open` opens such a model in a shell that already holds a model. USE prints both errors, and the loaded model and its object stay.
- `import-constraints` imports the class `A` alone from a file where `A` is a subclass of `P` and `P` has an invariant. `check` tests that invariant on an object of `A`.
- `import-constraints-quiet` leaves an object that breaks this invariant and runs with `-q`. It prints nothing and exits with status 1.
- `import-type-clash` imports two files that each declare a data type `Date`, one of them with a qualified name. USE refuses the model and names the type and both models.

## How to get to it (user POV)

- Write `import Lamp from "type.use"` before the `model` line, and start USE with that model.
- Import a class, create an object of it and type `check`.
- Type `open importer.use` at the shell.
- A script reads the exit status `$?` of the run.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.
- Each `import-error` journey holds `type.use`, whose class `Lamp` has an attribute of the unknown type `Missing` on line 4.

- **Error at the start.** Run `drive.sh .claude/skills/verify-use/journeys/import-error <evidence>/import-error`. After the banner, the transcript holds ``type.use:4:8: Expected type name, found `Missing'.`` and `model.use:2:6: Could not import model at specified file path: type.use. The imported model has errors.` The status is 1, and `info model` of the command file never appears.
- **Quiet run.** Run `drive.sh .claude/skills/verify-use/journeys/import-error-quiet <evidence>/import-error-quiet`. The transcript is empty and the status is 1.
- **Open in a running shell.** Run `drive.sh .claude/skills/verify-use/journeys/import-error-open <evidence>/import-error-open`. The command `open importer.use` prints both errors, then `done`. After it, `?c.n` still gives `-> 7 : Integer`, `?Counter.allInstances()` gives `-> Set{c} : Set(Counter)` and `info model` prints `model Loaded` with one object. The status is 0.
- **Invariant of a superclass.** Run `drive.sh .claude/skills/verify-use/journeys/import-constraints <evidence>/import-constraints`. With `a.n = -5`, `check` prints ``checking invariant (1) `P::pos': FAILED.`` and `1 failure`. With `a.n = 5`, it prints `OK.` and `0 failures`. The status is 0.
- **Quiet check.** Run `drive.sh .claude/skills/verify-use/journeys/import-constraints-quiet <evidence>/import-constraints-quiet`. The script leaves `a.n = -5` and calls no `check`. The transcript is empty and the status is 1.
- **Two types of one name.** Run `drive.sh .claude/skills/verify-use/journeys/import-type-clash <evidence>/import-type-clash`. After the banner, the transcript holds ``model.use:3:6: Two models declare the type `Date': Dates and OtherDates.`` The status is 1, and no command of the command file appears.
- **Proof.** `drive.sh` prints `PASS` for the six journeys. On a jar where a failed import returns with no error, `import-error` and `import-error-quiet` fail with exit status 0, and `import-error-open` fails because `Importer` replaces the loaded model. `make-broken-jar.sh` of `verify-imports` builds two more jars. With `superclasses`, `import-constraints` prints `checked 0 invariants` and `import-constraints-quiet` exits with status 0. With `types`, the model of `import-type-clash` loads, and USE runs its commands.

## Gotchas

- The position in the second error is the name after `model`, not the `import` line. The path in the message names the import.
- USE prints `done` after `open` also when the model does not load. Read the errors, or query the loaded model.
- USE names an imported file by its absolute path. It names the main file as given on the command line, but by its absolute path after `open`. `drive.sh` drops the path of the run folder, so these journeys do not show the difference.
- An empty transcript is correct for `import-error-quiet` and `import-constraints-quiet`. The exit status is their only evidence.
- USE refuses a model that reaches two enumerations or two data types of one name from two files, also when it uses at most one of them. Rename one. A qualified name does not help (#369), but it does tell two classes of one name apart. A symbolic link counts as another file.
- USE refuses one kind of valid model as an import (#346). The imported file imports two files, and each of them gives the same class the same role name. The file loads as the main model, and USE refuses a model that imports it.
- After `!destroy`, an attribute of an imported class still holds the destroyed object (#355).
- `info state`, `info model`, `constraints -flags` without a name and `coverage` leave out imported classes and invariants (#356). Use `check` to see the invariants that came in.
- A class of the main model that extends an imported class stops USE with `NodeDoesNotExistException` (#357).
- `mv -validate` leaves out imported classes and invariants and says nothing about it (#358).
- No journey shows the limits of #346, #355, #356, #357 and #358.
- The shell pairs `t285` to `t287` and `t290` to `t299`, `USECompilerTest` and `MImportedModelTest` drive the other cases of what an import brings in or refuses: created classes, multiplicities, constants, assumes, named associations, and one name in two files.
- The shell pairs `t280` to `t284` and `USECompilerTest` drive the other cases of an import with an error, such as a cycle, a missing file one import down, a folder in place of a file, and a diamond of valid imports. The formal check `verify-imports` drives every import graph of up to three files, and every form of import of a small library.
