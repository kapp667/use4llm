# Blast radius of the fix for issue 335

Base: `TLA+` at d5bf926. Fix: `fix-335.diff`.

## What it does

`ASTImportStatement.resolveAndImport` returned when the imported file had errors. It now throws, so the importing model gets an error and `USECompiler` returns null for it. Two parts are less obvious:

- A file that finished compiling leaves the set of files in progress. Some valid models that lost an import load again.
- `ImportContext` remembers the files that failed, for all imports of one main model. Each file's errors are printed once, and a second import of it no longer reports a cycle.

## The one fact it is safe because of

`compileImportedSpecification` returns null only when the imported file itself has an error. No valid file fails because it is imported.

This is almost true, and the exceptions were searched for by running code.

- Proven for import structure. 11,332 graphs run through the real shell: every graph of up to three files, the acyclic graphs of five files with at most one broken, and those with a shared model name. USE loads exactly the models that a graph search accepts. Rerun it with `repro-335/graphs.py <USE home> <work folder> any3|dag5|names5`.
- Proven for the repository. All 963 tracked `.use` files were compiled on both builds.
- False in one case, listed as risk 1.

## Every tracked model that imports

26 `.use` files hold an import. "Status" is the result of the file as the main model.

| Model | Base | Fix | Cause when it is refused |
| --- | --- | --- | --- |
| `examples/Documentation/Imports/LibraryManagement.use`, `Meetings.use`, `MemberManagement.use`, `User.use` | loads | loads | |
| `use-core` parser tests `t29_imports.use`, `t30_imports.use`, `t36_imports.use` | loads | loads | |
| `t31_imports.use` | refused | same output | Error in the model, wanted by the test: `Could not find element for imported symbol: B in model t31_import.` |
| `t32_imports.use` | refused | refused, one more line | Error in the model, wanted by the test: a cycle with `imports/t32_import1.use` |
| `imports/t32_import1.use` | loads, status 0 | refused, status 1 | Error in the model: the other half of that cycle |
| `t33_imports.use` | refused | same output | Error in the model: ``Redefinition of `B'.`` |
| `t34_imports.use` | refused | same output | Error in the model: `Could not find element for imported symbol: C in model t34_import.` |
| `t35_imports.use` | refused | same output | Error in the model: the imported file is missing |
| `t37_imports.use` | refused | same output | Error in the model: `Model qualifier WrongModel does not match model name: t37_import` |
| `use-gui` shell tests `t125.use` to `t132.use`, `t133_imports.use` | loads | loads | |
| `imports/t128_import1.use`, `imports/t130_import1.use`, `imports/t133_import_datetime.use` | loads | loads | |

One model written inside a test imports: `StepsRefusalTest.R1_anImportedModelIsRefused` of the TLA+ plugin. The import is valid and the model must compile. It does on both builds. No Python or shell test and no command file holds a model that imports. `manual/main.md` shows import statements in examples that no tool runs.

No tracked model fails because of a defect of the import.

## All tracked models, base against fix

963 files, 882 load on the base and 881 with the fix. The whole difference of the two outputs, which are in `corpus-335-base.txt` and `corpus-335-fix.txt`:

```
< OK use-core/src/test/resources/org/tzi/use/parser/imports/t32_import1.use
> REFUSED use-core/src/test/resources/org/tzi/use/parser/imports/t32_import1.use
>   | use-core/src/test/resources/org/tzi/use/parser/imports/t32_import1.use:3:6: Could not import model at specified file path: ../t32_imports.use. The imported model has errors.
>   | use-core/src/test/resources/org/tzi/use/parser/t32_imports.use:3:6: Could not import model at specified file path: imports/t32_import1.use. The imported model has errors.
```

## Tests, journeys and baselines that name a changed model

- `USECompilerTest.testSpecification` fails until `t32_imports.fail` gains the new line between its two lines. It ran and failed for that reason only, and passes with the line added.
- `ci/oracle/expected/tests.tsv`, lines 10, 11, 90 and 91, name the two files with `ERROR` and `SKIPPED`. They stay. The oracle copies only the model's own folder, so `t32_import1.use` already fails there with `Could not import model at specified file path: ../t32_imports.use.` and status 1. Both builds give that same output in such a copy.
- The nightly model status reads every tracked `.use` file in place. `imports/t32_import1.use` changes there from a model that loads to one that does not load, in each of its tools. No expected result for it is tracked. The runner never fails on a verdict.
- No journey of `verify-use` and no formal check has a model that imports.

## Risks

1. **A valid imported file is refused after two of its own imports give one class the same role name.** Main imports `a.use`, `a.use` imports `b.use` and `c.use`, and each of these has an association that gives the class `Day` of `d.use` the role `owner`. `ASTModel.genImported` shares one `Day` object between them, so `c.use` gets `conflicts with same rolename`. `a.use` loads as the main model. Today the main model loads without the import, with that message and status 0. With the fix it is refused with the same message and status 1. The chance is low: no tracked model has this shape. The answer is a wrong refusal with a message, no longer a wrong model. Reproduced in the shell.
2. **An imported file that starts with a byte order mark is refused.** `open` accepts such a file as the main model, but the start of USE refuses it, and so does an import, on both builds. Today the import is lost. No tracked `.use` file that is imported has one, because every imported file compiles, apart from the cycle above.
3. **A script that opened such a model under `-q` now exits with 2, not 0.** This is the purpose of the fix. The shell keeps the model that was loaded before, as for any `open` that fails.

## Cleared

- `open` and `reopen` in the shell use the same compiler call. After a refused `open`, the earlier model and its objects are still there. Run.
- `constraints -load`, test suites and `reload extensions` compile no import. `constraints -load` gives the same output on both builds. Run for `constraints -load`, read for the two others.
- The Swing window sets the session to no system when the compiler returns null, `gui/main/MainWindow.java` from line 1168, as for a main file with an error. The JavaFX window does the same from line 1820. Read, not run.
- `MainSwing` and `JavaFXAppLauncher` exit with 1 when the compiler returns null. Run for the first, read for the second.
- The plugins and the prototype translator call the forms of `compileSpecification` without a URI. A model that imports stops there with a `NullPointerException` in `ASTModel.gen`, on both builds. A probe called that form on both. No plugin depends on the lenient result.
- `ImportContext` is used only by `ASTModel` and `ASTImportStatement`, so the changed constructor has no other caller.
- Time and output stay bounded. Nine files that all import each other give 72 lines in 0.6 s, against 456 lines on the base. 14 levels of two imports over one broken file give 57 lines.

## Before the merge

`bazel test //use-core:unit //use-gui:it_ShellIT`, then the shell pairs `t280` to `t284` of `repro-335/shell`. `t282` fails on a fix that only throws, and `t284` fails on a fix that shares one `ImportContext`.

Measured on a copy with the fix:

- `//use-core:unit //use-gui:it_ShellIT`: 53 of 54 targets pass with the diff alone. `USECompilerTest` fails on `t32_imports`. With the line added to `t32_imports.fail`, all 54 pass.
- `//plugins/TlaPlugin:it`: 55 of 57 targets pass. `it_ProcedureRefusalsTest` and `it_UnboundVariableTest` timed out on a machine with a load of about 25 on 4 cores. Each passes when it runs alone, in 18 s and 153 s.
- `//use-gui:it_ShellIT` with the pairs `t280` to `t284` added: 290 tests, all pass.
