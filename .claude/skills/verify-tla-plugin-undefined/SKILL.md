---
name: verify-tla-plugin-undefined
description: Check that the TLA+ the plugin generates gives USE's verdict where a value is undefined, a precondition is not true, a value is never read, two names meet, a constant cannot go into the cfg, or two kinds of value are compared. Seeded random models (constants, invariants over tuples, collections, maps, strings, objects and query calls with preconditions, `oclIsEnabled()` formulas, one or two calls of an operation, an init operation with a precondition) are judged by USE's `check` and by TLC on the generated spec, and seeded process models that call a procedure with a precondition are compared state by state with `step`. Use after any change to Emitter, Names, Prelude, ExprLowering, Kinds, BodyLowering, StateLowering, Ir, or when asked whether a generated spec can pass where USE fails.
---

# Verify the verdicts around undefined values and preconditions

The USE home is `bazel-bin/use-assembly/use_home_tla`, built by `bazel build //use-assembly:use_home_tla`. The plugin jar is `lib/plugins/TlaPlugin.jar` of that home. `<tla2tools.jar>` is the pinned TLC jar. Paths are relative to the repository root.

## The promise

In a state that USE reaches, an invariant of the generated spec is TRUE exactly when USE's `check` says OK. When it is not OK, the spec says not TRUE or TLC stops with a refusal that names the reason. A call that USE refuses has no successor in the spec, and a call that USE runs reaches the same object state.

The dangerous side is a spec that says TRUE where USE says FAILED or N/A. The user checks the model, gets a pass, and nothing on the console says that the pass is wrong. It happens when the spec gives a value to something that is undefined in USE, drops a precondition that USE checks, does not evaluate a value that USE evaluates, takes one name for two things, writes a constant or a string as another value, or finds two values of different kinds equal.

## Tools and why

No verifier runs on the plugin's Java code. The expression check of `verify-tla-plugin-expr` enumerates small expressions, and this class of defect needs a deep one: an undefined value that crosses several operators before it decides the verdict. So the check draws random models from a seeded grammar and lets two judges speak. USE's `check` judges each invariant in each state. TLC judges the same invariant in the generated spec, through one probe per invariant.

The check is deterministic. It reads no clock and draws only from the listed seeds, so a run repeats.

## Run it

```sh
bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-undefined
```

By hand, from the repository root:

```sh
python3 -I .claude/skills/verify-tla-plugin-undefined/undefined_check.py \
  bazel-bin/use-assembly/use_home_tla bazel-bin/use-assembly/use_home_tla/lib/plugins/TlaPlugin.jar <tla2tools.jar> --jobs 4
```

Exit status 0 means that every verdict agrees, 1 that the check found a difference or compared too little, 2 that an input is missing. On a difference the check prints the seed and the smallest failing model, which it shrinks by dropping invariants, statements and preconditions while the difference stays.

### The committed batch

| Seeds | Invariants per model | Depth of an expression | Statements per body |
|---|---|---|---|
| 1000 to 1029 | 60 | 3 | 3 |
| 2000 to 2029 | 60 | 4 | 3 |
| 3000 to 3029 | 60 | 3 | 2 |
| 4000 to 4039, process models | 1 | none | none |

On this batch the check compares 9,282 verdicts, 6,299 of them not OK in USE, and 85 states of the process models. It fails below 8,800 verdicts, 6,000 not OK, or 80 process states, so a run that compares nothing cannot pass. Alone on 4 cores the batch took 161 s, and up to 300 s when other programs loaded the cores. When the grammar or a seed changes, measure again and set each floor about 5% under the count.

An invariant counts only where USE compiles it and the plugin keeps it in the spec. The plugin refuses some comparisons across kinds, and USE compiles no comparison of a collection with a value that is not one. The batch prints both counts: 5,117 of 5,335 invariants are in the spec, and USE does not compile 74.

### Larger batches

Run a larger batch by hand after a change to how the plugin treats a value that is undefined, a name, a constant or an equality. Give other seeds and a shape, and keep the floors out: with `--seeds` the check runs no process model and applies no floor.

```sh
for first in 1 101 201 301; do
  python3 -I .claude/skills/verify-tla-plugin-undefined/undefined_check.py <USE home> <plugin jar> <tla2tools.jar> \
    --jobs 4 --seeds "$first-$((first + 99))" --shape 60,4,3
done
```

## The models

A call model has a class `C` with the operations under test, and a class `P` with a process. A seed with an even number runs one call of a `step="call"` operation. A seed with an odd number runs two calls of a `calls="1 reuse"` operation, where the second call must start with the declared variables undefined, as the first did. The grammar covers these rows.

- Integer and Boolean attributes and links that are undefined, tuples, tuple fields, maps with keys that can be undefined, and `get`.
- Sets, sequences, bags, sets of objects, sets of strings and collections of collections, with `includes`, `excludes`, `includesAll`, `count`, `size`, `isEmpty`, the quantifiers, `select`, `reject`, `collect`, `any`, `sortedBy`, `flatten`, `powerset` and `union`, and the implicit iterator forms.
- Equalities between two values of one kind and, in invariants, between two kinds.
- Query operations with preconditions, called from invariants, from bodies, from a `let` value and a local that nothing reads, from a local that is overwritten, from a `sortedBy` key and from a map value.
- Preconditions of the action and of the init operation, and `oclIsEnabled()` formulas over the process objects, with a query that a precondition refuses. Every tenth seed also has a fixed formula whose left side of `and` is undefined and whose right side USE refuses.
- Locals, parameters, iterators and `let` variables that take their names from one small set, among them `pc`, `stack`, `vars`, `self`, `await_1`, `C_x` and `Done`, so that they shadow each other and meet the names that the plugin makes.
- Strings with a backslash, a quote, a tab, a line feed and a carriage return, compared with `=`, `<>` and `size()`.
- Constants of type `Integer` (negative, zero and positive), `String`, `Boolean` and `Set(Integer)`, among them a constant named `a`.

