---
name: verify-tla-plugin-names
description: Check that a process or a call reaches in the TLA+ the plugin generates the states that it reaches in USE, whatever names its labels, locals, parameters, iterators, operations and attributes have, and that no word that TLC or TLA+ reserves changes a verdict in silence. Seeded random models (processes and calls with labels, `goto`, `await`, `either`, `with`, procedure calls with preconditions, locals and query calls, with names that meet each other and the names the plugin makes) are explored step by step in the real USE shell and compared with TLC's graph of the generated spec, and every reserved word of the pinned TLC jar names each kind of element. Use after any change to Emitter, Names, BodyLowering, StateLowering, Ir, or when a label, local or attribute name might collide with a generated name.
---

# Verify the states of processes and calls whatever their names are

The USE home is `bazel-bin/use-assembly/use_home_tla`, built by `bazel build //use-assembly:use_home_tla`. The plugin jar is `lib/plugins/TlaPlugin.jar` of that home. `<tla2tools.jar>` is the pinned TLC jar. Paths are relative to the repository root.

## The promise

The generated spec of a process or of a `calls` operation reaches the attribute values that USE reaches, stops where USE stops, and finishes where USE finishes. A step that USE fails stops TLC. No name that the model gives to anything changes this. A name that TLC or TLA+ reserves is refused by name where the plugin cannot write it, and never makes TLC skip a check.

The dangerous side is a spec that runs other states than the model and passes. It happens when a name of the model is a name that the plugin writes for something else: a label `Done`, a local `await_1`, an attribute `run_pc`, two iterators that shadow each other. It also happens when a name is a reserved word: TLC reads an invariant named `CONSTANT` in its configuration file as a new section and does not check it.

## Tools and why

No verifier runs on the plugin's Java code. A name collision needs no large model, but it needs the unlucky pair of names, and the pairs are too many to list. So the check draws the names of random models from one small set in which they meet. USE runs every schedule and every choice, step by step, with no merge of states, because USE does not print a local. TLC dumps the state graph of the generated spec.

The reserved words are few enough to list, so a second judge, `words_check.py`, tries every one. It reads them from the classes of the pinned jar, not from a copy, so a new jar brings its own words.

Both judges are deterministic. They read no clock, and `names_check.py` draws only from the listed seeds, so a run repeats.

## Run it

```sh
bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-names
```

By hand, from the repository root:

```sh
python3 -I .claude/skills/verify-tla-plugin-names/names_check.py \
  bazel-bin/use-assembly/use_home_tla bazel-bin/use-assembly/use_home_tla/lib/plugins/TlaPlugin.jar <tla2tools.jar> --jobs 4
python3 -I .claude/skills/verify-tla-plugin-names/words_check.py \
  bazel-bin/use-assembly/use_home_tla bazel-bin/use-assembly/use_home_tla/lib/plugins/TlaPlugin.jar <tla2tools.jar> --jobs 4
```

Exit status 0 means that every model agrees, 1 that the judge found a difference or compared too little, 2 that an input is missing. On a difference `names_check.py` prints the seed and the smallest failing model, which it shrinks by dropping procedures, attributes, preconditions, steps and statements while the difference stays. `words_check.py` prints a model with the one word that fails.

Give `--seeds FIRST-LAST` to `names_check.py` to run other seeds without the floors.

## The committed batch

The batch of `names_check.py` is seeds 0 to 119 and 1000 to 1039. On it the check compares 152 models with 762 states and 215 ends. 40 of these models are calls that assign their parameters. 3 models are refused for a call that ends the body of a procedure, and 5 have nothing to compare because USE cannot run them to the bound. The check fails below 144 models, 720 states, 204 ends or 38 calls that assign their parameters.

`words_check.py` reads 79 words from the pinned jar: 22 words of the configuration file of TLC and 59 words of TLA+. On them it compares 1,140 verdicts, sees 315 elements refused by name, and tries 79 model names, 8 of which the plugin has to refuse. The check fails below 22 configuration words or 55 words of TLA+.

Both judges together took 192 s on 4 cores. When the grammar or a seed changes, measure again and set each floor of `names_check.py` about 5% under the count.

## The models

A model has a class `P` with three Integer attributes `y`, `z` and `w`, and sometimes attributes named like the variables that the plugin makes for an operation. A seed below 1000 runs one of these.

- One object or two objects that run a `process` of 1 to 4 labelled steps, with up to two procedures that it calls.
- One call of an operation with `calls="1"`, whose parameters take the values 1 and 2.

The steps assign attributes and locals, branch, `await`, `goto` back under a bound, choose with `either` and `with`, and call a procedure or a query with a precondition. Every step counts `w` up, so that a step that does not run is one that leaves the state.

A seed from 1000 on makes one call with `calls="1"` whose 2 or 3 labelled steps assign its Integer and Boolean parameters, some of them a value that is undefined, and then read them in conditions.

