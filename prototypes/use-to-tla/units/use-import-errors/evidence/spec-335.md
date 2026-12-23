# Spec 335: a model whose import has a compile error does not load

Goal: every tool of this fork is never wrong in silence. It gives the right answer, or it refuses with an explicit message.

## Decision

- Chosen: a model whose import has a compile error does not load. USE prints the errors of the imported file with that file and the position. Then the importing model gets an error of its own that names the import. The exit status is the one of a compile error in the main file, with `-q` too.
- Rejected: load the model without the imported elements and warn. A script does not read warnings, and each later verdict is about another model.

Paths below are relative to the folder `repro-335/` next to this file, or to the repository.

## 1. Behavior today

`issue/type.use` has an error, and `issue/importer.use` imports `Lamp` from it:

```
import Lamp from "type.use"
model Importer
class Z
end
```

`use -nogui -nr importer.use script.cmd`, with `info model` and `exit` in the script, measured on `TLA+` at d5bf926:

```
<dir>/type.use:4:8: Expected type name, found `Missing'.
script.cmd> info model
model Importer
...
script.cmd> exit
```

The exit status is 0. With `-q` USE prints nothing and the exit status is 0. `type.use` alone exits with status 1.

Measured for each kind of fault. "Loads" means that the main model loads without the elements and the status is 0.

| Fault | Today | Required |
| --- | --- | --- |
| Semantic or syntax error in the imported file | loads | refused |
| The same, with `import *` | loads | refused |
| The same, two or more levels down | loads | refused |
| A missing file, imported by the main model | refused | unchanged |
| A missing file, imported by an imported file | loads | refused |
| The import path is a folder | loads, prints only `Is a directory` | refused |
| A cycle of two or three files | loads | refused |
| The main model imports itself | refused | unchanged |
| An imported file imports itself | loads | refused |
| An element that does not exist, imported by the main model | refused | unchanged |
| An element that does not exist, imported by an imported file | loads | refused |

Two more faults of today:

- Two imports that reach the same broken file print its errors twice. When both imports are in files below one import of the main model, the second one instead prints `Cycle detected in model imports for model ...`, although there is no cycle.
- A valid model loses its import. `shell/t282.use` imports a file that reaches two files whose model name is the same, one of them twice. USE prints a cycle that does not exist and drops the import. Once a failed import refuses the model, this valid model would be refused, so the fix has to cover it.

## 2. Behavior required

The new error line, called IMPORT(position, path) below, is exactly:

```
<importing file>:<line>:<column>: Could not import model at specified file path: <path>. The imported model has errors.
```

- `<importing file>` is the name that USE already prints for that file: the name of the main model as given, or the absolute path of an imported file.
- `<line>:<column>` is the position of the importing model's name after `model`. The error of a missing file has the same position today.
- `<path>` is the text between the quotes in the import statement, unchanged.

Order of the lines: for each import, in the order of the file, first every error of the imported file, then IMPORT for that import. The importing model's own errors follow. USE keeps checking the rest of the importing model, so `Expected type name, found ...` lines about the lost elements still appear.

Exit status: 1 when the model is the one that USE starts with, with and without `-q`, and with `-c` or `-cp`. With `-q` USE prints nothing, as it does today for an error in the main file.

In the claims, `<dir>` is the folder of the main model. Each model that is not shown is `model <M>`, one class and `end`.

Refused:

1. `importer.use` of section 1 prints two lines and exits with 1. No shell command runs.
   ```
   <dir>/type.use:4:8: Expected type name, found `Missing'.
   importer.use:2:6: Could not import model at specified file path: type.use. The imported model has errors.
   ```
2. The same command with `-q` prints nothing and exits with 1.
3. `import * from "type.use"` gives the same two lines and status 1.
4. A syntax error (`lit Boolean` on line 4 of the imported file) prints `<dir>/type.use:line 4:6 missing : at 'Boolean'`, then IMPORT. Status 1.
5. Main imports `b.use`, which imports the broken `type.use`: the error of `type.use`, then IMPORT(`<dir>/b.use:2:6`, `type.use`), then IMPORT(`main.use:2:6`, `b.use`). Status 1.
6. Main has `import B from "b.use"` and `import C from "c.use"`, and both files import the broken `type.use`. The error of `type.use` appears once. The lines are: that error, IMPORT(`<dir>/b.use:2:6`, `type.use`), IMPORT(`main.use:3:6`, `b.use`), IMPORT(`<dir>/c.use:2:6`, `type.use`), IMPORT(`main.use:3:6`, `c.use`). Status 1.
7. The same two imports in a file `a.use` that main imports: the same lines with `<dir>/a.use:3:6` for `main.use:3:6`, then IMPORT(`main.use:2:6`, `a.use`). No line contains `Cycle detected`. Status 1.
8. Main has the same `import Lamp from "type.use"` twice: the error of `type.use` once, then IMPORT twice. Status 1.
9. A missing file one level down: `<dir>/b.use:2:6: Could not import model at specified file path: no.use.`, then IMPORT(`main.use:2:6`, `b.use`). Status 1.
10. An import path that is a folder named `dir.use`: `Is a directory`, then IMPORT(`main.use:2:6`, `dir.use`). Status 1.
11. `shell/t280.use`, a cycle of two files. Status 1.
    ```
    Cycle detected in model imports for model t280_import.
    t280.use:3:6: Could not import model at specified file path: imports/t280_import.use. The imported model has errors.
    ```
