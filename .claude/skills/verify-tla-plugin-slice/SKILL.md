---
name: verify-tla-plugin-slice
description: Check that the slice that the TLA+ plugin cuts from a model with an untranslatable construct is included in the full model, and that every element of the model has one status. For 128 models of one class with an Integer and a Real attribute (every subset of five settings steps, one of them with a Boolean parameter, four sets of invariants), for two models whose invariant prints like an attribute or an operation of its class, and for the 44 corpus models, USE's `info model` lists each element, and `tla-verdict.json` must give each one translated, omitted or removed, with the right status for the family. TLC's labelled state graph of each slice is replayed edge by edge in the real USE shell on the full model, with `reset` and a shortest path, and USE must accept every call, made with the arguments of its label, and reach the kept values of TLC's state. Use after any change to the Slicer, its reference sets, the refusal table, StateLowering, Lowering, the Emitter's treatment of a slice, or the slice entries of the verdict file.
---

# Verify the slice of a model

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home`. It holds `use-gui.jar`, the plugin jar of `lib/plugins` and the `examples/` that are the corpus.

## The property

When a model has a construct that the plugin cannot translate, the plugin checks the rest, the slice. Three promises make that safe.

1. Included (claim n-8). Each trace that TLC explores on the slice is a run of the full model. For every edge of TLC's labelled state graph, USE accepts the call on the full model, and its state after the call has the objects of each class and the values of each kept attribute that TLC's target state has.
2. One status for each element (claim n-9). Each class, attribute, operation, invariant and association that USE's `info model` lists appears once in `tla-verdict.json`, as `translated`, `omitted` (with its reason) or `removed` (with a code, or `depends` and a removed element). An operation, attribute or invariant of a removed class is removed. A translated invariant reads no removed attribute of its class. For the family, each element has the status that its definition gives it: whatever reads the Real attribute is removed. Two elements may print one qualified name, as an invariant `n` and an attribute `n` of one class do (claim C16c-1). Each gets its own status, because a refusal belongs to the element that was being lowered when it was raised, not to a site string.

3. Arguments on the edges (claims n-12 and n-13). The plugin writes a settings step with a parameter as a step operator `C_op(self, p__a, ...)`, so TLC labels each edge with its arguments, such as `Counter_pick(Counter_1,TRUE)`. The replay calls the operation on the object that the first argument names, with the other arguments in the operator's formal order, which is the declaration order of the parameters. A Boolean parameter with no `param_<name>` setting takes `TRUE`, `FALSE` and `Undef`, because USE accepts a null Boolean argument. A step with two such parameters has nine labels per live object. The replay writes TLC's `Undef` as `null`, since USE refuses `undefined` as an argument. A body that reads an undefined Boolean argument is guarded on `Undef`, so TLC and USE reach the same state. An edge of a step with a parameter whose label carries no argument is a `replay` finding. A judge that must search for the arguments accepts a wrong binding when another value reaches the same state.

The harm if the first promise breaks: TLC explores a run that the model forbids, such as a call whose refused precondition was dropped, and a pass or a counterexample says nothing about the model. The harm if the second breaks: an element leaves the check in silence, so a reader takes a partial pass for a pass.

No verifier runs on the plugin's Java code with the USE shell around it, so the check runs the real jar, the real USE shell and the real TLC on every case of a small scope. Python only builds the models, reads the files and compares. The harm if the third promise breaks: TLC takes an edge with an argument that USE binds to the other value, or the label hides the argument, and no replay can tell the two values of a Boolean apart.

## Run it

1. Build the USE home with `bazel build //use-assembly:use_home`. The jar to judge is `<USE home>/lib/plugins/TlaPlugin.jar`. `tla2tools.jar` is the pinned TLC jar.
2. Run the check from the repository root.

	```sh
	python3 -I .claude/skills/verify-tla-plugin-slice/slice_check.py <USE home> <plugin jar> <tla2tools.jar> [--keep DIR] [--family-only | --corpus-only]
	```

	In CI the target is `//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-slice`, which runs `ci.sh` on the shipped home. A run takes about 183 s on 4 cores under Bazel (190 s when run directly, family and corpus together), measured on the code of `64c3278a`. `SLICE_FINDINGS=<n>` prints more than the first 60 findings.

It prints one result and exits with the matching code.