Labels, locals, parameters, iterators and `let` variables take their names from one set: `Done`, `Idle`, `pc`, `next`, `x`, `v`, `self_`, `stack`, `r`, `await_1`, `await_2`, `run`, `go`, `a`, `o`, `s`, `i`, `Terminating`, `C_y`, `P_run_pc` and `P`. Operations are named `run`, `next`, `pc`, `Done`, `go`, `hop` or `self_`.

## The reserved words

`words_check.py` gives every word to each kind of element of a model.

| Kinds | What the judge requires |
|---|---|
| attribute, operation, query, parameter, local, iterator, label, tuple part, role | TLC gives USE's verdict on every invariant after the init operation and after the calls |
| constant, assume, class, association with a word of the configuration file that is no word of TLA+ | the same |
| invariant with any word; constant, assume, class, association with a word of TLA+ | `tla` refuses each element with `NAME_RESERVED`, and no other element |
| model | `tla` refuses a name for which SANY of the same jar does not parse a module, and `SF_` and `WF_`, which begin a fairness condition |

The parameter kind leaves out `SF_` and `WF_`, see Known gaps.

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

`words_check.py` also uses these kinds.

| Kind | Meaning |
|---|---|
| `DIFFERS` | TLC does not give USE's verdict after the init operation or after the calls. |
| `REFUSED` | The plugin refuses or leaves out an element whose name it has to keep. |
| `ACCEPTED` | The plugin does not refuse an element whose name it cannot write. |
| `STOPPED` | TLC does not run the spec to its end. |
| `NO RUN` | USE does not run the model, or the plugin writes no spec. |

## Break it

`make-broken-jar.sh <USE home> <plugin jar> <out jar> <variant>` builds a jar with one rule of the names removed. Each variant fails the judge in the last column.

| Variant | Rule removed | Judge |
|---|---|---|
| `name-taken` | a name that is taken gets a number before it | `names_check.py` |
| `pc-text` | the `pc` value of a label is a value that no other label has | `names_check.py` |
| `label-origin` | a label of the model keeps its own name before any label that the plugin makes | `names_check.py` |
| `copy-names` | the copies of one state share the names that are taken | `names_check.py` |
| `param-defined` | a parameter that the body assigns can be undefined, although it is declared | `names_check.py` |
| `cfg-word-invariant` | an invariant cannot have a word of the configuration file as its name | `words_check.py` |
| `constants-all-cfg` | a constant with such a name is defined in the module, not in the configuration file | `words_check.py` |
| `keyword-missing` | every keyword of TLA+ is in the list (`LAMBDA` removed) | `words_check.py` |
| `cfg-word-missing` | every word of the configuration file is in the list (`_POSSIBLE` removed) | `words_check.py` |
| `attribute-keyword` | an attribute or an operation can have a keyword as its name | `words_check.py` |
| `model-name-unchecked` | a model whose name no module can have is refused | `words_check.py` |

A broken plugin can write a spec with no end of states. The check gives TLC 60 s for a model and reports `TIMEOUT`.

## Known gaps

- A call that ends the body of a procedure is refused with `UNKNOWN_STATEMENT`. The check counts these models and compares nothing for them.
- A local that a later step of a process reads before it has a value: USE stops with an internal error. The grammar gives each local a value in the first step, and no `await` reads one.
- An `await` whose condition is undefined is an error in USE and a disabled step in the spec, so the run ends with `DEADLOCK` when nothing else can step. This is the documented decision.
- A parameter named `SF_` or `WF_`: SANY reads the word as the start of a fairness condition, and TLC stops with a parse error.
- An object of a class with a one-letter name in a set with another value: TLC stops with an error.
- TLC takes a time that doubles with each assignment of one body that reads the attribute that it writes. A body with 18 such assignments takes about 45 s. `words_check.py` adds its words in one assignment.

## Not covered

- Attributes and classes whose names meet: `names_check.py` reads three attributes of one class by name.
- Enumeration literals as words: the plugin refuses an attribute of an enumeration type.
- Undefined values, constants and kinds of value. `verify-tla-plugin-undefined` covers them.
- A step that reads or writes an object other than `self`.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the generated names of variables, labels, `pc` values, locals, iterators and actions, the constants of the configuration file, and the parameters that a body assigns |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Names.java` | the spelling of the names and the reserved words |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java` | labels, `goto`, `await`, `either`, `with` and calls |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the lowering of a process and of a `calls` operation |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java` | labels and their origin |

Sync commit: `902730b8`. `a1433271` and `c585efaa` extended the check for `613c6113`: `words_check.py` compares the reserved words with the word lists of the pinned jar, and the seeds 1000 to 1039 draw calls that assign their parameters. The broken variants of these rules fail the check. The committed batch passes. To see whether the covered code changed since, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Names.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java
```

When it shows a change, read the change and run the check. Extend the grammar if the change adds a rule. Move the sync commit only after the check passes on the new commit, or after every finding is known.