12. A cycle of three files, main to `b.use` to `c.use` to main: `Cycle detected in model imports for model <model of c.use>.`, IMPORT(`<dir>/b.use:2:6`, `c.use`), IMPORT(`main.use:2:6`, `b.use`). Status 1.
13. `shell/t281.use`, an element that does not exist, one level down. Status 1.
    ```
    Could not find element for imported symbol: Missing in model t281_import2.
    t281.use:3:6: Could not import model at specified file path: imports/t281_import1.use. The imported model has errors.
    ```
14. `open` of a model with a broken import, in a shell that already holds a model: both error lines (the main file appears with its absolute path), then `done`. The model and the objects that were loaded stay: a query on an object created before gives the same answer. The status is then 0 without `-q` and 2 with `-q`, as for `open` of a main file with an error.

Unchanged:

15. `shell/t283.use`, a diamond of working imports. Values that come through both sides are equal when they hold the same data. Expected transcript: `shell/t283.in`.
16. `shell/t284.use`: two imported files each define an association that gives the shared class the role name `owner`. The model loads, as today. Expected transcript: `shell/t284.in`.
17. An imported file that gives only a warning does not refuse the model. The imported class has `s : Set(Integer)` and `inv odd: self.s->includes('x')`. USE prints the warning and the status is 0.
18. A missing file or a missing element that the main model names itself prints the same single line as today, and the status is 1.
19. Every example under `use-core/src/main/resources/examples/Documentation/Imports` loads with status 0 and no message.

Corrected:

20. `shell/t282.use`, a valid model that today loses its import, loads with class `A`. Expected transcript: `shell/t282.in`. The output holds no `Cycle detected`.
21. Nine files that all import each other are refused with status 1 in a few seconds and fewer than 300 lines.

## 3. Root cause

`ASTImportStatement.resolveAndImport` (`use-core/src/main/java/org/tzi/use/parser/use/ASTImportStatement.java`, line 94) returns when `USECompiler.compileImportedSpecification` gives null. The errors of the imported file are counted in the `Context` of that file only, a new object made at `USECompiler.java` in `compileImportedSpecification`. The importing file's `Context` counts no error, so `USECompiler.compileSpecification` keeps its model. The method's own Javadoc promises an `MInvalidModelException` "If the imported model is invalid or cannot be compiled". Proof: with that exception thrown in place of the `return`, and no other change, every refused row of the table in section 1 is refused.

Two faults next to it, in the same method:

- Line 99 removes `resolvedIdentifier.toString()`, a path, from the set of files in progress. Line 87 stored `toUri().toString()`. Nothing is ever removed. A finished file is normally found in the cache of `ImportContext` first. The cache is a `HashSet<MModel>`, and model elements are equal when their names are equal, so a second file with the same model name is never cached. Its second import then meets its own entry in the set and reports a cycle.
- A file that failed is not cached, so a later import in the same `ImportContext` reports a cycle. `ASTModel.gen` makes one `ImportContext` for each import of the main model, so an import of another branch compiles the file again and prints the errors again.

## 4. Smallest fix

Three files: `ASTImportStatement.java`, `ImportContext.java`, `ASTModel.java`.

- `resolveAndImport` throws `MInvalidModelException` with the text of section 2 when the imported file gives no model. `ASTModel.gen` and `genImported` already catch it and report it at the model name.
- It removes the URI, the value that was stored, from the set of files in progress as soon as the compilation returns, whether it worked or not.
- `ImportContext` remembers the files that failed. A second import of one throws the same exception and does not compile the file again. `ASTModel.gen` creates that set once and gives it to the `ImportContext` of each import.

Three choices, each measured:

