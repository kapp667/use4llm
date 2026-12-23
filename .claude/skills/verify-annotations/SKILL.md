---
name: verify-annotations
description: Check that USE loses no annotation in silence. A model that repeats an annotation name on one element, or a key in one annotation, is refused with one error at the position of each repeat, and any other model holds exactly the annotations that were written. The check runs every list of up to three names and up to three keys at each of the 27 places of the grammar through the real USE jar in one batch and compares with a Python model of the rule. Use after any change to the annotation rules of USEBase.gpart, ASTAnnotation, ASTAnnotatable, a call of genAnnotations, MModelElementImpl.addAnnotation, or to how info model prints annotations.
---

# Verify that no annotation is lost

## The property

USE accepts a model exactly when no element repeats an annotation name and no annotation repeats a key. When it refuses, it prints one error for each repeat, at the position of the repeated identifier. When it accepts, the model holds exactly the annotations that were written.

The harm if it breaks: a setting that the modeller wrote disappears without a message. Before the fix, `@tla() @tla(property="eventually")` kept only `@tla()`, and `tla -check` passed without checking the property.

No verifier runs on the USE Java code, so the check tests the real jar with generated models. The Python side only applies the rule to the list of names or keys.

## Run it

1. Build the jar from the repository root.

	```sh
	bazel build //use-assembly:use_home
	```

	The jar is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`.

2. Set `USE_HOME` to a folder with `etc/use.properties`: a USE 7.5.0 release, or `bazel-bin/use-assembly/use_home`. You can also pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-annotations/annotations_check.py check
	```

	Use `--jar J` to test another build and `--keep DIR` to keep the models, the command file and the transcript. The check starts one JVM and takes about 5 seconds.

It prints one of these results and exits with the matching code.

- `PASS 810 models (27 places, up to 3 names of A/a and up to 3 keys of k/K; 270 accepted, 540 refused; annotations read back at 22 places) in one USE run of 1031 commands, 3s`. Exit 0.
- `FAIL N findings ...`, then one line per model that names the place, the list and what USE did. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2.
- `USE did not start` or `cannot read the transcript`. Exit 2. The environment or the shell's echo is wrong, not the annotations.

## What is checked

The model `Kinds` in the script has the 27 places where the grammar accepts an annotation: the model, an enumeration, a data type with its operation and invariant, a signal with its attribute and invariant, a class with its attribute, operations and invariant, an association class with its ends, attribute, operation and invariant, an association with its ends, an invariant in a `context`, and preconditions and postconditions under an operation and in a `context`.

Each case fills one place and leaves the others empty. The scope at each place is:

- Every list of 0 to 3 annotations named `A` or `a`. Each has a key `v` whose value is its position in the list. That is 15 lists.
- One annotation `@A` with every list of 0 to 3 keys named `k` or `K`, each with its position as the value. That is 15 lists.

`A` and `a` are two names, and `k` and `K` are two keys, because USE compares them with case. The values show which copy USE kept. The third annotation stands on its own line, so the errors differ in line and in column.

One shell reads the 810 models with `open`. The check compares the whole output of each `open` with the rule: the errors in the order of the text, then no `Model Kinds (...)` line for a refused model. For an accepted model it also reads `info model`. The annotations of the case must stand just before the element of the place, and no other element may have one.

## Read a failure

Rerun with `--keep DIR`. The models are `DIR/c0000.use` to `DIR/c0809.use`, in the order of `DIR/cmds.cmd`, and `DIR/transcript.txt` holds the output. The first word of a finding names the broken part.

- `accept`: USE loaded a model that repeats a name or a key. A copy is lost in silence. Read `annotationSet`, `annotation` and `annotationValue` in `USEBase.gpart`.
- `refuse`: USE printed an error for a model with no repeat, or did not load it.
- `errors`: USE refused the model, but an error is missing, extra, out of order or at another position.
- `held`: `info model` does not print the annotations that were written, or prints them at another element. The usual cause is a syntax class whose `gen` method does not call `genAnnotations`.

A finding at every place comes from the parser. A finding at one place comes from the class that builds that element.

`info model has no line` in a `held` finding means that the printed form of the element changed. Update `PLACES` in the script only after you read the transcript. Do not weaken the rule to make a finding pass.

## Shown to fail