- `PASS 130 family cases, 44 corpus models (37 reach TLC, 7 refused before TLC), 1943 edges replayed in USE, 4317 edges not replayed`, exit 0.
- `FAIL N findings in ...`, then one line per finding with its condition (`status`, `replay` or `verdict`) and its case. Exit 1.
- `USE home could not be built`. Exit 2. The environment is wrong, not the plugin.

## What is checked

The family is one class `Counter` with `n : Integer` and `r : Real`, `objects="1"` and `domain_Integer="0..8"`. The settings steps are `tick` (`pre n < 3`, `n := n + 1`), `zero` (`n := 0`), `boost` (`pre r > 1.0`, `n := 5`), `drift` (`r := r + 0.5`) and `pick(up : Boolean, a : Boolean)` (`n := if up then 5 else 1 endif`, with no `param_up` or `param_a` setting). The name `a` sorts before `up`, so the declaration order, the alphabetical order and the order of a `HashMap` of the names differ. Each model that holds `pick` must have a label of `pick` with an `Undef` argument, or the run reports a `replay` finding. The name `set` is a keyword of USE's grammar, so the step has another name. Every subset of the five gives 32 models. Each one meets four sets of invariants: none, `Small` (`n <= 6`), `Small` with `Pos` (`r >= 0.0`), and `Mixed` (`n <= 6 or r >= 0.0`). That is 128 models. Two more models, `collide-attribute` and `collide-operation`, make an invariant print like an attribute and like an operation of its class. In the first, the invariant `n` reads a Real product and is removed, the attribute `n` and the invariant `Small` are translated. In the second, the operation `tick` has a postcondition and is removed, and the invariant `tick` is translated. The rest of each model must reach TLC and replay. `OPS` and `INV_SETS` in `slice_check.py` carry, next to each step and invariant, whether it reads the Real attribute, which is the whole expectation: `Counter::r` is removed, a step or invariant that reads it is removed, and the rest is translated.

Each model, family or collision, runs `info model` and `tla out` through the real shell, then TLC alone on the generated spec with `-dump dot,actionlabels`, then one USE run that replays every edge. The corpus models are the `.use` files with an `operations` section among the `examples/` of the USE home, with `@tla(objects="1")` and `@tla(step="call")` added the way `docs/proof-chain/metrics/corpus.py` adds them, and the plugin's own model. They run the same way, and the family's expectation does not apply to them.

### The status check

`info_elements` reads the elements from the transcript of `info model`, with no help from the plugin. `judge_slice` compares them with the `slice` list of the verdict file. A model that is refused with an `EMPTY_SLICE` before TLC still carries its `slice` list, and the statuses are judged like those of any other model. The run then has no spec to replay, so it counts as `refused before TLC`. A family or collision model refused before TLC, or a refused run with no `slice` list, is a finding.

### The replay

`replay_script` reads the dot graph of TLC. An initial state is a node with `style = filled`. A breadth-first search gives each state its shortest path of edges. For each edge, the script runs `reset`, the path and the edge in the real shell on the full model. An action `<Class>_new` is `!create <object> : <Class>`, where the object is the one that the target state adds. An action `<Class>_<op>` of a step with no parameter is `!<object>.<op>()` on the one live object. An action `<Class>_<op>(<object>,<a1>,...)` of a step with parameters is `!<object>.<op>(<a1>, ...)`, with TLC's `TRUE`, `FALSE` and `Undef` written as `true`, `false` and `null`. The comparison of a kept value reads `Undef` as `undefined`, and it skips a value that is `Undef` in TLC. `info model` gives the number of parameters of each operation. Then the script asks for `<Class>.allInstances()` and each kept attribute of each live object. The judge reads an error line, or a precondition that does not hold, in the answer to the calls as a refusal, and it compares each queried value with TLC's. An edge that the script cannot translate is a finding named `replay`. The causes are an action that names no class, a creation of other than one object, several live objects for a step with no parameter, a label of a step with parameters that carries no argument or another number of arguments than the operation needs, and a first argument that names an object that is not alive. A USE parse error (`mismatched input`, `no viable alternative`) counts as a refusal of the call. The replay never calls `undo` or `step`.

## Read a failure

Rerun with `--keep DIR` and read the folders `DIR/<work>/family-<case>` and `corpus-<model>`: the model, `out/` and `graph.dot` are there.