- The set of failed files is needed. Without it, nine files that import each other give 876,808 lines in 44 s, and a broken file under 14 levels of two imports gives 65,534 lines. With it they give 72 and 57 lines in less than 1 s.
- One `ImportContext` for all imports of the main model would be shorter, but it refuses `t284.use`, a valid model. An association in one imported file adds its role to the shared class object, and the second file then conflicts with it.
- The new line has the position of the model name, not of the import. The syntax tree keeps no position for an import, and adding one changes the grammar. The path in the message names the import.

Tests to copy:

- `USECompilerTest` compares messages with a `.fail` file. `t32_imports.fail` changes: the line `t32_imports.use:3:6: Could not import model at specified file path: imports/t32_import1.use. The imported model has errors.` goes between its two lines. No other expectation of the repository changes.
- An error in an imported file starts with an absolute path, and neither the `.fail` files nor the shell pairs replace paths. For claims 1, 3 to 10 and 12, add methods to `USECompilerTest` that write the files to a temporary folder, compile with the URI form of `compileSpecification` and replace the folder's name in the messages.
- Shell pairs `t280` to `t284`, under `use-gui/src/it/resources/testfiles/shell`, with the imported files in `imports/`. The files are in `shell/`. A pair whose model does not load holds only `*` lines, as `t073.in` does.
- Claims 1, 2 and 14 need the exit status, so they go in journeys of the `verify-use` skill, named `import-error` and `import-error-quiet`. `drive.sh` copies only `model.use` and `commands.cmd` today. It must also copy the journey's other `.use` files and replace the run folder's path in the transcript.
- `manual/main.md`, section "Rules and Restrictions" of the imports, gains one rule: a model whose import has an error does not load.

## Formal check

Promise: USE loads a model exactly when no file that it reaches through imports has an error and no import path from it returns to a file already on that path. When it refuses, it prints the error of each broken file that it reaches once, prints no error of a file that it does not reach, and says `Cycle detected` exactly when such a returning path exists.

Scope: every import graph of one to three files, with each file valid or broken and every set of edges, an edge from a file to itself included. That is 4,164 graphs. One shell runs them all with `open`, and the check compares each answer with a search of the graph in Python. A prototype took 21 s and found 303 graphs that load.

Three files cannot reach one file twice below a single import of the main model, where `ImportContext` is shared. Two extra scopes cover it:

- Every acyclic graph of five files with at most one broken file, 6,144 graphs, 32 s.
- Every acyclic graph of five valid files where two files hold a model of the same name, 1,024 graphs, 5 s. A file that imports both is refused with `Model already contains an imported model names`, so that case counts as an error.

Broken variants that must fail, each measured on the prototype:

| Variant | Scope that catches it | Finding |
| --- | --- | --- |
| `return` in place of the exception, the code of today | three files | 1,074 graphs, first a main model that imports one broken file |
| The failed import of an imported file is printed but not counted | three files | 30 graphs, first a chain of three files with the last one broken |
| The set of files in progress is never cleaned | five files, one name twice | 48 graphs, a cycle is reported and there is none |
| Failed files are not remembered | five files, one broken | 921 graphs, an error is printed more than once |

One `ImportContext` for all imports passes the three-file scope, because the graphs hold no association. The pair `t284` catches it.

## 5. Found, not fixed

- An imported file that reaches one class through two files, each giving that class the same role name, is refused: `Association end ... conflicts with same rolename`. The same file loads when it is the main model. The class object is shared below the first import, and the association of one file changes it for the other. Today the main model loses the import, and with the fix it is refused with that message.
- A model with a class that comes through two imports, `b.day.n = c.day.n`, stops with INTERNAL ERROR `Attribute ... does not exist in object`. Each import of the main model compiles its own copy of the class.
- `import {B, R} from ...` loses the association or association class `R` without a message when `R` also ends at a class that is not imported.
- The constants and assumptions of an imported file are lost without a message. An imported invariant that reads one is `N/A`, and `check` reports 0 failures.
- An invariant of a superclass that the import does not name is not checked on an imported subclass.
- The forms of `USECompiler.compileSpecification` that take no URI stop with a `NullPointerException` on a model that imports. Their callers are `open` in the JavaFX window, the Filmstrip, ObjectToClass and OCLComplexity plugins, and the prototype translator.
- `Cycle detected ...`, `Could not find element ...`, `Is a directory` and one kind of warning name no file and no position.
- `open` accepts a main file that starts with a byte order mark. The start of USE and an import refuse it. With the fix that import refuses the model.
- With `-q` USE prints no compile error at all, for the main file either. Only the status tells.
- `reopen` in a script opens the script again and never ends.
