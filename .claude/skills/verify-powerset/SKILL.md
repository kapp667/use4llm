---
name: verify-powerset
description: Check that the OCL operation `Set(T)->powerset()` in USE returns exactly the set of all subsets, for every subset of a small universe, by running many expressions through the real USE jar in one batch and comparing with subsets computed in Python. Use after any change to Op_set_powerset, StandardOperationsSet, SetValue, or to how USE builds, prints or compares sets.
---

# Verify powerset

## The property

For every set `S` in scope, `S->powerset()` is the set of all subsets of `S`. Four conditions make that precise.

1. Count. It has `2^|S|` elements, and `->size()` agrees.
2. Subset. Every element is a subset of `S`, and `->forAll(t | S->includesAll(t))` is true.
3. Distinct. No two printed elements are equal.
4. Complete. Every subset of `S`, computed in Python, is an element.

A set over the limit of 16 elements gives an explicit error, never a number.

The harm if it breaks: USE reports a wrong family of subsets as an answer. The TLA+ translator maps `SUBSET S` to this operation and assumes that USE agrees, so a missing or extra subset gives a wrong verdict that nobody sees.

No verifier runs on the USE Java code, so the check tests the real jar with generated inputs. It uses no hand model of `eval`. The Python side only enumerates subsets with `itertools.combinations`.

## Run it

1. Build the jar from the repository root.

	```sh
	./mvnw -q -B -o -pl use-core,use-gui -am package -DskipTests
	```

	If the offline build fails, run it again without `-o`. The jar is `use-gui/target/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-powerset/powerset_check.py check
	```

	Use `--jar J` to test another build, and `--keep DIR` to keep `model.use`, `cmds.cmd` and `transcript.txt`. The run takes about two seconds on 4 cores, plus the JVM start.

It prints one of three results and exits with the matching code.

- `PASS 128 sets over 0..6, 2187 subsets checked ..., 386 queries in one USE run, limit 16 ok and 17 refused`. Exit 0.
- `FAIL N findings ...`, then one line per finding that names the condition (`count`, `subset`, `distinct`, `complete`, `size`, `forall`, `limit`) and the query. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2. Build the jar, or point `--use-home` at a USE 7.5.0 release.
- `USE did not start` or `cannot read the transcript`. Exit 2. The environment is wrong, not USE.

## What is checked

The scope is every subset of `{0,1,2,3,4,5,6}`: 128 receivers, from `Set{}` to `Set{0,1,2,3,4,5,6}`, and 2187 result elements in all. One USE run reads one command file of 386 queries: for each receiver the printed value, the size and the `forAll` test, then two boundary queries. `Set{1..16}->powerset()->size()` must print `65536`. `Set{1..17}->powerset()->size()` must print `Could not evaluate.` and the 16-element limit.

The check parses USE's printed `Set{Set{},Set{0},...}` into Python sets and compares it with the family that Python builds. A printed set cannot show a duplicate, so distinctness shows in the count: a family with a repeated element would print fewer than `2^|S|` elements.

## Read a failure

A FAIL is a real bug when the receiver prints as you expect and the result differs. Rerun with `--keep DIR` and read `DIR/transcript.txt` for the first failing query. Check the message of the finding.

- `count` or `size`: elements are missing or extra.
- `complete`: the named subsets are missing. `Set{}` lacking `[[]]` means the empty subset is left out.
- `subset`: an element holds a value that is not in the receiver.
- `limit`: the size guard moved. The limit is `MAX_SIZE` in `Op_set_powerset`.

Do not weaken a condition to make a finding pass. Report the query and the transcript.

A `cannot read the transcript` result can mean that USE changed the way it prints a set or echoes a command. Fix `parse_value` or `answers` only after you read the transcript.

## Shown to fail

On copies of the jar with a changed `Op_set_powerset.eval`, built outside the checkout (the class compiled with `javac` against the jar and put into a copy of the jar), the check failed on each break.

- The empty set left out: the loop starts at `mask = 1`. FAIL, 385 findings, first `?Set{}->powerset() has 0 elements, expected 1`, exit 1.
- The full set left out: the loop bound is `mask < (1 << n) - 1`. FAIL, 385 findings, first `?Set{}->powerset() has 0 elements, expected 1` and `?Set{0}->powerset() lacks [[0]]`, exit 1.

The unbroken jar prints PASS and exits 0.

## Not covered

- Elements other than the integers 0 to 6. Strings, objects and nested sets are in the `powerset` journey of `verify-use`, with fixed values and no enumeration.
- Receivers of more than 7 elements, apart from the boundary queries at 16 and 17 elements.
- The order of the printed subsets. A set has no order that the check relies on.
- A receiver that holds an undefined element, and an undefined receiver. The `powerset` journey of `verify-use` drives the undefined receiver.
- Calls from invariants, pre- and postconditions and SOIL statements. The `powerset` journey shows the SOIL statement.
- The refusal of `Bag`, `Sequence` and `OrderedSet`, which the `powerset` journey drives.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsSet.java` | class `Op_set_powerset`: `matches`, `eval`, `MAX_SIZE`, and its registration in `registerTypeOperations` |
| `use-core/src/main/java/org/tzi/use/uml/ocl/value/SetValue.java` | construction of a set from a list, which removes equal elements |

Sync commit: `570e41c4e20757b96dfe0a21445f4a88415964af`. The U6 commit before it adds `Op_set_functions` and its registration to `StandardOperationsSet.java`, and leaves `Op_set_powerset` and `SetValue` unchanged, so the check's steps are unchanged. The check passed again at this commit.

To see whether the covered code changed since then, run this command.

```sh
git diff 570e41c4e20757b96dfe0a21445f4a88415964af -- use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsSet.java use-core/src/main/java/org/tzi/use/uml/ocl/value/SetValue.java
```

When it shows a change, read the change and confirm that the conditions above still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. If the change gives `powerset` another meaning, such as multisets or a different limit, rewrite the conditions and the boundary queries before you run the check again.
