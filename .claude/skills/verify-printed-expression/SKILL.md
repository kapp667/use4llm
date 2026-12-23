---
name: verify-printed-expression
description: Check that USE prints an expression as it was written and evaluated, with `@pre`, the source role and the qualifier values, and that `@pre` reads the state before the call, also under a `collect` shorthand, for every path of a small grammar. The check runs the real USE jar and compares the printed model, the failure messages and the verdicts with a Python model. Use after any change to ExpressionPrintVisitor, to the `toString` of a navigation or attribute expression, to `setIsPre` or `atPre`, or to how the parser builds a `collect` shorthand or a navigation.
---

# Verify the printed expression and `@pre`

## The property

For every path of the grammar below, in a postcondition, these hold.

1. The text that `-cp` prints for the postcondition has every `@pre`, source role and qualifier of the source, on the same step.
2. The printed model prints the same text again, and the same script gives the same transcript on it.
3. The failure message shows the expression with the same marks and brackets.
4. The verdict of the call is the one that the states before and after the call give. A step with `@pre` reads the state before the call, also when the step stands under a `collect` shorthand such as `c.op@pre()`. The end of a link object that the state read lacks is undefined: a link object that the call created has no end with `@pre`, and one that the call destroyed has no end without it.

The harm if it breaks: USE accepts a call whose postcondition is false, or reports a condition that is not the one it evaluated (#303), or gives a verdict from an object that does not exist in the state read (#344). All are silent.

No verifier runs on the USE Java code, so the check tests the real jar with generated postconditions.

## Run it

1. Build the jar from the repository root.

	```sh
	bazel build //use-assembly:use_home
	```

	The jar is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-printed-expression/printed_expression_check.py check
	```

	Use `--jar J` to test another build, `--jobs N` to set the number of parallel runs (the default is 3 or the number of cores) and `--keep DIR` to keep one folder per change of the state. It takes about 15 seconds on 4 cores.

It prints one of these results and exits with the matching code.

- `PASS 944 postconditions printed, 928 verdicts judged (118 paths ...) in 13s`. Exit 0.
- `FAIL N findings ...`, then one line per finding. A `verdict:` line, a `message:` line or a `print:` line names the postcondition. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2.
- `USE did not run the script`. Exit 2. Read the output that follows: the environment is wrong, or USE no longer loads the model.
- `no change tells these marks from their absence`. Exit 2. The grammar or a change of the state no longer makes a mark observable, so a PASS would prove less than it says.

## What is checked

The model has a class `A` with the attributes `x`, `key` and `t : Tuple(n:Integer)` and the queries `twice()` and `total()`, a class `B`, an association `P`, an association class `L`, a qualified association `Q` and a ternary association `R` with two ends of class `A`.

Each step of a path takes `@pre` or not.

| Path | Steps |
|---|---|
| Values of `self` | `self.x`, `self.twice()`, `self.total()`, `self.t.n` |
| Navigations | `self.b`, `self.q['k']`, `self.q[self.key]` (the key takes a mark too), `self.r[a1]`, `self.r[a2]`, `self.l` |
| After a navigation to `B` | `.x`, `.dbl()` |
| From a link object | `self.l.lb`, `self.l.lb.x`, and `k.lb` and `k.lb.x` under `self.l->collect(k \| ...)` |
| Over a collection | `Set{self}.x`, `.twice()`, `.total()` and each navigation from `A`, `Bag{self.t}.n` |

That is 118 paths. Each path `p` gives the postconditions `p = v` and `p <> v`, where the Python model computes `v`. The first must be true and the second false, and the second shows the path in the failure message. All postconditions belong to one operation, closed with `!opexit`.

The state changes in 4 ways between `!openter` and `!opexit`: new attribute values, other links, new objects, and the destruction of the link object `l1`. After the destruction, `byUseId` does not find `l1`, so the check writes the value of `self.l@pre` as `L.allInstances@pre()`. Before it runs USE, the check confirms that each mark changes the value of some judged case. The marks that cannot change a value are listed in the script as `INERT`.

For each change the check runs the script, prints the model with `-cp`, prints that print again and runs the script on the printed model.

## Read a failure

Rerun with `--keep DIR`. `DIR/<change>` holds `model.use`, `cmds.cmd`, `transcript.txt`, `printed.use`, `printed-again.use` and `rerun.txt`. The postcondition `E<n>` is `p = v` and `U<n>` is `p <> v`.

- A verdict that differs on a path under a `collect` shorthand: the parser lost the mark on the inner expression, and USE reads the state after the call.
- A `message:` or `print:` finding without `@pre`: the `toString` of that expression, or `ExpressionPrintVisitor`, drops the mark.
- A verdict that differs on an end under `self.l`, after the change `links`, `objects` or `destroyed`: USE reads the end from the link object without asking the state whether the link object exists (`MSystemState.getNavigableObject`).
- A bracket that is missing: `ExpNavigation.needsSourceRolename` or the printing of qualifier values.
- A different transcript on the printed model: the print changed the meaning of an expression.

Do not move a path into the skipped cases to make a finding pass. Report the path and its change.

## Shown to fail

`make-broken-jar.sh` builds a copy of the jar whose `ASTExpression` drops the mark of the expression inside a `collect` shorthand. It compiles the one patched class in a scratch folder and leaves the checkout unchanged.

```sh
.claude/skills/verify-printed-expression/make-broken-jar.sh bazel-bin/use-assembly/use_home/lib/use-gui.jar <out>/use-gui.jar
python3 -I .claude/skills/verify-printed-expression/printed_expression_check.py check --jar <out>/use-gui.jar
```

The broken jar gives `FAIL 595 findings over 944 postconditions`, exit 1. The unbroken jar prints PASS and exits 0. The journey `printed-at-pre` of `verify-use` also fails on the broken jar: `info model` loses the mark and USE accepts the call.

The broken jar does not show the fault of #344. A jar built from `4d714d42`, which lacks the fix, shows it: the check gives `FAIL 32 findings over 944 postconditions`, all of them verdicts on an end of a link object that the state read lacks, in the changes `links`, `objects` and `destroyed`.

## Not covered

- A mark on a tuple part whose tuple has none, `self.t.n@pre`. USE prints it and reads the tuple after the call, because a tuple part has no state of its own. The check judges the text and not the verdict. Write `self.t@pre.n`.
- The other reads of an object that the state read lacks: a derived attribute, a navigation from an object or from a link that is not an object, and `oclIsInState`. Every path starts at `self`, which both states have. The ShellIT pairs `t306` to `t309` cover them.
- A destroyed plain object, and an object destroyed and created again under the same name. The check destroys only the link object `l1`.
- `@pre` on a model constant, a data type constructor, `allInstances`, `byUseId`, a parameter and a standard operation. `PrintedExpressionTest` and the ShellIT pairs `t266` to `t268` cover them.
- Paths with more steps, other expression contexts such as `select` or `let`, invariants and preconditions, and the evaluation browser.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/parser/ocl/ASTExpression.java` | `genImplicitCollect` and `navigationNeedsExplicitRolename` |
| `use-core/src/main/java/org/tzi/use/parser/ocl/ASTOperationExpression.java` | The marks of attributes, navigations, tuple parts and calls |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpNavigation.java` | `eval`, `toString` and `needsSourceRolename` |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpNavigationClassifierSource.java` | `eval` and `toString` from a link object |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpAttrOp.java` | `eval` and `toString` of an attribute |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpObjOp.java` | `eval` and `toString` of a query call |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpTupleSelectOp.java` | `toString` of a tuple part |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpressionPrintVisitor.java` | The print of the paths above |
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystemState.java` | `getNavigableObject`, the end of a link object |

Sync commit: `08f29669`. The import change (#345) makes `MSystemState` keep links and check multiplicities for the associations that imports bring in. It leaves `getNavigableObject` unchanged. The check passed on that jar. The sync commit before it was `0500c553`.

To see whether the covered code changed since then, run this command.

```sh
git diff 08f29669 -- use-core/src/main/java/org/tzi/use/parser/ocl/ASTExpression.java use-core/src/main/java/org/tzi/use/parser/ocl/ASTOperationExpression.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpNavigation.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpNavigationClassifierSource.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpAttrOp.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpObjOp.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpTupleSelectOp.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpressionPrintVisitor.java use-core/src/main/java/org/tzi/use/uml/sys/MSystemState.java
```

When it shows a change, read the change and confirm that the property above still describes it. Then run the check and see it pass. Move the sync commit forward only after both steps. When a change gives `@pre` another meaning, such as for a tuple part or a link object, rewrite the Python model before you run the check again.
