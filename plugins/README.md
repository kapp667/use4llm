# Bundled plugins, branch `TLA+`: deriving TLA+ specs from USE models

This branch holds a prototype that generates a TLA+ specification from a [USE](https://github.com/useocl/use) model. The plugins in this folder ship with USE. They came with their history from kapp667/use4llm-plugins, which is frozen and takes no new PR.

## The hypothesis

The prototype decides one claim: a TLA+ spec generated from a USE model means what the transformed USE does with that model.

The prototype transforms USE so that its language holds what TLA+ and PlusCal need. The changes to USE live on the same branch, outside `plugins/`. A translator, written as a USE plugin under [`prototypes/use-to-tla/translator/`](../prototypes/use-to-tla/translator/), writes the spec from the model. The current USE 7.5 and the ModelValidator are not the reference. Each construct is judged against the transformed USE and against a TLA+ or PlusCal probe written by hand.

## USE language added so far

Each row is one addition to USE on the fork's `TLA+` branch. The unit folder holds the spec, the measured claims and the hidden checks of the change.

| USE form | What USE does with it | TLA+ or PlusCal construct | Unit |
| --- | --- | --- | --- |
| `s->powerset()` | Returns the set of all subsets of `s`. | `SUBSET s` | [`units/u1-powerset/`](../prototypes/use-to-tla/units/u1-powerset/) |
| Model `constants` and `assume` | Accepts the values given to the constants only when every `assume` holds, and names the first false `assume` when it refuses them. | `CONSTANT`, `ASSUME` | [`units/u2-constants/`](../prototypes/use-to-tla/units/u2-constants/) |
| `label L: stmt` | Changes nothing. The operation still runs as one call. | A PlusCal label, which ends an atomic step | [`units/label/`](../prototypes/use-to-tla/units/label/) |
| `assert cond` | Does nothing when `cond` is true. Fails the call and undoes it when `cond` is false or undefined. | PlusCal `assert`, TLC's `Assert` | [`units/u3a-assert/`](../prototypes/use-to-tla/units/u3a-assert/) |
| `goto L` | Jumps to the label `L` of the same body. | PlusCal `goto` | [`units/u3b-goto/`](../prototypes/use-to-tla/units/u3b-goto/) |
| `await cond`, and the shell command `resume N` | Stops the call at a false `await`. `resume N` runs the call on from there. Since U8, an `await` may stand at any depth of one body. | PlusCal `await` | [`units/await-slice/`](../prototypes/use-to-tla/units/await-slice/), [`units/u8-await/`](../prototypes/use-to-tla/units/u8-await/) |
| `process go()`, `fair process go()`, `fair+ process go()`, and the shell command `step p` | Makes the instances of the class a process set. `step p` runs one PlusCal step of the process `p`. | `process`, `WF_vars`, `SF_vars` | [`units/u9a-process/`](../prototypes/use-to-tla/units/u9a-process/) |
| A call, inside a process step, of an operation that holds a label | Runs the callee as a procedure: it takes steps, it can block on an `await`, and it returns to the caller. | `procedure`, `call`, `return` | [`units/u9b-procedure/`](../prototypes/use-to-tla/units/u9b-procedure/) |
| `refines atomic` with `map C::a = e` lines | Checks each `step p` against the atomic reading of the processes, and refuses a step that breaks it. | `INSTANCE ... WITH`, `PROPERTY Refines` | [`units/u9c-refines/`](../prototypes/use-to-tla/units/u9c-refines/) |
| `p.oclIsEnabled()`, on an object whose class has a `process` operation | Returns true when some choice of branches and elements runs one step of `p` without a failure or a block, on a copy of the state. A done process gives false. It is an error while a call or a step is open. | `ENABLED` of the step action of process `p` | [`units/u7-enabled/`](../prototypes/use-to-tla/units/u7-enabled/) |
| `Map(K, V)`, `Map{k \|-> v, ...}`, `m->get(k)`, `m->keys()`, `m->put(k, v)` | A finite map. The shell prints its keys in order. A repeated literal key keeps its last value, and `put` adds or replaces a key. `get` on a missing key is undefined. `Map{}` and a comprehension are refused. | A TLA+ function. A literal is its pairs `k :> v` joined by `@@`, `put` is `(k :> v) @@ m`, `get` is `m[k]` guarded by `DOMAIN m`, and `keys` is `DOMAIN m` | [`units/u5-map/`](../prototypes/use-to-tla/units/u5-map/) |
| `s->functions(t)`, on two Sets | Returns the set of all total Maps from `s` to `t`. It is undefined when `s` or `t` holds an undefined element, and USE refuses more than 65536 maps. | `[s -> t]`, with `\E f \in [s -> t]`, `\A f \in [s -> t]` and `m \in [s -> t]` for `->exists`, `->forAll` and `->includes` | [`units/u6-functions/`](../prototypes/use-to-tla/units/u6-functions/) |
| `either S1 \| S2 end` and `with v in S do T end`, in a process step | `step p n m` names the branch of each `either` and the element of each `with`. A false `await` in the chosen branch or an empty range disables the step. | PlusCal `either` and `with`, TLA+ `\/` and `\E` | [`units/u4a-either/`](../prototypes/use-to-tla/units/u4a-either/) |

Three more unit folders change the translator, not the USE language:

- [`units/phase1/`](../prototypes/use-to-tla/units/phase1/) holds the briefs of the translator units S1 to S6: sequence operators, tuples and records, `UNION` and bags, macros, configuration annotations and a real-time bound probe.
- [`units/review-1/`](../prototypes/use-to-tla/units/review-1/) fixes the three weaknesses that the first blind review found (#195, #196 and #197). Since then, a call runs through an `await` that holds.
- [`units/u4b-choose/`](../prototypes/use-to-tla/units/u4b-choose/) writes `s->any(x | p)` on a Set or a Bag as a `CHOOSE` over the matches when exactly one element matches, and as `Undef` when none does. With several matches, USE and TLC may pick different elements, so TLC stops with an explicit error instead of a verdict.
- [`units/plugin-U1/`](../prototypes/use-to-tla/units/plugin-U1/) is the first unit of the production plugin under `TlaPlugin/`: the scaffold of its six components, its gate `TlaPlugin/gate.sh`, its claim harness and its two verification skills. It lowers no construct yet, so every model is refused with an explicit message.
- [`units/plugin-U2/`](../prototypes/use-to-tla/units/plugin-U2/) adds the plugin's self-model, `TlaPlugin/model/tla-plugin.use`. The component table, the architecture rule parameters, the port signatures and `RefusalCode.java` are generated from it, and `TlaPlugin/gate.sh` fails when a committed file differs from the generated one.
- [`units/plugin-U3/`](../prototypes/use-to-tla/units/plugin-U3/) lowers the settings steps of a USE model to TLA+: constants and assumes, Integer and Boolean attributes, operations made of SOIL steps, and invariants. Twelve handover claims compare TLC on the generated spec with USE, each with a broken variant. A call that fails in USE has no successor in TLA+. The formal skill `verify-tla-plugin-steps` compares every body of a stated scope.
- [`units/plugin-Guards/`](../prototypes/use-to-tla/units/plugin-Guards/) holds the plugin's code to its self-model. The model declares each component's effects and the shell's entries, and the build turns them into ArchUnit rules. Error Prone and Checkstyle refuse a dropped result, an unused variable and `@SuppressWarnings`. Three routes planted in real classes make the gate fail with a line that names the rule and the class. CI replays each plugin verification skill and fails a skill that is behind its covered code.
- [`units/plugin-U4/`](../prototypes/use-to-tla/units/plugin-U4/) lowers fairness and liveness to TLA+. A `fair` setting adds `WF` or `SF` to `Spec`, `angle` adds the property `[]<><<A>>_vars`, and a `property` setting becomes a TLC `PROPERTY`. TLC's temporal violations come back as `PropertyViolated`. Ten claims compare TLC on the generated spec with hand-written judges. The formal skill `verify-tla-plugin-liveness` compares TLC's verdict with a fair-cycle search on USE's state graph for 32 pairs of fairness and property.
- [`units/plugin-U5/`](../prototypes/use-to-tla/units/plugin-U5/) cuts the body of a `ConcurrentCalls` operation into TLA+ steps, with a program counter per call record. Labels, `goto`, a labelled `while` and `await` lower to steps. An unlabelled `while` that holds an `await` and an `await` in a nested block are refused with named codes. Nine claims compare TLC on the generated spec with hand-written PlusCal judges, and the gate shows `live=28`. The formal skill `verify-tla-plugin-labels` compares USE's states through blocked calls and `resume` with TLC's states on 92 cases.
- [`units/plugin-U6/`](../prototypes/use-to-tla/units/plugin-U6/) lowers a `process` operation to TLA+ processes, with a program counter per process, one action per step, process fairness and a terminating stutter. A process body that opens a step with an `await`, a process model with no `init` operation and a creation of a process after the initial state are refused with named codes. Nine claims compare TLC on the generated spec with hand-written PlusCal judges, and the gate shows `live=37`. The formal skill `verify-tla-plugin-process` compares USE's states under `step p1` and `step p2` with TLC's states on 30 cases. The USE fix that U6 needed is in [`units/use-U6pre/`](../prototypes/use-to-tla/units/use-U6pre/).
- [`units/plugin-U7/`](../prototypes/use-to-tla/units/plugin-U7/) lowers `either` and `with` in a process step, with the `await` that opens a branch or a body, and `any` as `AnyOf`. An `either` or a `with` outside a process step is refused with `CHOICE_OUTSIDE_PROCESS`, and a label or `goto` inside a choice is refused with a text that names the case. Claims compare TLC on the generated spec with hand-written PlusCal judges, and the gate shows `live=40`. The formal skill `verify-tla-plugin-process` compares USE's states under `step p1 c1 c2` and `step p2` with TLC's states on 51 cases.
- [`units/plugin-U8/`](../prototypes/use-to-tla/units/plugin-U8/) lowers a procedure call in a process step, with a stack of return points and a frame per procedure, so a call from a procedure, a call in a loop and a call in a branch lower to PlusCal procedure calls. A recursive procedure, a procedure with a result, a tail call and a procedure call inside an `either` branch or a `with` body are refused with named codes or a text that names the case. Claims compare TLC on the generated spec with hand-written PlusCal judges, and the gate shows `live=43`. The formal skill `verify-tla-plugin-process` compares USE's states under `step p1` and `step p2` with TLC's states on 78 cases.
- [`units/plugin-U9/`](../prototypes/use-to-tla/units/plugin-U9/) lowers a `refines atomic` map to `PROPERTY Refines`. The generated spec holds an atomic module `<Model>Atomic`, where each process body is one step, and an `Abs` instance of it through the map. A settings step, a call record and a creation step under `refines atomic` are refused with `REFINES_NON_PROCESS_STEP`, and a process body that is not straight is refused with a text that names the case. Claims compare TLC on the generated spec with hand-written TLA+ judges, and the gate shows `live=46`. The formal skill `verify-tla-plugin-refines` compares USE's refusal of a `step` under `refines atomic` with TLC's verdict on `Refines` on 12 cases.
- [`units/plugin-U10/`](../prototypes/use-to-tla/units/plugin-U10/) lowers `oclIsEnabled()` in an invariant to TLA+ `ENABLED` of the receiver's process action. It is accepted under and, or, not, implies, and `exists` or `forAll` over `allInstances()`. Anywhere else it is refused with `ENABLED_OUTSIDE_INVARIANT`, an invariant that reads a refused process with `ENABLED_OF_REFUSED_STEP`, and a receiver that is not a variable with `UNKNOWN_EXPRESSION`. Claims compare TLC on the generated spec with a hand-written PlusCal lock, and the gate shows `live=48`. The formal skill `verify-tla-plugin-process` compares USE's `oclIsEnabled()` with TLC's `ENABLED` in all 9 states of a lock and all 5 of a failing lock.
- [`units/plugin-U11/`](../prototypes/use-to-tla/units/plugin-U11/) lowers the standard OCL operations of `core.use` and `probe-query.use`: `if`, `let`, `allInstances`, `select`, `reject`, `collect` under `asSet`, ranges, `div`, `mod`, unary minus, `xor`, and the `size`, `first`, `last`, `union`, `intersection`, `includesAll`, `excludes`, `count`, `append` and `concat` rows. A query becomes a `RECURSIVE` operator that takes the state variables it reads, and `div` and `mod` go through `UseDiv` and `UseMod`. `Real` (`REAL_TYPE`), a bare `pow` (`BARE_POW`) and a `sortedBy` with a String key (`SORT_STRING_KEY`) are refused. Claims compare TLC on the generated spec with hand-written TLA+ judges, and the gate shows `live=62`. The formal skill `verify-tla-plugin-expr` compares USE's value with TLC's for 9502 expressions in 7 states. The self-model's spec moves to a later unit.
- [`units/plugin-U12/`](../prototypes/use-to-tla/units/plugin-U12/) lowers sequences (`subSequence`, `union`, `sortedBy`), tuples and `product`, bags as functions from element to count, maps (`put`, `get`, `keys`), `flatten`, `powerset` and `functions`, and the parameters of a settings step. `powerset()` of more than 16 elements and `functions()` of more than 65,536 maps stop TLC with USE's own limit message, which `tla -check` prints as `EVALUATION_ERROR`. A Map parameter is still refused with `MAP_PARAMETER`, and a Map comprehension stays with USE's parser. The gate shows `live=72`. The formal skill `verify-tla-plugin-expr` compares USE's value with TLC's for 12,097 expressions and each limit at the empty input, the limit and the limit plus one.
- [`units/plugin-U14/`](../prototypes/use-to-tla/units/plugin-U14/) makes every pass of `tla -check` print one scope line (the actions of `Next`, the operations left alone, the invariants and properties checked, and TLC's distinct and initial state counts), and refuses a run in which TLC explored only the initial states with `ONLY_INITIAL_STATES`.
- [`units/plugin-U15/`](../prototypes/use-to-tla/units/plugin-U15/) gives every outcome of `tla` its own `-q` exit status, writes `tla-verdict.json` with the model, the outcome and the status in the output folder, and adds `tla -check -timeout N`. USE gains `Log.error(String,int)` and the `-q` exit rule, and an explicit `exit` no longer turns a pass into exit 1 (#232).
- [`units/plugin-U16/`](../prototypes/use-to-tla/units/plugin-U16/) gives a model with constructs the plugin cannot translate a verdict on the slice it translates, with one status per element in `tla-verdict.json`, a partial pass (exit 3) when the run checked less than the model, and explicit refusals for an empty slice and for a deadlock or property verdict on a slice that lost a step.
- [`units/plugin-U18a/`](../prototypes/use-to-tla/units/plugin-U18a/) gives a Boolean parameter of a settings step the domain `{FALSE, TRUE, Undef}`, emits a step with a parameter as a step operator whose edges carry their arguments in declaration order, and replays each edge in USE with those arguments.
- [`units/plugin-I275/`](../prototypes/use-to-tla/units/plugin-I275/) ends every run of `tla` with an outcome, its exit status and `tla-verdict.json`, whatever a component throws (#275).
- [`units/plugin-I308/`](../prototypes/use-to-tla/units/plugin-I308/) closes the false passes on undefined values, refused queries, equalities between types and reserved names (#307 to #313, #240).
- [`units/plugin-I305/`](../prototypes/use-to-tla/units/plugin-I305/) binds the named context variables of an invariant, and stops the translation on a variable that nothing declares (#305).
- [`units/plugin-I299/`](../prototypes/use-to-tla/units/plugin-I299/) binds each repeated operand once, so that the generated spec grows linearly with an expression (#299).

The first translator, which compares invariants and SOIL operations with USE 7.5, is described in [`prototypes/use-to-tla/README.md`](../prototypes/use-to-tla/README.md).

## How a construct is judged

Each unit has a script `analysis/phase-s/run-<unit>.sh` that runs four checks:

1. The USE jar built from the fork runs a small model and records the states it reaches.
2. The translator writes the TLA+ spec of the same model, and TLC explores it.
3. TLC explores a TLA+ or PlusCal judge written by hand for the same model.
4. Broken variants of the spec or the judge must fail.

The unit passes when USE, the generated spec and the judge reach the same states, and every broken variant fails. One command reruns every check, in order:

```sh
prototypes/use-to-tla/ci/tla-ci.sh <out dir>
```

It needs `USE_FORK` (a checkout of the fork at `TLA+`), `USE_RELEASE` (an unpacked USE 7.5.0) and `TLA2TOOLS` (the path of `tla2tools.jar`). The `tla-prototype` job of `.github/workflows/pr.yml` runs it when a pull request's diff selects that check, and `.github/workflows/full.yml` runs it after each push to `TLA+`. A full run writes about 3.5 GB.

## What comes next

No unit of [`analysis/roadmap.md`](../prototypes/use-to-tla/analysis/roadmap.md) is left.

When a unit closes, it adds its row or line to this README. The check `prototypes/use-to-tla/ci/readme-units.py` fails when a folder under `prototypes/use-to-tla/units/` has no mention here.

## Where to start reading

- [`RESUME.md`](../prototypes/use-to-tla/RESUME.md) says where the work stands and how to set up a machine to rerun it.
- [`TLA-PROTOCOL.md`](../prototypes/use-to-tla/TLA-PROTOCOL.md) is the plan, with a box per step and its evidence. [`tla-protocol-log.tsv`](../prototypes/use-to-tla/tla-protocol-log.tsv) has one row per decision.
- The [unit folders](../prototypes/use-to-tla/units/) hold the spec, the claims and the evidence of each change.

Branch `TLA+` takes `develop` by a merge and is never rebased. Each change is one pull request to `TLA+`, even when it changes both USE and a plugin. Nothing from this work goes into `develop` until the owner decides.

## Credits

The original plugins come from the USE team at the University of Bremen. This fork builds on their work.

## License

The changes made in this repository after `3cc4e61` are licensed under GPL-3.0-or-later. The full text is in [LICENSE](LICENSE).
`git diff 3cc4e61 HEAD` shows these changes. A file added after `3cc4e61` is covered in full.

This grant does not cover upstream or third-party code:

- useocl/use_plugins declares no license. Its authors have not licensed its files, except the few that carry their own notice, and this repository grants no rights to them.
- The jars under `*/trunk/lib` keep their own licenses.

The following files are under the Eclipse Public License 1.0, which is not compatible with the GPL:

- `XMIHandler/trunk/src/org/tzi/use/plugins/xmihandler/utils/UMLResourcesUtil.java`.
- The EMF and UML2 jars in `XMIHandler/trunk/lib`.
- `ModelValidator/trunk/lib/org.sat4j.core.jar`, the Eclipse Foundation's build of SAT4J, which the ModelValidator build puts into the plugin jar. The build from sat4j.org is offered under the LGPL 2.1 or later and would remove the conflict.