- `status`: an element of `info model` has no entry or two, an entry names an element that is not in `info model`, the status is not translated, omitted or removed, a removal names neither a code nor a removed element, an element of a removed class is not removed, a translated invariant reads a removed attribute, or a family element has another status than its definition gives. Read `Slicer.entries` and the table of codes in `Slicer.TABLE`.
- `replay`: USE refuses the call of an edge that TLC took (the slice gained a behavior, as when an operation keeps no guard), USE reaches other objects or other values than TLC (as when a Boolean argument is bound to its negation), an edge of a step with a parameter carries no argument, or TLC wrote no graph. Read the generated spec and `graph.dot`.
- `verdict`: the run wrote no readable `tla-verdict.json`.

Do not weaken a condition to make a case pass. A disagreement is a finding about the slicer or the emitter.

## Shown to fail

`make-broken-jar.sh <USE home> <plugin jar> <out jar> [precondition|invariant|owner|negate|existential|hashorder|noundef|defined]` builds a broken jar from the checkout, in a scratch folder, and leaves the checkout alone.

- `precondition` (claim n-8): `Slicer` does not remove an operation whose refusal is on the operation, so `boost` stays with its refused precondition dropped. Measured, the check prints `FAIL 304 findings`: 64 `status` findings (`Counter::boost` is translated, expected removed, in the 32 models with `boost`) and 240 `replay` findings. In 32 of the replay findings USE refuses the call, ``1 precondition in operation call `Counter::boost(self:Counter_1)' does not hold``, where TLC took the edge. The rest are the queries that USE could not answer after the refusal.
- `invariant` (claim n-9): `Slicer.entries` reports a removed invariant as translated. Measured, the check prints `FAIL 487 findings`, all `status`: `Counter::Pos` and `Counter::Mixed` are translated, expected removed, and a translated invariant reads the removed `Counter::r`. The same finding appears on the corpus models whose invariants read a removed attribute.
- `owner` (claim C16c-1): `StateLowering.onElements` ties a refusal to its element by the site string only, as before U16 round 3, and `Refusals.enter` is ignored. An invariant and an attribute or operation that print one name leave the refusal on no single element, so the slicer refuses the model with no status for any element. Measured with `--family-only`, the check prints `FAIL 2 findings`, both `status`: `collide-attribute` and `collide-operation` are `refused with no status for any element, expected a slice`. The 64 family models still pass, because no family element shares a printed name.

- `negate` (claim n-12): `Emitter.stepOperator` binds the negation of a Boolean argument, so the edge labelled `TRUE` runs the body of `FALSE`. An `Undef` argument stays `Undef`. Measured with `--family-only`, the check prints `FAIL 960 findings`, `replay` findings on the edges of `pick`, such as `edge 4 Counter_pick(Counter_1,FALSE,Undef): Counter_1.Counter_n: USE 1, TLC 5`.
- `existential` (claim n-13): `Emitter.stepOperator` writes the existential form `C_op == \E self \in C : \E p \in D : ...` that the head had before U18a, so no label carries an argument. Measured with `--family-only`, the check prints `FAIL 1576 findings`, `replay` findings, such as `action Counter_pick is a step with 2 parameters and its label carries no argument`.
- `hashorder` (claim n-12): `StateLowering.operation` collects the parameters of a settings step in a `HashMap`, so the operator and the labels list `a, up` and the replay binds `up` to the value of `a`. Measured with `--family-only`, the check prints `FAIL 640 findings`, `replay` findings, such as `edge 6 Counter_pick(Counter_1,FALSE,TRUE): Counter_1.Counter_n: USE 1, TLC 5`. The fixture `bool-int.use` of the tests has alphabetical parameters and cannot show this fault.
- `noundef` (claim n-13): the default domain of a Boolean parameter is `{FALSE, TRUE}`, as before round 2 of U18a. No label carries `Undef`, and USE accepts a null Boolean. Measured with `--family-only`, the check prints `FAIL 64 findings`, one for each model that holds `pick`: `no edge of Counter_pick carries an Undef argument, and USE accepts null for a Boolean`.
- `defined` (claim n-13): `Emitter.stepOperator` marks every parameter as defined, so the body `if up then ... endif` has no `Undef` guard. Measured with `--family-only`, the check prints `FAIL 768 findings`, `replay` findings, such as `edge 1 Counter_pick(Counter_1,Undef,Undef): Counter_1.Counter_n: USE null, TLC 1`.

The real jar passes all 128 family models, all 44 corpus models and 1943 replayed edges.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/slice/Slicer.java` | the table of refusal codes, the removal to a fixpoint, the init projection, the status of each element |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/slice/References.java` | the reference set of each lowered element |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/slice/Refs.java` | the reference set record |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the refusals that the slicer turns into removals, and the owner of each refusal |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/Refusals.java` | the element entered when a refusal is raised |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/Lowering.java` | the draft that the slicer reads |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the spec that TLC explores, and the action names that label the graph |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/store/SpecWriter.java` | the `slice` list of the verdict file |

Sync commit: `7a89f5bf`. #308 to #313 (`f3f8c371`, `f8f9c34a`) and `7a89f5bf` changed the covered code. The preconditions of queries and procedures now count as references, and a name that is taken gets a number. The check passes with the same family and corpus, so no broken variant was rerun. Before it, the sync commit was `bc25c217`. #305 and #299 (merged at `0df0a508`) changed the covered code. An invariant binds each of its context variables, a variable with no binding is a `PluginError`, a body keeps its declared variables, the target of `new` is a frame variable, a parameter of the init operation is refused, and an operand that the spec prints more than once is bound once in a `LET`. `Slicer` passes the variables of an invariant on. `bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-slice` PASSED in 401 s. The broken variant `negate`, with `--family-only`, fails the check with 960 findings. Before it, the sync commit was `64c3278a`. Round 2 of U18a changed `StateLowering` and `Emitter` (`5d8191be`): the parameters of a settings step keep the declaration order, and a Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}` with a possibly undefined local, so a body that reads it is guarded. The check changed with it: `pick` has a second parameter `a` that sorts before `up`, the replay writes `null` for `Undef`, and each model that holds `pick` must have an `Undef` label. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-slice`, PASSED in 182.8 s) and fails on `hashorder`, `noundef` and `defined`, and still on `negate` and `existential`. Before it, the sync commit was `a2db247b`. U18a changed `StateLowering` and `Emitter`. A Boolean parameter of a settings step with no `param_<name>` setting ranges over `{TRUE, FALSE}`, and a step with a parameter is written as a step operator, so TLC labels each edge with its arguments (claims n-12 and n-13, `p2p/tla-plugin/plan.md`). The step operator is a new step of the emitter, so the check changed with it: the family gained `pick`, the replay reads the arguments of each label, and the replay reads the escaped quotes of a label (a String attribute truncated the label before). The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-slice`, PASSED in 157.5 s) and fails on both new broken variants. Before it, the sync commit was `4c26f9cf`. U16 round 5 changed the covered files in two places. `Emitter` puts each step operator of a call record or process set in `GeneratedSpec.sources`, a map that no generated line reads, and `TlcRunner.readGraph` cuts each edge label of TLC's graph at its first parenthesis. The generated TLA+ text and the reading of TLC's messages are the same, so the spec that TLC explores and its action names did not change, and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-slice`, PASSED in 271 s). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `1dadbe8d`. U16 round 3 changed `StateLowering`, `Refusals`, `Slicer` and `Emitter` (the owner of each refusal, the statuses of an empty slice, the `_next` keys of the sources). The check gained the two collision models and now judges the statuses of a run refused before TLC, and it passes on this commit. To see whether the covered code changed since the sync commit, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/slice plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/Refusals.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/Lowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/store/SpecWriter.java
```