A process model has one process that calls a procedure twice. The seed draws the arguments, the precondition of the procedure and its body, among them a body whose label is not first. USE refuses that call, so the plugin must leave the process out and say so. `verify-tla-plugin-names` compares the states of richer processes and calls.

A refused query stays on the call stack of USE, and `oclIsEnabled()` is then N/A in every later `check`. So the harness checks each formula again after a `reset`, in a state that it builds anew.

## Read a failure

| Kind | Meaning |
|---|---|
| `SILENT` | The spec says TRUE where USE does not say OK. |
| `ALARM` | The spec says not TRUE where USE says OK. |
| `STATE` | A call leaves another object state, or a process reaches other states. |
| `STOPPED` | TLC stops with an error that is not an explicit refusal. |
| `REFUSED` | The plugin leaves out a process that USE runs by steps. |
| `NO SPEC` | The plugin writes no spec, or USE does not run the model. |
| `UNREADABLE` | The check cannot read every verdict of USE. |

Two TLC errors are explicit refusals and are counted, not reported. One is the precondition of a query or an operation that TLC evaluates for an element that USE never reaches. The other is `any` with several matches.

A finding is a defect of the plugin until the smallest model shows that USE and the spec were asked different questions. Fix the harness only in that second case.

## Break it

`make-broken-jar.sh <USE home> <plugin jar> <out jar> <variant>` builds a jar with one rule removed. Each variant fails the check.

| Variant | Rule removed | Models that find it |
|---|---|---|
| `field-defined` | a field of a tuple can be undefined | call |
| `element-defined` | the variable of an iterator can be undefined | call |
| `excludes-strict` | `excludes` on an undefined collection is false | call |
| `formula-negation` | "is false" of a part of an `oclIsEnabled()` formula is not the negation of "is true" | call |
| `query-no-assert` | a query operator asserts its precondition | call |
| `let-unforced` | a `let` value that can stop TLC is evaluated | call |
| `init-no-pre` | the init operation asserts its precondition | call, seeds with a precondition on `setup()` |
| `record-not-reset` | a reused call record starts with its declared variables undefined | call, odd seeds |
| `backslash` | a backslash in a string literal is doubled | call |
| `procedure-no-pre` | a procedure call checks its precondition | process |
| `label-rule-ignored` | USE's labelling rules apply to a procedure | process |
| `local-unread` | the value of a local that nothing reads is evaluated | call |
| `map-pair` | a key and its value are read before the plugin stops at an undefined key | call |
| `formula-right` | the right side of a formula is evaluated when the left side is undefined | call, the fixed formula |
| `line-break` | a line break in a string literal is escaped | call |
| `integer-cfg` | a negative integer constant is defined in the module | call |
| `string-cfg` | a string constant that the cfg cannot hold is defined in the module | call |
| `kinds-equal` | values of two kinds are never equal | call |
| `elements-agree` | the element types of two collections have to agree | call |

`make-broken-jar.sh` also has `sort-key`, which drops the read of the keys of `sortedBy` before the sort. This check does not find it: TLC evaluates the key inside the sort and stops with the same message. Only the class of the error that `tla -check` reports changes, and the journey `sorted-key-refused` of `verify-tla-plugin` fails on it. The names that the plugin makes have their variants in `verify-tla-plugin-names`.

## Known gaps

The grammar keeps these out. Each one stops loudly: none gives a wrong verdict.

- `sortedBy` with a key or an element that can be undefined, `includes` of an undefined value in a `powerset()`, and `flatten` of a set with an undefined element: TLC stops with an evaluation error.
- A comparison between an object of a class with a one-letter name, such as `C`, and a value that is not an object: `C_1` is a typed model value of TLC, and `tla -check` says `TLC_OUTPUT_UNKNOWN`.
- A formula with `oclIsEnabled()` grows with each nested `and`, `or` or `implies` whose operand can stop the run. The grammar bounds the depth at 3.
- A local that a later step of a process reads before it has a value: USE stops with an internal error, so there is nothing to compare.

## Not covered

- Associations with links that have preconditions, more than one object of a class, and calls between several processes.
- A call record that is reused across different operations.
- Temporal properties. `verify-tla-plugin-liveness` covers them.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the may table, the undefined guards, `falsity` of a formula, query and procedure preconditions, the values that a `let`, a local, a map pair, a sort key and a formula read, the reset of a reused call record, string literals, constants in the cfg |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Names.java` | the spelling of the names |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Prelude.java` | the three-valued operators and `AnyOf` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/ExprLowering.java` | the lowering of the expressions of the grammar, the refusals of comparisons across kinds |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/Kinds.java` | which two types are one kind |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java` | the lowering of the bodies, `let` and declared variables |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the asserts of the init operation, the labelling rules of a procedure |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java` | the expressions, statements and calls of the grammar |

Sync commit: `62dd3355`. The check was written at `40bbf2d4` and extended at this commit, where the code evaluates lazy values, names generated text once, writes values by kind and compares kinds by the static types. The committed batch passes there. To see whether the covered code changed since, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Names.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Prelude.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/ExprLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/Kinds.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java
```

When it shows a change, read the change and run the check. Extend the grammar if the change adds a rule. Move the sync commit only after the check passes on the new commit, or after every finding is known.
