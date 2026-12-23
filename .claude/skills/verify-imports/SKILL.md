---
name: verify-imports
description: Check that USE loads a model exactly when no file that it reaches through imports has an error and no import path returns to a file already on it, and that USE prints the error of each broken file once, by opening every import graph of up to three files, and two families of acyclic graphs of five files, in the real USE jar and comparing with a graph search in Python. Use after any change to ASTImportStatement, ImportContext, the import loops of ASTModel, or USECompiler.compileImportedSpecification.
---

# Verify the imports of a model

## The property

USE loads a model exactly when no file that it reaches through imports has an error and no import path from the model returns to a file already on that path. When USE refuses the model, three more rules hold.

- It prints the error of each broken file that it reaches, once.
- It prints no error of a file that it does not reach.
- It prints `Cycle detected` exactly when such a returning path exists.

The harm if it breaks: a model loads without the classes that its import lost, and `check` gives a verdict about a model that nobody wrote (#335). Or USE refuses a valid model and reports a cycle that does not exist.

No verifier runs on the USE Java code, so the check tests the real jar with every graph of a stated scope. The Python side only searches the graph.

## Run it

1. Build the jar from the repository root.

	```sh
	bazel build //use-assembly:use_home
	```

	The jar is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-imports/imports_check.py check
	```

	Use `--jar J` to test another build and `--jobs N` to set how many scopes run at the same time (the default is 3, or the number of cores when it is lower). Use `--keep DIR` to keep the files of every graph, about 50,000 small files, and the transcripts. The check starts one USE shell per scope and takes about a minute on 4 cores.

It prints one line per scope, then one of these results, and exits with the matching code.

- `PASS 11332 graphs (3248 load, 8084 are refused) in 55s`. Exit 0.
- `FAIL N findings over 11332 graphs`. The line of each scope that fails is followed by its first five graphs, with what USE did and what the search expects. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2.
- `USE did not start on scope <scope>`. Exit 2. The environment is wrong, not USE.

## What is checked

File `fI.use` holds `model MI` with one class `CI`. An edge from I to J is the line `import CJ from "fJ.use"` in `fI.use`. A broken file has an attribute of the unknown type `MissingI`, so its error names the file. The main model is `f0.use`. One shell runs `open` on every graph of a scope.

| Scope | Graphs | Why it is there |
|---|---|---|
| `any3` | Every graph of 1 to 3 files, each file valid or broken, with every set of edges, self-imports included: 4,164 | All cycles and all broken files of small models |
| `dag5` | Every graph of 5 files whose edges go from a lower to a higher number, with at most one broken file: 6,144 | The main model reaches one broken file twice below a single import |
| `names5` | Every such graph of 5 valid files in which `f3.use` and `f4.use` both hold `model M3`: 1,024 | USE does not cache the second file with one model name, so it compiles that file again |

Three files are too few to reach one file twice below a single import of the main model. That is the case where USE shares one `ImportContext`.

A file that imports two models of one name has an error of its own, `Model already contains an imported model names ...`. The search counts it as a broken file, and the check requires that message exactly when the main model reaches such a file.

## Read a failure

Rerun with `--keep DIR`. The folder `DIR/<scope>/g<n>` holds the files of the graph, and `DIR/<scope>/transcript.txt` holds the answer after `open g<n>/f0.use`. Open the graph by hand with `java -jar <jar> -H=$USE_HOME -nogui -nr f0.use`.

- `the model loads: yes, expected no`: an import failed and the importing file counted no error. Look at the end of `ASTImportStatement.resolveAndImport` and at the `catch` blocks of `ASTModel.gen` and `ASTModel.genImported`.
- `a cycle is reported: yes, expected no`: a file stayed in `ImportContext.modelsBeingCompiled` after its compilation.
- `the error of f2 is printed 2 times, expected 1`: a file that failed was compiled again, so `ImportContext.modelsWithErrors` did not hold it.
- `USE answered N of M graphs, then stopped`: USE ended or did not finish in 600 s. The last graph of the transcript is the one to open by hand.

Do not weaken the search to make a finding pass. Report the graph and its transcript.

## Shown to fail

`make-broken-jar.sh` builds a copy of the jar with one fault in the import code. It compiles the patched class in a scratch folder and leaves the checkout unchanged.

```sh
.claude/skills/verify-imports/make-broken-jar.sh <variant> bazel-bin/use-assembly/use_home/lib/use-gui.jar <out>/use-gui.jar
python3 -I .claude/skills/verify-imports/imports_check.py check --jar <out>/use-gui.jar
```

Each variant exits 1. The table gives the findings of each scope, and the last column gives the first finding of the scope in bold.

| Variant | Change | `any3` | `dag5` | `names5` | First finding |
|---|---|---|---|---|---|
| `ignored` | A failed import returns with no error | **738** | 2,745 | 198 | `f0->f1, broken f1`: the model loads |
| `uncounted` | A failed import of an imported file is printed but not counted | **30** | 697 | 198 | `f0->f1, f1->f2, broken f2`: the model loads |
| `never-cleaned` | A file stays in the set of files in progress | 0 | 0 | **48** | `f0->f1, f1->f2, f1->f4, f2->f3, f2->f4`: a cycle is reported and there is none |
| `forgotten` | Files that failed are not remembered | 448 | **921** | 0 | `f0->f1, f0->f2, f1->f2, broken f2`: the error of `f2` is printed 2 times |

The code before the fix of #335 combines `ignored`, `never-cleaned` and `forgotten`. It gives 1,074 findings on `any3`, 2,745 on `dag5` and 216 on `names5`.

## Not covered

- The graphs hold no association, constant, assumption or invariant, and no class has a superclass. An import can lose these elements with no message (#345), and it can refuse a valid model whose imports give one class the same role name twice (#346). This check passes in both cases.
- One `ImportContext` for all imports of the main model would pass this check. The shell pair `t284` of `ShellIT` fails on it, because its files define associations.
- Graphs of four files, graphs of five files with a cycle or with two or more broken files, and larger graphs.
- Faults other than an unknown type: a syntax error, a missing file, a folder and a missing element. `USECompilerTest` drives them.
- `import *`, an import of several elements, and qualified names.
- The text and position of the error that names the import, the exit status, and `-q`. The journeys `import-error`, `import-error-quiet` and `import-error-open` of `verify-use` drive them.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/parser/use/ASTImportStatement.java` | `resolveAndImport`: the cached files, the failed files, the cycle test and the error of a failed import |
| `use-core/src/main/java/org/tzi/use/parser/ImportContext.java` | The sets of files compiled, in progress and failed |
| `use-core/src/main/java/org/tzi/use/parser/use/ASTModel.java` | The import loops of `gen` and `genImported`, and which imports share an `ImportContext` |
| `use-core/src/main/java/org/tzi/use/parser/use/USECompiler.java` | `compileSpecification` and `compileImportedSpecification`: no model when the file has an error |

`MModel.addImportedModel`, which refuses a second model of one name, is not listed, because `MModel.java` changes for many other reasons.

Sync commit: `259235d4`. The check passed on it with the counts above.

To see whether the covered code changed since then, run this command.

```sh
git diff 259235d4 -- use-core/src/main/java/org/tzi/use/parser/ImportContext.java use-core/src/main/java/org/tzi/use/parser/use/ASTImportStatement.java use-core/src/main/java/org/tzi/use/parser/use/ASTModel.java use-core/src/main/java/org/tzi/use/parser/use/USECompiler.java
```

When it shows a change, read the change and confirm that the property above still describes it. Then run the check and see it pass. Move the sync commit forward only after both steps. `ASTModel.java` and `USECompiler.java` also change for reasons unrelated to imports. When a diff leaves the covered parts alone, rerun the check and move the sync commit. If a change gives imports another meaning, rewrite the property and the Python search before you run the check again.
