# Gap inventory: what USE must gain so that a TLA+ model derives from a USE model

This inventory answers the first question of `TLA-PROTOCOL.md`. For each of the 14 TLA+ notions in its reference list, it states what the USE language and the USE checker offer today, what the prototype translator does, and the smallest addition that would let a TLA+ spec derive from the model. The current USE is the starting point to transform, not the reference.

## How to read the evidence

Every claim carries one label.

- `[read: file:line]` is a line of source read for this inventory.
- `[measured: Pn]` is a run of USE 7.5.0, described in the section "Probes".
- `[inferred]` is a conclusion from read or measured facts, not checked directly.

Sources:

- USE is the fork, branch `develop` at commit `f00f23b`. Paths are short:
  - `grammars/` is `use-core/src/main/resources/grammars/`.
  - `mm/` is `use-core/src/main/java/org/tzi/use/uml/mm/`.
  - `sys/` is `use-core/src/main/java/org/tzi/use/uml/sys/`.
  - `gen/` is `use-core/src/main/java/org/tzi/use/gen/`.
  - `Shell.java` is `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java`.
- The prototype translator is `translator/plugin/src/org/tzi/use/plugin/tla/` on the prototype branch at commit `6a616ec`. `Ops.java` translates operations into a spec. `Translator.java` translates OCL expressions. `Settings.java` reads the environment file that the model does not express.

The cost classes are none, annotation, metamodel, grammar and evaluator. "Evaluator" covers any change to how the USE checker runs a model: `MSystem`, the SOIL statement classes, the call stack and the shell.

## Probes

All runs use `java -Djava.awt.headless=true -jar use-gui.jar -nogui -nr <model> <commands>` on the USE 7.5.0 release. The model `p1.use` has one class `Counter` with an attribute `n : Integer init: 0` annotated `@tla(bound="0..3")`, and the model itself annotated `@tla(module="Probe")`. It has these operations:

- `inc()`, annotated `@tla(atomic="false", fair="weak")`. Its body is `self.n := self.n + 1`. It has `pre notMax: self.n < 2` and `post grew: self.n = self.n@pre + 1`.
- `slow()`, whose body is `self.inc(); self.inc()`.
- `pick() : Integer = Set{1,2,3}->any(true)`.

It has `inv small: self.n <= 2` and `existential inv someZero: self.n = 0`.

