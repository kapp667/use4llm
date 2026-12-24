---
name: verify-imports
description: Check two promises of USE's imports in the real USE jar. USE loads a model exactly when no file that it reaches has an error and no import path returns to a file already on it, for every import graph of up to three files and two families of five files. For the elements that come in, `check`, `constants` and operation calls give the answers of a model that declares them itself, or USE refuses the import and names what is missing or declared twice, for every form of import of 144 small libraries, two imports of one file, and one name in two files. Use after any change to ASTImportStatement, ImportContext, the import loops of ASTModel, USECompiler.compileImportedSpecification, ImportedInstances, MImportedModel, MModel.addImportedModel, MClassifierImpl.equals, MLinkSet, MObjectState or the link sets and multiplicities of MSystemState.
---

# Verify the imports of a model

## The properties

### Which models load

USE loads a model exactly when no file that it reaches through imports has an error and no import path from the model returns to a file already on that path. When USE refuses the model, three more rules hold.

- It prints the error of each broken file that it reaches, once.
- It prints no error of a file that it does not reach.
- It prints `Cycle detected` exactly when such a returning path exists.

The harm if it breaks: a model loads without the classes that its import lost, and `check` gives a verdict about a model that nobody wrote (#335). Or USE refuses a valid model and reports a cycle that does not exist.

### What an import brings in

For every element that the main model can create through an import, USE gives the answer that it gives to a model that declares the same elements itself. This holds for each invariant, multiplicity, assume and operation call. An invariant of a class that cannot have an instance does not appear. Otherwise USE refuses the import, and the message names the element that is missing or the name that two files declare.

A class can have an instance when an import of the main model or of an imported file names it, when it is a superclass of such a class, or when an operation of such a class creates it.

The harm if it breaks: `check` reports no failure for a state that breaks an invariant of the imported file (#345).

No verifier runs on the USE Java code, so the check tests the real jar with every case of a stated scope. For the first property, the Python side searches the graph. For the second, it compares two runs of the same jar, so a defect that a model without imports also has is not seen.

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

	Use `--jar J` to test another build and `--jobs N` to set how many scopes run at the same time (the default is 6, or the number of cores when it is lower). Use `--keep DIR` to keep the files of every case, about 60,000 small files, and the transcripts. The check starts one USE shell per scope and takes between 30 s and a minute on 4 cores.

It prints one line per scope, then one of these results, and exits with the matching code.

- `PASS 15334 cases (6582 load, 8752 are refused) in 31s`. Exit 0.
- `FAIL N findings over 15334 cases`. The line of each scope that fails is followed by its first five cases, with what USE did and what the check expects. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2.
- `USE did not start on scope <scope>`. Exit 2. The environment is wrong, not USE.

## What is checked

### The import graphs

File `fI.use` holds `model MI` with one class `CI`. An edge from I to J is the line `import CJ from "fJ.use"` in `fI.use`. A broken file has an attribute of the unknown type `MissingI`, so its error names the file. The main model is `f0.use`. One shell runs `open` on every graph of a scope.

| Scope | Graphs | Why it is there |
|---|---|---|
| `any3` | Every graph of 1 to 3 files, each file valid or broken, with every set of edges, self-imports included: 4,164 | All cycles and all broken files of small models |
| `dag5` | Every graph of 5 files whose edges go from a lower to a higher number, with at most one broken file: 6,144 | The main model reaches one broken file twice below a single import |
| `names5` | Every such graph of 5 valid files in which `f3.use` and `f4.use` both hold `model M3`: 1,024 | USE does not cache the second file with one model name, so it compiles that file again |

Three files are too few to reach one file twice below a single import of the main model. That is the case where USE shares one `ImportContext`.

A file that imports two models of one name has an error of its own, `Model already contains an imported model names ...`. The search counts it as a broken file, and the check requires that message exactly when the main model reaches such a file.

### The elements of an import

`elements.py` holds these scopes. The reference of a case is one file that declares the same elements and imports nothing. Both get the same commands in the shell, and the answers must be equal. The check removes from the reference the invariants of classes that cannot have an instance.

The library `Lib` has the classes `A` and `B` and the constants `K` and `L`. The 144 libraries are every combination of these relations:

- `A < B`, or not.
- An operation of `A` creates a `B`, or not.
- An association `R` from `A` to `B` with the multiplicity `1..*` at `B`, or none.
- For each class, no invariant, an invariant that reads no constant, or one that reads `K`.
- The assume `K < L`, or none.

| Scope | Cases | What varies |
|---|---|---|
| `elements` | 2,448 | Each library with each form of import: a list, a list of qualified names and a list one level down, each with every subset of the names, and `*` at one level and at two |
| `twice` | 1,440 | Each library reached by two imports, whose paths are written differently. Class `X` holds an object of one copy and class `Y` one of the other. The imports name `A` and `A`, `A` and `B`, `B` and `A`, both and both, or `*` and `*`. `X` is in the main model or in a file of its own |
| `names` | 114 | Two files declare one name: each ordered pair of an enumeration, a data type and a class, and two constants, with up to seven ways to reach the files. The class also has an association and an invariant. In 45 of the cases, two files declare two classes and an association of the same names with qualified names, for each pair of the multiplicities `0..1`, `1` and `2..*`, and links are made in both |

For a case that loads, the check compares the answers to these commands.

- `check` with each invariant kept and broken, and before and after each link. It compares the result of each invariant, each structure violation and the counts.
- The constants that came in, by the error that USE prints before they have values. A false assume and good values, by the answer of `constants`.
- Operations that set an attribute of a parameter, insert a link and create an object, and navigation in both directions.
- In `twice` and `names`, `=` and `oclIsTypeOf` between the two sides. Also `allInstances()` in `twice`, and an assignment from one side to the other in `names`.

For a case that USE must refuse, the check compares the text that names the missing end or the two files. In `elements` it is an association that the import names without both its classes, 648 cases. In `names` it is two enumerations, two data types or two constants, 20 cases.

## Read a failure

### A graph

Rerun with `--keep DIR`. The folder `DIR/<scope>/g<n>` holds the files of the graph, and `DIR/<scope>/transcript.txt` holds the answer after `open g<n>/f0.use`. Open the graph by hand with `java -jar <jar> -H=$USE_HOME -nogui -nr f0.use`.

- `the model loads: yes, expected no`: an import failed and the importing file counted no error. Look at the end of `ASTImportStatement.resolveAndImport` and at the `catch` blocks of `ASTModel.gen` and `ASTModel.genImported`.
- `a cycle is reported: yes, expected no`: a file stayed in `ImportContext.modelsBeingCompiled` after its compilation.
- `the error of f2 is printed 2 times, expected 1`: a file that failed was compiled again, so `ImportContext.modelsWithErrors` did not hold it.
- `USE answered N of M graphs, then stopped`: USE ended or did not finish in 600 s. The last graph of the transcript is the one to open by hand.

### An element

A finding names the main model, such as `elements/l18/list-A.use`, then the library, the import and up to two answers that differ. With `--keep DIR`, the file is below `DIR`, and its answers follow `open l18/list-A.use` in `DIR/elements/transcript.txt`. The reference is an earlier `open` that is followed by the same commands. It opens `l18/lib.use` in `elements`, a file `one-*.use` in `twice` and `one.use` in `names`.

- `check` gives fewer invariants than expected: a class that can have an instance is missing from `ImportedInstances`, or `MImportedModel.getClassInvariants` does not read its file.
- `check` gives more invariants than expected: a class that cannot have an instance is in that set.
- `check` gives another structure violation, or a navigation gives another set: look at `reachableAssociations` in `MSystemState` and at the cache of `MLinkSet`.
- A finding in `twice` alone: two copies of one file are not equal in one place. A finding in `names` alone: two files are taken for one.
- `prints INTERNAL ERROR` in a reference: the defect is not about imports.

Do not weaken the search or the comparison to make a finding pass. Report the case and its transcript.

## Shown to fail

`make-broken-jar.sh` builds a copy of the jar with one fault in the import code. It compiles the patched class in a scratch folder and leaves the checkout unchanged.

```sh
.claude/skills/verify-imports/make-broken-jar.sh <variant> bazel-bin/use-assembly/use_home/lib/use-gui.jar <out>/use-gui.jar
python3 -I .claude/skills/verify-imports/imports_check.py check --jar <out>/use-gui.jar
```

Each variant exits 1. The tables give the findings of each scope that has some. The last column gives the first finding of the scope in bold.

These variants break the import graphs. `twice` and `names` have no finding.

| Variant | Change | `any3` | `dag5` | `names5` | `elements` | First finding |
|---|---|---|---|---|---|---|
| `ignored` | A failed import returns with no error | **738** | 2,745 | 198 | 216 | `f0->f1, broken f1`: the model loads |
| `uncounted` | A failed import of an imported file is printed but not counted | **30** | 697 | 198 | 216 | `f0->f1, f1->f2, broken f2`: the model loads |
| `never-cleaned` | A file stays in the set of files in progress | 0 | 0 | **48** | 0 | `f0->f1, f1->f2, f1->f4, f2->f3, f2->f4`: a cycle is reported and there is none |
| `forgotten` | Files that failed are not remembered | 448 | **921** | 0 | 0 | `f0->f1, f0->f2, f1->f2, broken f2`: the error of `f2` is printed 2 times |

These variants break what an import brings in. The graph scopes have no finding.

| Variant | Change | `elements` | `twice` | `names` | First finding |
|---|---|---|---|---|---|
| `superclasses` | Superclasses do not count as classes that can have an instance | **72** | 48 | 0 | `A < B`, invariant of `B`, `import {A}`: `check` does not test `B::pos` |
| `created` | Nor do classes that an operation creates | **72** | 48 | 27 | `A creates B`, invariant of `B`, `import {A}`: `check` does not test `B::pos` |
| `second-level` | Nor do classes that an imported file imports | **536** | 48 | 14 | Invariant of `B`, `import {B}` one level down: `check` does not test `B::pos` |
| `every-class` | Every class of the file counts | **360** | 48 | 0 | Invariant of `B`, `import {A}`: `check` tests `B::pos` |
| `not-refused` | A named association without its end classes is dropped with no error | **648** | 0 | 0 | `import {R}`: the model loads |
| `link-sets` | An association that no import names has no links | **792** | 648 | 56 | `R`, `import {A}`: `check` stops with INTERNAL ERROR |
| `multiplicities` | Its multiplicities are not checked | **576** | 648 | 56 | `R`, `import {A}`: `check` does not report the missing `B` |
| `constants` | Constants stay out | **1,008** | 848 | 6 | `import *`: `constants` says that the model has none |
| `assumes` | Assumes stay out | **504** | 424 | 0 | `import *`: `constants K = 12, L = 10` is accepted |
| `equal-names` | Two elements of one name are equal, whatever their file | 0 | 0 | **108** | Two enumerations `Hue`: the model loads |
| `types` | Two files that declare one type name are not refused | 0 | 0 | **14** | Two enumerations `Hue`: the model loads |
| `link-ends` | The links of an object are looked up by the association end of one copy | 0 | **612** | 0 | `R`, two imports name `A` and `B`: the navigation from `B` to `A` is empty |

The code before the fix of #335 combines `ignored`, `never-cleaned` and `forgotten`. It gives 1,074 findings on `any3`, 2,745 on `dag5` and 216 on `names5`.

## Not covered

- USE refuses a valid model whose imports give one class the same role name twice (#346). No case has that shape, so the check passes.
- One `ImportContext` for all imports of the main model would pass this check. The shell pair `t284` of `ShellIT` fails on it, because its files define associations.
- Graphs of four files, graphs of five files with a cycle or with two or more broken files, and larger graphs.
- Faults other than an unknown type: a syntax error, a missing file, a folder and a missing element. `USECompilerTest` drives them.
- Libraries with more than two classes, association classes, qualifiers, derived ends, state machines, pre- and postconditions, signals and annotations.
- A constant that something other than an invariant reads, such as an operation or an initial value. `MImportedModelTest` reads one from each place that can hold an expression.
- More than two levels of import, an import list that mixes qualified and plain names, and one level with `*` and the other with a list.
- A constant that has the name of an attribute or role, an association end in another file, and an element that the file only imports. `USECompilerTest` drives these refusals.
- A symbolic link to a file. USE takes it for another file, as `MImportedModelTest` shows.
- Two data type values in one set (#361). The scope `names` compares values of two sides one by one.
- `!destroy` of an object (#355), a subclass of an imported class (#357), `mv -validate` (#358), and `info state`, `info model`, `constraints -flags` and `coverage` (#356).
- The snapshot generator. `MImportedModelTest` drives it.
- The text and position of the error that names the import, the exit status, and `-q`. The `import-*` journeys of `verify-use` drive them.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/parser/use/ASTImportStatement.java` | `resolveAndImport`: the cached files, the failed files, the cycle test, the error of a failed import, and `checkIsImported` |
| `use-core/src/main/java/org/tzi/use/parser/ImportContext.java` | The sets of files compiled, in progress and failed |
| `use-core/src/main/java/org/tzi/use/parser/use/ASTModel.java` | The import loops of `gen` and `genImported`, which imports share an `ImportContext`, and `genConstants`: a constant that also comes in |
| `use-core/src/main/java/org/tzi/use/parser/use/USECompiler.java` | `compileSpecification` and `compileImportedSpecification`: no model when the file has an error |
| `use-core/src/main/java/org/tzi/use/uml/mm/ImportedInstances.java` | The classes that can have an instance, and the constants that their code reads |
| `use-core/src/main/java/org/tzi/use/uml/mm/MImportedModel.java` | `getClassInvariants`, `getConstants`, `getAssumptions`, `missingEnd` and the filters of an import list |
| `use-core/src/main/java/org/tzi/use/uml/mm/MModel.java` | `addImportedModel`, `addReachableType`, `constants` and `assumptions` |
| `use-core/src/main/java/org/tzi/use/uml/mm/MClassifierImpl.java` | `equals`: the name and the file |
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystemState.java` | `reachableAssociations`, the link sets of a new state and the loop over the associations in `checkStructure` |
| `use-core/src/main/java/org/tzi/use/uml/sys/MLinkSet.java` | `CacheEntry.equals` |
| `use-core/src/main/java/org/tzi/use/uml/sys/MObjectState.java` | `slot`: an attribute of another copy of the file |

Sync commit: `08f29669`. It merges the change of refused queries (#329, #330) into the import change. In `MSystemState` it makes a navigation from a link that does not exist undefined, and gives a reason for each `N/A`. Neither changes what an import brings in. The check passed on the merged jar with the counts above. The sync commit before it was `bc683788`. The fix of #345 changed what an import promises, so the second property and its three scopes are new. In `resolveAndImport` it adds one refusal, for a named element that does not come in. In `ASTModel` it changes only the checks of constant names. The graphs hold no such element, so the first property and its search still describe the code, and their counts did not change. The sync commit before it was `259235d4`.

To see whether the covered code changed since then, run `ci/verification-sync.sh`, or `git diff 08f29669 --` followed by the files of the table.

When a file changed, read the change and confirm that the properties above still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. `MModel.java`, `MSystemState.java`, `ASTModel.java` and `USECompiler.java` also change for reasons unrelated to imports. When a diff leaves the covered parts alone, rerun the check and move the sync commit. If a change gives imports another meaning, rewrite the property and the Python side before you run the check again.
