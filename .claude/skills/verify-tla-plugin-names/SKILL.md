---
name: verify-tla-plugin-names
description: Check that a process or a call reaches in the TLA+ the plugin generates the states that it reaches in USE, whatever names its labels, locals, parameters, iterators, operations and attributes have. Seeded random models (processes and calls with labels, `goto`, `await`, `either`, `with`, procedure calls with preconditions, locals and query calls, with names that meet each other and the names the plugin makes) are explored step by step in the real USE shell and compared with TLC's graph of the generated spec. Use after any change to Emitter, Names, BodyLowering, StateLowering, Ir, or when a label, local or attribute name might collide with a generated name.
---

# Verify the states of processes and calls whatever their names are

The USE home is `bazel-bin/use-assembly/use_home_tla`, built by `bazel build //use-assembly:use_home_tla`. The plugin jar is `lib/plugins/TlaPlugin.jar` of that home. `<tla2tools.jar>` is the pinned TLC jar. Paths are relative to the repository root.

## The promise

The generated spec of a process or of a `calls` operation reaches the attribute values that USE reaches, stops where USE stops, and finishes where USE finishes. A step that USE fails stops TLC. No name that the model gives to anything changes this.

The dangerous side is a spec that runs other states than the model and passes. It happens when a name of the model is a name that the plugin writes for something else: a label `Done`, a local `await_1`, an attribute `run_pc`, two iterators that shadow each other.

## Tools and why

No verifier runs on the plugin's Java code. A name collision needs no large model, but it needs the unlucky pair of names, and the pairs are too many to list. So the check draws the names of random models from one small set in which they meet. USE runs every schedule and every choice, step by step, with no merge of states, because USE does not print a local. TLC dumps the state graph of the generated spec.

The check is deterministic. It reads no clock and draws only from the listed seeds, so a run repeats.

## Run it

```sh
bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-names
```

By hand, from the repository root:

```sh
python3 -I .claude/skills/verify-tla-plugin-names/names_check.py \
  bazel-bin/use-assembly/use_home_tla bazel-bin/use-assembly/use_home_tla/lib/plugins/TlaPlugin.jar <tla2tools.jar> --jobs 4
```

Exit status 0 means that every model agrees, 1 that the check found a difference or compared too little, 2 that an input is missing. On a difference the check prints the seed and the smallest failing model, which it shrinks by dropping procedures, attributes, preconditions, steps and statements while the difference stays.

Give `--seeds FIRST-LAST` to run other seeds without the floors.

## The committed batch

The batch is seeds 0 to 119. On it the check compares 112 models with 569 states and 145 ends. 3 models are refused for a call that ends the body of a procedure, and 5 have nothing to compare because USE cannot run them to the bound. The check fails below 106 models, 540 states or 137 ends. Alone on 4 cores the batch took 138 s, and up to 200 s when other programs loaded the cores. When the grammar or a seed changes, measure again and set each floor about 5% under the count.

## The models

A model has a class `P` with three Integer attributes `y`, `z` and `w`, and sometimes attributes named like the variables that the plugin makes for an operation. It runs one of these.

- One object or two objects that run a `process` of 1 to 4 labelled steps, with up to two procedures that it calls.
- One call of an operation with `calls="1"`, whose parameters take the values 1 and 2.

The steps assign attributes and locals, branch, `await`, `goto` back under a bound, choose with `either` and `with`, and call a procedure or a query with a precondition. Every step counts `w` up, so that a step that does not run is one that leaves the state.

Labels, locals, parameters, iterators and `let` variables take their names from one set: `Done`, `Idle`, `pc`, `next`, `x`, `v`, `self_`, `stack`, `r`, `await_1`, `await_2`, `run`, `go`, `a`, `o`, `s`, `i`, `Terminating`, `C_y`, `P_run_pc` and `P`. Operations are named `run`, `next`, `pc`, `Done`, `go`, `hop` or `self_`.

## Read a failure

| Kind | Meaning |
|---|---|
| `STATE` | The spec reaches other attribute values than USE, or USE reaches more. For a call, USE shows only the state after each run, so the check requires that the spec reaches each. |
| `ENDS` | The states where nothing can step differ, or a run that ends in one is blocked in the other. |
| `SILENT` | USE fails a step and TLC does not stop. |
| `STOPPED` | TLC stops and USE fails no step. |
| `REFUSED` | The plugin writes no spec, or leaves something out, for another reason than a call that ends the body of a procedure. |
| `UNREADABLE` | The check cannot read the graph of TLC. |
| `TIMEOUT` | USE or TLC did not end in its time. |

## Break it

`make-broken-jar.sh <USE home> <plugin jar> <out jar> <variant>` builds a jar with one rule of the names removed. Each variant fails the check.

| Variant | Rule removed |
|---|---|
| `name-taken` | a name that is taken gets a number before it |
| `pc-text` | the `pc` value of a label is a value that no other label has |
| `label-origin` | a label of the model keeps its own name before any label that the plugin makes |
| `copy-names` | the copies of one state share the names that are taken |

A broken plugin can write a spec with no end of states. The check gives TLC 60 s for a model and reports `TIMEOUT`.

## Known gaps

- A call that ends the body of a procedure is refused with `UNKNOWN_STATEMENT`. The check counts these models and compares nothing for them.
- A local that a later step of a process reads before it has a value: USE stops with an internal error. The grammar gives each local a value in the first step, and no `await` reads one.

## Not covered

- Attributes and classes whose names meet: the judge reads three attributes of one class by name.
- Undefined values, constants and kinds of value. `verify-tla-plugin-undefined` covers them.
- A step that reads or writes an object other than `self`.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the generated names of variables, labels, `pc` values, locals, iterators and actions |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Names.java` | the spelling of the names |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java` | labels, `goto`, `await`, `either`, `with` and calls |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the lowering of a process and of a `calls` operation |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java` | labels and their origin |

Sync commit: `62dd3355`. The check was written at this commit, and the committed batch passes there. To see whether the covered code changed since, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Names.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java
```

When it shows a change, read the change and run the check. Extend the grammar if the change adds a rule. Move the sync commit only after the check passes on the new commit, or after every finding is known.