When it shows a change, read the change and run the check. A new refusal code with a row in the table needs a family model that raises it, or a note under "Not covered". Move the sync commit after the check passes on the new commit. Read each result with the pstack `/statechart` skill when TLC's graph is hard to follow.

## Not covered

- Edges of the corpus. The corpus part judges the statuses only. 36 of the 37 corpus slices that reach TLC have one distinct state, so their graph has no edge. The self-model has 330 distinct states and 4317 edges, all of the five steps of `Run`, and the replay leaves them out: its `init` operation `Plugin::build` creates the initial objects, and the shell has no call that builds them under TLC's names. The summary line counts them as `edges not replayed`. The family judges the replay, and the family's `pick` judges the same step form.
- A class with several live objects, an operation with an Integer, String, enumeration or object parameter, an association, an enumeration, a collection-valued attribute and a process. The replay stops with a `replay` finding on an edge it cannot translate, and the family has none.
- A label of an existential disjunct written inline in `Next`, which TLC labels `Next`. A model with such an action has a `replay` finding, not a pass.
- The codes of the removals. The check requires a code or a `depends`, and the family requires the status. The tests of the slicer judge the code of each refusal.
- Partial pass, `-expect`, `DEADLOCK_ON_SLICE` and `PROPERTY_ON_SLICE`. `verify-tla-plugin-pipeline` covers them.
- The postconditions that USE checks on TLC's traces. U17 adds that replay.