`make-broken-jar.sh` builds a copy of the jar with one broken class. It compiles the class in a scratch folder and leaves the checkout unchanged. The variant `neighbour` patches the generated parser, so it needs the second target of this build.

```sh
bazel build //use-assembly:use_home //use-core:antlr3_USE
.claude/skills/verify-annotations/make-broken-jar.sh neighbour bazel-bin/use-assembly/use_home/lib/use-gui.jar <out>/use-gui.jar
python3 -I .claude/skills/verify-annotations/annotations_check.py check --jar <out>/use-gui.jar
```

- `neighbour`: the parser compares a name only with the annotation just before it. `FAIL 54 findings over 810 models`, the first being `accept: model: @A(v="1") @a(v="2") @A(v="3") is loaded, the rule refuses it`. The lists `A a A` and `a A a` fail at each of the 27 places, and no other list fails. Exit 1.
- `assocclass`: `ASTAssociationClass` does not call `genAnnotations`. `FAIL 9 findings over 810 models`, the first being ``held: assocclass: @A(v="1"), `info model` prints [] at the element``. The 9 accepted lists with an annotation fail at the place `assocclass`, and no other place fails. Exit 1.

The unbroken jar prints PASS and exits 0.

## Not covered

- What the model holds for data types, their operations, signals, and the attributes and invariants of a signal. `info model` prints none of them, so at these five places the check covers only accept or refuse and the errors. `USECompilerTest` reads the annotations of the first four through the model API.
- The invariant of a signal. USE drops it with its annotation and prints no message.
- An imported file. A repeat there is an error of the imported file, so the importing model does not load. `verify-imports` covers that rule for other errors.
- `constraints -load`, which `//use-gui:it_ShellIT` drives, and a repeat in the model given on the command line, which the `annotation-repeated` journeys of `verify-use` drive. Those journeys also cover the exit status and the model that stays loaded after a refusal.
- Repeats at two places of one model, lists of more than three, and a list that repeats both a name and a key. `USECompilerTest` compiles one model with a repeat at all 27 places.
- The order in which `info model` prints annotations and keys. It is not the order of the text, and the check ignores it.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/resources/grammars/base/USEBase.gpart` | rules `annotationSet`, `annotation`, `annotationValues` and `annotationValue`, and each rule that reads an `annotationSet` |
| `use-core/src/main/java/org/tzi/use/parser/base/BaseParser.java` | `reportSemanticError`: the position in the error |
| `use-core/src/main/java/org/tzi/use/parser/use/ASTAnnotation.java` | `gen`: the keys and values of one annotation |
| `use-core/src/main/java/org/tzi/use/parser/use/ASTAnnotatable.java` | `genAnnotations`: every annotation of an element reaches the model |
| `use-core/src/main/java/org/tzi/use/parser/use/ASTAssociationClass.java` | the call of `genAnnotations` in `genEmptyAssocClass` |
| `use-core/src/main/java/org/tzi/use/uml/mm/MModelElementImpl.java` | `addAnnotation` and `getAllAnnotations` |

The other syntax classes that call `genAnnotations`, and `MMPrintVisitor`, are not in the table, because they often change for other reasons. `//plugins/use-skill-checks:it_UseSkillChecksIT` runs this check on every change to the jar, so a lost call there still fails it.

Sync commit: `c471b522`. The check passed on the jar of this commit, and both broken variants failed on it.

To see whether the covered code changed since then, run this command.

```sh
git diff c471b522 -- use-core/src/main/resources/grammars/base/USEBase.gpart use-core/src/main/java/org/tzi/use/parser/base/BaseParser.java use-core/src/main/java/org/tzi/use/parser/use/ASTAnnotation.java use-core/src/main/java/org/tzi/use/parser/use/ASTAnnotatable.java use-core/src/main/java/org/tzi/use/parser/use/ASTAssociationClass.java use-core/src/main/java/org/tzi/use/uml/mm/MModelElementImpl.java
```

When it shows a change, read the change and confirm that the rule above still describes it. If the grammar accepts an annotation at a new place, add the place to `MODEL` and `PLACES` in the script. Then run the check and see it pass. Move the sync commit forward only after both steps. `USEBase.gpart` also changes for reasons unrelated to annotations. When a diff leaves the annotation rules alone and adds no place, rerun the check and move the sync commit. If a change gives a repeated annotation another meaning, rewrite the rule in the script before you run the check again.