- **P0.** This run comes from the brief and the protocol, not from this inventory. `!openter` on an operation with a SOIL body is refused: "is defined by a soil statement and cannot be entered with openter". For a contract-only operation, `openter` calls nest, and a crossing `opexit` closes the most recent call.
- **P1.** The model loads with all four annotations. `info model` prints them back unchanged. So USE accepts unknown annotations on the model, attributes and operations, and ignores them.
- **P1b.** The commands are `!new Counter('c')`, `!c.slow()` and `?c.n`, and the output is `-> 2`. A second `!c.slow()` prints "1 precondition in operation call Counter::inc(self:c) does not hold", then "Evaluation is paused". After `c` and `?c.n`, the output is `-> 2`. The whole outer call was rolled back.
- **P2.** `p2.use` is `p1.use` with `@tla(label="a")` placed before the first statement of `slow`'s body. Loading fails with "line 18:8 mismatched input '(' expecting 'end'".
- **P3.** First, `!new Counter('c')` and `check` give "2 invariants ..., 0 failures". Next, `!c.n := 5` succeeds although `inc` would refuse it, and `?c.n` gives `-> 5`. No error appears until `check`, which gives "2 failures". Last, `?Set{3,1,2}->any(true)` gives `-> 1`, and `?Set{1,2,3}->select(x | x > 1)->any(true)` gives `-> 2`.

## 1. Variables and state

1. **Language.** Classes, attributes and associations declare the state [read: grammars/base/USEBase.gpart:156-175, 240-256, 331]. SOIL local variables live only during a call [read: grammars/base/SoilBase.gpart:322-330].
2. **Checker.** `MSystem` holds one current `MSystemState` and one `VariableEnvironment` [read: sys/MSystem.java:91, 157].
3. **Translator.** The state is one record `st = [objs, cls, att, lnk]` plus `last`, the step that led to it [read: Ops.java:145, 230]. An attribute whose type is refused stays out of the state with a report row [read: Ops.java:122-131]. `Real`, tuples and `OclAny` are refused [read: Translator.java:123-130]. Qualified, derived and subset associations are refused [read: Translator.java:323-330].
4. **Addition.** None in the language and none in the checker. One option is in the translator: one TLA+ variable per attribute and per association instead of one record. This gives `UNCHANGED` a precise meaning for notion 9 [inferred].
5. **Derivation.** Each class `C` with pool `Pool_C` gives `C_a : [Pool_C -> Values \cup {Undef}]` for each attribute `a`. Each association gives a set of tuples. `objs` is the set of live objects [inferred].
6. **Cost.** None. The optional split touches 1 file, `Ops.java` [inferred].
7. **Probe.** A model with two classes and one association translates, and TLC reports the same number of distinct states for the record form and for the split form [inferred].
8. **Limits.** `Real` has no TLC counterpart [read: Translator.java:123]. Unbounded `Integer` and `String` need bounds, which come from outside the model (notion 14) [inferred].

## 2. Initial state, `Init`

1. **Language.** No construct declares an initial system state. `init:` on an attribute sets a value at object creation only [read: grammars/base/USEBase.gpart:248].
2. **Checker.** A new `MSystem` starts empty [read: sys/MSystem.java:157-159]. `reset` empties it again [read: Shell.java:402]. Any initial state is built by a command script outside the model [inferred].
3. **Translator.** `InitState` has no objects and every attribute is `Undef` [read: Ops.java:145]. Objects appear only through `step new` steps [read: Ops.java:461-466].
4. **Addition.** Language: an annotation on the model, `@tla(init="<operation>")`, which names a SOIL operation of a singleton class that builds the initial state. A dedicated `init` section with a SOIL block is the grammar alternative. Checker: run that block once after the model loads, in `Shell` and in `MSystem` [inferred].
5. **Derivation.** For a deterministic block, `Init == st = <state after the block>`, from the same statement translation as an action body. With notion 6, the block gives a set of states and `Init == st \in InitStates` [inferred].
6. **Cost.** Annotation and evaluator. About 3 files: `Shell.java`, `MSystem.java` and `Ops.java` [inferred].
7. **Probe.** An init block creates two objects and links them. TLC reports exactly 1 initial state, equal to USE's state after loading [inferred].
8. **Limits.** None [inferred].

## 3. Actions, guards and effects

1. **Language.** An operation has an OCL body, a SOIL body or no body, plus `pre` and `post` clauses [read: grammars/base/USEBase.gpart:299-303; mm/MOperation.java:79, 181].
2. **Checker.** A call checks the parameters and preconditions, pushes the call, runs the body, then checks the postconditions [read: sys/MSystem.java:514-550, 901-911; sys/soil/MObjectOperationCallStatement.java:102-150]. An undefined precondition counts as false [read: sys/MSystem.java:406-408]. A failed statement is undone with its inverse statement [read: sys/MSystem.java:1335-1344]. A nested precondition failure rolls back the whole outer call [measured: P1b]. A false precondition is an error that pauses evaluation, not a disabled step [measured: P1b].
3. **Translator.** Each settings step is a `Step_` action, `Pre_` is its guard, and a body is a function from a configuration to a configuration or to `Fail` [read: Ops.java:31-37, 456-515, 633, 659-673]. `Fail` disables the step, which matches USE's rollback [read: Ops.java:769-791]. Calls of SOIL operations inside a body are refused, as are `while`, `destroy`, `for` over a set and library calls [read: Ops.java:866-873, 885]. A contract-only operation never becomes a step [read: Ops.java:681-686].
4. **Addition.** Language: an annotation `@tla(action)` on an operation, instead of the `step call` settings directive [read: Settings.java:34]. Checker: a shell mode where a false precondition refuses the call silently, as a disabled action, instead of pausing [inferred]. Translator: inline the body of a called SOIL operation, without recursion [inferred].
5. **Derivation.** `Op(self, args) == Pre(st, self, args) /\ LET r == Body(st, self, args) IN r # Fail /\ st' = r.s`. `Next` is the disjunction of `\E self, args : Op(self, args)` over the actions [read: Ops.java:497-503].
6. **Cost.** Annotation and evaluator. About 3 files: `Shell.java`, `Ops.java` and `Settings.java` [inferred].
7. **Probe.** `slow()` from P1 becomes a step. TLC reaches `n = 2`, and from there no `slow` step is enabled, as USE's rollback shows [measured: P1b for USE; inferred for TLC].
8. **Limits.** A contract-only operation has no executable effect. TLC can take it as a step only as `\E st' \in BoundedStates : Post(st, st')`, which grows with the state space [inferred].

## 4. Step granularity: where an operation is cut, as PlusCal labels do

1. **Language.** SOIL has no label. The SOIL grammar has no `annotationSet` [read: grammars/base/SoilBase.gpart, no match]. An annotation before a SOIL statement is a parse error [measured: P2].
2. **Checker.** A shell `!` command is one statement that is executed and undone as a unit [read: sys/MSystem.java:1286, 1357]. A sequence runs its statements through recursive Java calls [read: sys/soil/MSequenceStatement.java:145]. `openter` and `opexit` split only a contract-only operation [read: parser/soil/ast/ASTEnterOperationStatement.java:72-78; measured: P0]. `step on` only pauses a script [read: Shell.java:404, 1428-1430].
3. **Translator.** The whole body is one step [read: Ops.java:31-37]. The `contract` directive gives `openter` and `opexit` traces, with no `Next` step [read: Settings.java:36-38].
4. **Addition.** Language: a `label L:` prefix on a SOIL statement, as a grammar rule in `stat` [read: grammars/base/SoilBase.gpart:48] and a `MLabelStatement` class in `sys/soil/`. Checker: a call that can stop at a label and resume. That needs a program counter and a frame of SOIL variables in `MOperationCall`, and an explicit continuation stack in place of the recursive `execute`. The shell needs a command that advances one call to its next label [inferred]. A smaller first step allows labels only in the top-level sequence of a body, so that the program counter is an index [inferred].
5. **Derivation.** As PlusCal: `pc[c]` per open call, and one action per segment between two labels. Each SOIL variable of the call becomes a field of the call's frame. Preconditions guard the first segment. Postconditions are checked when the last segment ends, against the state at entry [inferred].
6. **Cost.** Grammar, metamodel and evaluator. About 10 files: `SoilBase.gpart`, an AST class, `MLabelStatement`, `MStatement`, `MSequenceStatement`, `MWhileStatement`, `MOperationCall`, `MSystem`, `Shell.java` and `Ops.java` [inferred].
7. **Probe.** Two calls of `inc` with a label between the read and the write of `n` interleave. TLC finds the lost update `n = 1` after two calls. The transformed USE shell replays the same interleaving and reaches the same state [inferred].
8. **Limits.** USE rolls a failed call back. Once a call spans several steps, its earlier segments have already been seen by other calls, so rollback has no TLA+ counterpart. The new semantics must choose between a stuck call and a compensating step [inferred].

## 5. Concurrent processes or callers

1. **Language.** No process or active class. A protocol state machine gives an object a control state [read: grammars/base/USEBase.gpart:494-525]. Behavioural state machines are commented out [read: grammars/base/USEBase.gpart:498].
2. **Checker.** One call stack and one variable environment for the whole system [read: sys/MSystem.java:91, 100]. Contract-only calls nest, and a crossing `opexit` closes the most recent call [measured: P0].
3. **Translator.** Each step is a whole call on any live object, so concurrent callers interleave at call granularity [read: Ops.java:497-503]. Classes with a protocol state machine are refused [read: Ops.java:427, 622-624].
4. **Addition.** Language: an annotation `@tla(process)` on a class, or an `active` flag in `MClass` through the grammar, so that each instance runs one operation `run()`. Checker: one call stack and one variable frame stack per process in `MSystem`, and a shell command that names the process, such as `!as p <statement>` [inferred]. This depends on notion 4.
5. **Derivation.** `ProcSet == Pool_C`. `Next == \E p \in ProcSet : Seg_1(p) \/ ... \/ Seg_n(p)`, with `pc` and frames indexed by process [inferred].
6. **Cost.** Annotation or metamodel, plus evaluator. About 7 files: `MSystem`, `VariableEnvironment`, `MOperationCall`, the enter and exit statements, `Shell.java` and `Ops.java` [inferred].
7. **Probe.** Two process objects increment a shared counter with a label between read and write. TLC finds the race, and the transformed shell replays the same trace step by step [inferred].
8. **Limits.** The processes share the system state, which is the point. Their frames must not be shared, and today one `VariableEnvironment` holds all frames [read: sys/MSystem.java:91, 520] [inferred].

## 6. Non-determinism: choosing a value, choosing an action

1. **Language.** OCL `any` returns one element by a fixed rule [measured: P3]. SOIL has no choice statement [read: grammars/base/SoilBase.gpart:36-67]. ASSL, the snapshot generator language, has `Try` and `Any`, but in separate files outside the model [read: grammars/generator/Generator.gpart:285].
2. **Checker.** `any` gives the same answer on each run [measured: P3]. ASSL `Try` iterates over every element and backtracks [read: gen/assl/dynamics/GEvalInstrTry_Seq.java:66], but only during `gen start` [read: Shell.java:434].
3. **Translator.** The choice of an action is the disjunction of the settings steps [read: Ops.java:233]. The choice of an argument comes from the settings domains [read: Settings.java:28-32; Ops.java:529-541]. `any` on an unordered collection is refused [read: Translator.java:521-522]. A fresh object is picked with `CHOOSE` [read: Ops.java:890-899].
4. **Addition.** Language: a SOIL statement `choose x : T from e [where c];`, as a grammar rule and a `MChooseStatement` class. Checker: the shell takes the chosen value from the command or from a replay trace, and fails when no value satisfies `where`. Translator: the body becomes a relation, a set of next configurations, instead of a function [inferred].
5. **Derivation.** `\E x \in {v \in e : c} : <rest of the segment>`. Action choice is the `\/` of `Next` as today [inferred].
6. **Cost.** Grammar, metamodel and evaluator. About 5 files plus a redesign of `Ops.stmt`, from function to set [inferred].
7. **Probe.** `choose k : Integer from Set{1,2,3}` followed by `self.n := k`. TLC finds 3 successor states. The transformed USE replays each choice and reaches each of the 3 states [inferred].
8. **Limits.** Under the transformed semantics, a choice from an empty set is a disabled step. It is no longer an error [inferred].

## 7. Waiting on a condition, as `await` does

1. **Language.** None inside a body. A precondition is a condition at call entry only [read: grammars/base/USEBase.gpart:459-465].
2. **Checker.** A false precondition is an error and the call is rolled back [read: sys/MSystem.java:536-546; measured: P1b].
3. **Translator.** A precondition is a guard, so it acts as an `await` at call entry [read: Ops.java:633, 659-673].
4. **Addition.** Language: a SOIL statement `await e;`, which is meaningful only at a label (notion 4). Checker: a call whose `await` is false stays blocked at its label, and the shell lists it as blocked [inferred].
5. **Derivation.** The segment that starts at the `await` has `e` as a conjunct [inferred].
6. **Cost.** Grammar and evaluator. About 4 files once notion 4 exists [inferred].
7. **Probe.** A consumer process awaits `buffer->notEmpty()`. TLC reports no deadlock while a producer can run, and reports a deadlock when the producer is removed [inferred].
8. **Limits.** None beyond notion 4 [inferred].

## 8. Environment: what the outside world can do

1. **Language.** No declaration. The shell is the environment and may assign any attribute without a precondition [measured: P3].
2. **Checker.** Any `!` statement runs if it is well typed [measured: P3].
3. **Translator.** The settings file holds the environment: `step new C`, `step call C::op`, `domain T v...` and `param C::op p v...` [read: Settings.java:27-35]. The default makes every non-query operation a step [read: Settings.java:180-212].
4. **Addition.** Language: annotations on operations, `@tla(env)` for a step the world takes and `@tla(domain="0..2")` for argument values. Annotations are already accepted on operations [read: grammars/base/USEBase.gpart:267; measured: P1]. Parameters take no annotation today [read: grammars/base/USEBase.gpart:264-270], so a domain is named on the operation. Checker: an optional strict shell mode that refuses state changes other than declared steps [inferred].
5. **Derivation.** `Env == \E self \in Live_C, x \in Dom : Op(self, x)` as a disjunct of `Next` [inferred].
6. **Cost.** Annotation. About 3 files: `Settings.java`, `Ops.java` and `Shell.java` [inferred].
7. **Probe.** A model whose environment steps are declared by annotations only gives the same spec as the same model with today's settings file. A `diff` of the two outputs is empty [inferred].
8. **Limits.** The bounds of the domains are a choice about the model check, not about the system, and stay outside or in annotations [inferred].

## 9. Stuttering and frame: what an action does not change

1. **Language.** A SOIL body changes only what it assigns [inferred]. A postcondition states no frame, so a contract-only operation allows any other change [inferred].
2. **Checker.** Each statement result records its state difference [read: sys/MSystem.java:1332]. Nothing checks a frame for a contract-only operation [inferred].
3. **Translator.** `Spec == Init /\ [][Next]_vars`, so stuttering is allowed [read: Ops.java:234]. Updates use `EXCEPT` and keep the rest [read: Ops.java:829-831, 860]. Contract-only operations are refused as steps [read: Ops.java:681-686].
4. **Addition.** Language: an annotation `@tla(modifies="n, items")` on an operation. Checker: at `opexit`, compare the state at entry with the current state, and fail on a change outside the declared features. The comparison goes next to `assertPostConditions` [read: sys/MSystem.java:901] [inferred].
5. **Derivation.** `Post(st, st') /\ UNCHANGED <<other variables>>`, with the per-feature variables of notion 1. Stuttering needs nothing [inferred].
6. **Cost.** Annotation and evaluator. About 3 files: `MSystem`, `MOperationCall` and `Ops.java` [inferred].
7. **Probe.** A contract-only operation with `modifies="n"` and `post: n > n@pre`. USE rejects an `opexit` that also changed another attribute. TLC enumerates the successors that change only `n` [inferred].
8. **Limits.** The successors of a contract still need a bounded domain for each modified feature [inferred].

## 10. Weak and strong fairness

1. **Language.** No construct. The grammars contain no `fair` keyword [read: grammars/*/*.gpart, no match]. An annotation such as `@tla(fair="weak")` is accepted and ignored [measured: P1].
2. **Checker.** Nothing. A finite run cannot show that a fairness condition is violated [inferred].
3. **Translator.** No `WF_` or `SF_` [read: Ops.java:234].
4. **Addition.** Language: the annotation `@tla(fair="weak"|"strong")` on an operation, or on a process class from notion 5. Checker: nothing [inferred].
5. **Derivation.** `Spec == Init /\ [][Next]_vars /\ WF_vars(\E self, args : Op(self, args))` for each annotated operation, with `SF_` for strong. With processes, the formula is `\A p \in ProcSet : WF_vars(Proc(p))` [inferred].
6. **Cost.** Annotation. 1 file: `Ops.java` [inferred].
7. **Probe.** With `fair="weak"` on `inc`, TLC proves `<>(n = 2)`. Without it, TLC gives a stuttering counterexample [inferred].
8. **Limits.** The USE checker cannot judge fairness. TLC is the only judge [inferred].

## 11. Temporal properties: always, eventually, leads-to

1. **Language.** OCL speaks of one state, or of two states with `@pre` in a postcondition [read: grammars/base/OCLBase.gpart:279]. No temporal operator exists [read: grammars/*/*.gpart, no match for `always` or `eventually`].
2. **Checker.** Nothing [inferred].
3. **Translator.** Nothing. Only invariants and postconditions become checks [read: Ops.java:190-226].
4. **Addition.** Language: a new constraint kind, `context C temporal name: always(e)`, with the operators `always`, `eventually` and `leadsTo` over OCL state predicates. This needs a grammar rule next to `invariantClause` [read: grammars/base/USEBase.gpart:431-436] and a `MTemporalProperty` class in `mm/`. Checker: type-check the state predicates. A finite-trace verdict on a shell session is possible for `always` and for "eventually, within this trace" only [inferred].
5. **Derivation.** `PROPERTY Prop_name` with `Prop_name == [](E(st))`, `<>(E(st))` or `E1(st) ~> E2(st)`. The existing `Translator` translates each predicate [inferred].
6. **Cost.** Grammar and metamodel, plus evaluator for the finite-trace verdict. About 5 files [inferred].
7. **Probe.** `leadsTo(n = 0, n = 2)` holds under the fairness of notion 10 and fails without it. TLC gives these two verdicts, and a hand-written TLA+ spec gives the same two [inferred].
8. **Limits.** A liveness verdict needs infinite behaviours. USE can only report on finite traces, so TLC is the judge [inferred].

## 12. Invariants and safety properties

1. **Language.** `inv` and `existential inv` clauses, and association multiplicities [read: grammars/base/USEBase.gpart:431-436, 376-392; mm/MClassInvariant.java:78].
2. **Checker.** `check` evaluates the structure and the invariants on demand [read: Shell.java:376; sys/MSystemState.java:1553, 1785]. A step that breaks an invariant is not reported until `check` runs [measured: P3].
3. **Translator.** Each invariant gives `Inv_` and each multiplicity gives a check. Postconditions become invariants over `(last.pre, st)` [read: Ops.java:190-226, 370-399]. The `invariants every-state | after-calls | after C::op` directive sets where they must hold [read: Settings.java:39-41; Ops.java:357-366]. The translator never names existential invariants. It reads the flagged expression that USE's `check` computes [read: Translator.java:189-193], which may cover the existential case [inferred, not checked].
4. **Addition.** Language: an annotation `@tla(holds="after-calls")` on an invariant clause. Invariant clauses already accept annotations [read: grammars/base/USEBase.gpart:433]. Checker: an option to run `check` after each `!` statement, in `Shell` [inferred].
5. **Derivation.** `INVARIANT Inv_name` in the TLC configuration, guarded as `mark()` does today [read: Ops.java:297-305, 357-366].
6. **Cost.** Annotation. About 2 files: `Shell.java` and `Ops.java` [inferred].
7. **Probe.** P3's `!c.n := 5` as a declared environment step. TLC reports `Inv_Counter_small` violated, and the transformed shell reports it on the same step [inferred].
8. **Limits.** With labels from notion 4, the states inside a call become visible. An invariant that held only between calls then fails, so each invariant needs `holds` [inferred].

## 13. Refinement mapping between two model levels

1. **Language.** No relation between two models. `import` exists [read: grammars/base/USEBase.gpart:16].
2. **Checker.** Nothing [inferred].
3. **Translator.** Nothing [inferred].
4. **Addition.** Two variants exist.
   - Variant A, an annotation only. `@tla(refines="A")` on the concrete model, and `@tla(maps="<OCL expression>")` on each abstract feature, which is written as a derived attribute of the concrete model [read: grammars/base/USEBase.gpart:246]. TLC is the only judge.
   - Variant B, grammar, metamodel and evaluator. A `refines A` clause with a mapping section. The checker computes the abstract state after each concrete step and checks that it is an abstract step or a stutter. That check needs abstract actions as relations, from notion 6 [inferred].
5. **Derivation.** `Abs == INSTANCE A WITH a_vars <- Map(st)` and `PROPERTY Abs!Spec` [inferred].
6. **Cost.** Variant A is annotation, about 2 files. Variant B is grammar, metamodel and evaluator, 8 files or more [inferred].
7. **Probe.** A two-step concrete counter refines a one-step abstract counter. TLC accepts the mapping, and rejects a mapping that skips a value [inferred].
8. **Limits.** Objects of the two levels live in different pools, so object identity must be mapped by hand. Fairness of the abstract spec must follow from the concrete fairness [inferred].

## 14. Constants, bounds, model values and symmetry

1. **Language.** No constant, and no class-level attribute [read: grammars/*/*.gpart, no match for `constant` or `static`]. Enumerations give finite sets [read: grammars/base/USEBase.gpart:78-81]. Annotations on attributes are accepted and ignored [measured: P1].
2. **Checker.** `Integer` is unbounded, and `new` creates objects without a limit [inferred].
3. **Translator.** Object pools are model values, `CONSTANTS O_C1, ...` [read: Ops.java:98-113]. `bound` limits the explored states [read: Ops.java:569-579]. `symmetry` emits `Permutations` and `SYMMETRY Sym` [read: Ops.java:303, 308-311]. All of these come from the settings file [read: Settings.java:27-46].
4. **Addition.** Language: annotations `@tla(objects="3", symmetry="true")` on a class and `@tla(bound="0..3")` on an attribute. A named constant is a derived attribute of a singleton class, or `@tla(constant="N")` on the model. Checker: refuse a `new` beyond the pool size, and an assignment outside the bound, in a strict shell mode [inferred].
5. **Derivation.** `CONSTANTS`, `Pool_C`, a `CONSTRAINT` for bounds and `SYMMETRY` in the TLC configuration, as today [read: Ops.java:297-305].
6. **Cost.** Annotation, plus a small evaluator change for the strict mode. About 3 files [inferred].
7. **Probe.** The P1 model with `@tla(bound="0..3")` gives the same TLC state count as today's `bound Integer 0..3` directive [inferred].
8. **Limits.** Bounds are a choice of the check, not of the system. Symmetry is sound only if no invariant or property tells pool objects apart. Today `any` follows a fixed order [measured: P3], so `any` would break symmetry, and TLC does not check this [inferred].

## Ranking

The table orders the notions by risk, which is the chance that the addition cannot be made faithful. Within one risk level, it orders them by cost.

| Rank | Notion | Risk | Cost class | Files |
|---|---|---|---|---|
| 1 | 4. Step granularity | high | grammar, metamodel, evaluator | about 10 |
| 2 | 5. Processes | high | annotation or metamodel, evaluator | about 7 |
| 3 | 13. Refinement | high | annotation (A) or grammar, metamodel, evaluator (B) | 2 or 8 or more |
| 4 | 7. Await | medium | grammar, evaluator, after notion 4 | about 4 |
| 5 | 11. Temporal properties | medium | grammar, metamodel, evaluator | about 5 |
| 6 | 6. Non-determinism | medium | grammar, metamodel, evaluator, translator redesign | about 5 |
| 7 | 9. Frame of contract operations | medium | annotation, evaluator | about 3 |
| 8 | 3. Actions and guards | low to medium | annotation, evaluator | about 3 |
| 9 | 14. Constants, bounds, symmetry | low to medium | annotation, evaluator | about 3 |
| 10 | 10. Fairness | low | annotation | 1 |
| 11 | 12. Invariants | low | annotation | about 2 |
| 12 | 8. Environment | low | annotation | about 3 |
| 13 | 2. Init | low | annotation, evaluator | about 3 |
| 14 | 1. Variables and state | low | none | 0 or 1 |

The three riskiest unknowns:

1. It is not known whether SOIL execution, which runs through recursive Java calls, can stop at a label and resume without a rewrite to a small-step interpreter. It is also not known what rollback means once a call spans several steps.
2. It is not known whether the single call stack and the single variable environment can split per process without breaking `openter`, `opexit`, the PPC handlers and the GUI.
3. It is not known how objects of two pools map to each other in a refinement mapping, and whether abstract fairness follows from concrete fairness.

The notions found in this inventory do not extend the reference list. TLC's deadlock check comes free once a false precondition disables a step, which is the change in notion 3 [inferred].
