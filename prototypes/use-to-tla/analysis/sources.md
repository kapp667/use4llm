# Terms and neighbouring work for a USE notation that derives TLA+

This file is the `reframe` step of `TLA-PROTOCOL.md`. It names the expert terms for the work, the neighbouring fields that solved the same problem, and what each one suggests for the USE notation. Numbers in brackets, such as [4], point to the 14 notions in the reference list of `TLA-PROTOCOL.md`.

Every link below was opened, and the cited file uses the term as described. GitHub files were read through `raw.githubusercontent.com` or a shallow clone of the repository. A claim marked *from memory* could not be checked during this pass, because its source host did not answer.

## Which problem this is

The description can name three problems.

| Problem | Term | Sign that tells it apart |
|---|---|---|
| Translate existing USE models to TLA+ | model transformation with a stated correspondence | The USE language does not change. Only a translator is written. |
| Extend the USE language so a model can state what TLA+ needs | surface syntax for TLA, as PlusCal and Quint are | New keywords enter the USE grammar and metamodel. |
| Check temporal properties of USE models inside USE | filmstripping, bounded temporal model finding | The checker is the ModelValidator. TLC is not used. |

This file treats the second problem. `TLA-PROTOCOL.md` makes USE the object to transform and asks which notation would state step granularity, concurrency, nondeterminism, environment, fairness, and temporal properties. The first problem becomes the derivation rule of each addition. The third problem is the closest prior work from the USE group, so it appears below as a neighbouring field.

## 1. Terms, ranked by how much each changes the notation

### 1.1 Label, the atomic step [3] [4] [9]

A label in PlusCal marks where a step starts. Everything from one label to the next executes as one atomic TLA+ action. In `Bakery.tla` each label (`ncs`, `e1`, `w1`, `cs`) becomes an action such as `e1(self) == /\ pc[self] = "e1" /\ ...`.

- Source: [tlaplus/Examples, Bakery.tla](https://github.com/tlaplus/Examples/blob/master/specifications/Bakery-Boulangerie/Bakery.tla), lines 61 to 100 for the algorithm and 105 to 202 for its translation.
- For USE: a label inside a SOIL operation body says where the body is cut into steps. A body with no label keeps the current USE meaning: one call is one step. The derivation then makes one TLA+ action per labelled segment.
- Ask an agent for: "List the SOIL statement classes that would need a label rule, and the smallest grammar change that adds `label:` before a statement."

### 1.2 Process, `self` and the program counter `pc` [1] [5]

A PlusCal `process (p \in Procs)` declares a set of concurrent callers. Inside it, `self` names the current one. The translation adds a variable `pc`, a function from process to label, that records where each process stands.

- Source: Bakery.tla, line 62 (`fair process (p \in Procs)`) and line 119 (`pc = [self \in ProcSet |-> "ncs"]`).
- PlusCal also has `procedure`, `call` and `return`. The parser accepts them in [ParseAlgorithm.java](https://github.com/tlaplus/tlaplus/blob/master/tlatools/org.lamport.tlatools/src/pcal/ParseAlgorithm.java), lines 352, 1110 and 1111. The translation keeps a per-process call stack in a variable `stack` (*from memory*).
- For USE: a process is the caller of an operation. A USE model needs a way to declare the set of callers, such as a class marked as active or a declared set of client identities. Once a body has labels, each caller needs its own `pc` and its own call stack, because USE operations call each other.
- Ask an agent for: "Show how `MSystem` stores the call stack today, and what it would take to keep one stack per declared caller."

### 1.3 Guard, enabling condition, and `await` [3] [7]

A guard is the part of an action that must hold for the action to take place. When no guard holds, the action is disabled and nothing happens. It is not an error. PlusCal writes a guard inside a body as `await P`. Event-B writes the guards of an event after `where`.

- Sources: Bakery.tla, lines 89 and 90 (`await ~ flag[nxt]`). [controlling-cars-on-a-bridge, C1.txt](https://github.com/jskri/controlling-cars-on-a-bridge/blob/main/eventb/txt/C1.txt), lines 84 to 95 (`where @g0 a > 0 then @a0 a ≔ a−1`).
- For USE: today a failed `pre` condition is a reported violation. In the derived TLA+ it must become a guard, so that the call is not enabled. The notation must say which reading holds. One option is to keep `pre` as a checked contract and add a separate `guard` or `await` clause.
- Ask an agent for: "Find where USE evaluates `pre` conditions, and list what changes if a false `pre` disables the call instead of reporting a failure."

### 1.4 Nondeterministic choice [6] [8]

A specification may choose a value or an action without saying how. PlusCal writes `either { ... } or { ... }` for a choice of branch and `with (i \in S) { ... }` for a choice of value. Quint writes `nondet x = S.oneOf()` and `any { A, B }`. Its README says that nondeterminism and temporal formulas "allow concise specification of protocol environments such as networks, faults, and time".

- Sources: Bakery.tla, lines 65 to 82. [Quint README](https://github.com/informalsystems/quint/blob/main/quint/README.md), the `bank` example (`action step` with `nondet` and `any`) and the "Motivation" section.
- For USE: SOIL has no choice statement. The derivation can already treat the choice of operation and of its arguments as nondeterministic. `Next` becomes "some caller calls some operation with some arguments", as in Quint's `step`. Choice inside a body needs a new statement, such as `either` or `with`. The environment [8] is then a set of operations that no declared caller owns and that may fire at any step.
- Ask an agent for: "Write the derived `Next` for a USE model with two classes and three operations, with argument domains bounded by the model's constants."

### 1.5 Stuttering step and frame condition [2] [9]

A stuttering step changes no variable. TLA+ specifications have the form `Init /\ [][Next]_vars`, which allows such steps. Each action states what it leaves alone with `UNCHANGED`.

- Source: Bakery.tla, line 201 (`Spec == /\ Init /\ [][Next]_vars`) and line 123 (`UNCHANGED << num, flag, unchecked, max, nxt >>`).
- For USE: SOIL leaves every attribute and link it does not assign unchanged. The derivation can compute the `UNCHANGED` list per action from the assignments in each segment. USE runs end, but TLA+ behaviours are infinite. The derived spec must allow stuttering after the last call. The Electrum tutorial raises the same point. It says that a terminating system "must still ensure traces are infinite".
- Ask an agent for: "For each SOIL statement, state which variables of the derived spec it can change. Mark the statements whose effect is not known statically, such as `new` and `destroy`."

### 1.6 Weak and strong fairness [10]

Weak fairness `WF_vars(A)` says that an action continuously enabled from some point on eventually takes place. Strong fairness `SF_vars(A)` says the same for an action enabled infinitely often. PlusCal writes `fair process` for weak fairness and `fair+` for strong fairness. A label followed by `-`, such as `ncs:-`, removes that step from the fairness condition.

- Sources: Bakery.tla, lines 62 and 64, and line 202 (`WF_vars((pc[self] # "ncs") /\ p(self))`). ParseAlgorithm.java, lines 358 to 381 for `fair` and `fair +`, lines 1030 to 1045 for the `+` and `-` label modifiers. [Quint language manual](https://github.com/informalsystems/quint/blob/main/docs/content/docs/lang.md), section "Fairness" (`weakFair(A, e)`, `strongFair(A, e)`).
- For USE: fairness is a property of a caller or of an operation, not of the state. The notation could add `fair` and `fair+` modifiers on a declared caller or on an operation, plus a `-` marker on a label that may stall forever.

### 1.7 Temporal property and leads-to [11] [12]

A temporal property is true or false of a whole behaviour, not of one state. `[]P` is "always P", `<>P` is "eventually P", and `P ~> Q` is "P leads to Q". An invariant is the special case `[]P` with P a state predicate.

- Sources: Bakery.tla, lines 494 and 495 (`StarvationFree == \A i \in Procs : Trying(i) ~> InCS(i)`). TOCL, an OCL extension by Ziemann and Gogolla, adds `next`, `always`, `sometime` and past forms to OCL. The TOCL+ paper describes it and cites it as "OCL Extended with Temporal Logic", PSI 2003 ([TOCL+ paper, PDF](https://github.com/qbert000/TOCL-_paper/blob/main/TOCL%2B/2025rivf_tocl_long_version.pdf), section II and reference 5).
- For USE: USE already has `inv` for [12]. A new constraint kind, such as `temporal` or `property`, can hold TOCL-style formulas over OCL state expressions. The derivation maps `always` to `[]`, `sometime` to `<>`, and `next` to a primed expression.

### 1.8 Modes, or levels of a formula [3] [11] [12]

TLA+ formulas have levels: constant, state, action, and temporal. Quint makes these levels explicit as "modes" and refuses to mix action mode with temporal mode.

- Source: Quint language manual, section "Modes": "action mode and temporal mode are incomparable. This is intentional: We do not want to mix actions with temporal formulas."
- For USE: USE already separates OCL query operations, which read the state, from SOIL operations, which change it. That split matches the state and action levels. A temporal level on top gives the type checker a rule that matches TLA+: temporal operators may wrap state expressions only, never a SOIL call.

### 1.9 Flexible and rigid variables [1] [14]

Only some parts of the state change over time. Electrum, a temporal extension of Alloy, marks them with the keyword `var`. A primed expression such as `elected'` denotes its value in the next state.

- Source: [Electrum tutorial](https://github.com/haslab/Electrum/wiki/Tutorial), items 1 to 3 of the introduction and the `var sig elected` example.
- For USE: attributes and associations that no operation assigns become TLA+ `CONSTANTS` or definitions, not variables. The derivation can infer this from the SOIL bodies. An explicit marker, such as `frozen`, would let USE check that inference.

### 1.10 Model values and symmetry [14]

A model value is an uninterpreted constant that TLC compares only for equality. When the elements of a set of model values are interchangeable, a symmetry set lets TLC explore one state per class of permutations.

- Source: [MCGermanData.cfg](https://github.com/tlaplus/Examples/blob/master/specifications/GermanProtocol/MCGermanData.cfg), lines 8 to 12 (`NODE = {n1, n2}`), and [MCGermanData.tla](https://github.com/tlaplus/Examples/blob/master/specifications/GermanProtocol/MCGermanData.tla), line 6 (`Symmetry == Permutations(NODE) \union Permutations(DATA)`).
- For USE: object identities of one class are interchangeable model values. The bound on each class, which the ModelValidator already reads from its configuration, becomes the set of model values. `new` picks an unused value from the pool, which is a nondeterministic choice [6] and keeps the symmetry. TLC can miss liveness violations under symmetry (*from memory*), so [10] and [11] checks may need to run without it.

### 1.11 Refinement mapping [13]

A refinement mapping expresses the variables of an abstract spec as functions of the variables of a concrete spec. The concrete spec then implies the abstract one.

- Sources: [Peterson.tla](https://github.com/tlaplus/Examples/blob/master/specifications/locks_auxiliary_vars/Peterson.tla), lines 98 to 109 (`pc_translation` maps the labels `a1`, `a2` and `a3` to the abstract label `l1`) and line 156 (`THEOREM Refinement == Spec => L!Spec`). The Event-B model C1.txt, line 17 (`refines C0`), line 56 (`variant`) and line 84 (`convergent event`).
- For USE: a USE model with an atomic operation can be the abstract level, and the same model with a labelled body can be the concrete level. The mapping sends every intermediate label to "not yet called" or "done". USE has no notation for this mapping. It would be a new top-level declaration between two models.

### 1.12 Trace validation [3] [4]

Trace validation checks that a log of a real run is a behaviour of the spec. TLC reads the log, constrains each step to match one log line, and reports whether the whole log was accepted.

- Sources: [EWD998ChanTrace.tla](https://github.com/tlaplus/Examples/blob/master/specifications/ewd998/EWD998ChanTrace.tla), definitions `TraceLog`, `TraceSpec` and `TraceAccepted`. [EWD998ChanTrace.md](https://github.com/tlaplus/Examples/blob/master/specifications/ewd998/EWD998ChanTrace.md), section "Trace Validation", which notes that a partial log, missing variables or states, makes the mapping harder.
- For USE: a SOIL script run in the USE shell is a trace. Logging each state change of the transformed USE and replaying the log against the derived spec gives the third check of `TLA-PROTOCOL.md`, "agrees step by step", without writing a second checker.

## 2. Neighbouring fields

### 2.1 Surface languages that compile to TLA: PlusCal and Quint

- What carries over: both are the same shape as the target. A friendlier notation has a fixed translation to TLA, and its semantics is defined by that translation. PlusCal gives the step constructs (labels, `await`, `either`, `with`, processes, procedures, fairness modifiers). Quint gives the separation of modes and the `nondet` and `any` forms for an open environment.
- Where the analogy breaks: neither language has classes, associations, object creation, or OCL. PlusCal variables hold plain TLA+ values, and its processes are fixed at start. In USE, objects are created and destroyed, and an operation is called from outside, not run as a loop.
- Terms that come back: 1.1, 1.2, 1.3, 1.4, 1.6, 1.8.
- A published UML to TLA+ tool exists for state machines, not for class models with operations. [upml](https://github.com/melintea/upml) converts a subset of UML state machines to Promela and to TLA+. Its [TLA page](https://github.com/melintea/upml/blob/HEAD/doc/upml/tla.md) says that it had to add `AllTransitionsVisited` and `MaxEventsReached` temporal properties by hand.

### 2.2 B and Event-B, with TLC4B and Rodin

- What carries over: a B machine is a class-like unit with state, invariant, and operations. [TLC4B](https://github.com/hhu-stups/tlc4b) translates B to TLA+ so that TLC can check B models from ProB. Its README says TLC "can check LTL properties with fairness". The translation is described by Hansen and Leuschel, "Translating B to TLA+ for validation with TLC", Sci. Comput. Program. 131, 2016. That paper is cited in the README. Its content is *from memory*. It maps each operation to an action, maps `ANY` parameters to an existential quantifier, and infers TLA+ types from B typing.
- Where the analogy breaks: Event-B events are atomic, as USE operations are today. Event-B does not cut an event into steps. It refines one abstract event into several concrete events over new variables, and new concrete events refine `skip` (*from memory*). Convergent events with a `variant` prove that the new events cannot run forever (C1.txt, lines 56 and 84).
- Terms that come back: 1.3, 1.4, 1.11. This field offers the main alternative to labels. Granularity [4] can come from refinement between two USE models instead of from labels in one body. Section 3 of the design phase should compare the two.

### 2.3 Temporal relational modelling: Electrum, Alloy 6, TOCL and filmstripping

- What carries over: Electrum adds `var`, primed expressions, and past and future LTL operators to a relational language. It is analysed by bounded model finding on Kodkod, the same engine family as the USE ModelValidator (Electrum README). Alloy 6 merged Electrum (*from memory*). In the USE group, filmstripping turns a UML/OCL model with operations into a model with invariants only, whose instances are sequences of snapshots. The ModelValidator can then check it. The TOCL+ paper builds on that and adds `isCalled` and `becomesTrue` events to OCL (TOCL+ paper, sections I and II.B, references 6 and 18).
- Where the analogy breaks: these tools search bounded traces. TLC explores the full state space of a finite model. They have no processes and no built-in fairness. The Electrum tutorial writes a `progress` predicate by hand to rule out runs where nothing happens.
- Terms that come back: 1.5, 1.7, 1.9. The temporal operators that users of USE already know come from this field, so the USE notation for [11] should start from TOCL syntax, not from TLA+ syntax.

## 3. What the description does not mention

- **Guard or error.** TLC reports a deadlock when no action is enabled. If a false `pre` disables a call, a USE model with tight preconditions deadlocks in TLC, whereas USE would only report a failed call. The semantics of `pre` must be chosen before anything else (1.3).
- **Assignments within one step.** SOIL statements in a body run in sequence, and a later statement reads the value an earlier one wrote. A TLA+ action reads the old state and defines the new one. PlusCal restricts each variable to one assignment per label (*from memory*). The derivation must compose the sequential statements of each segment into one action, or impose the same restriction.
- **Invariants at intermediate states.** Once a body has labels, TLC checks invariants in the states between two labels of one call. USE checks invariants only when asked, after whole commands. The notation must say which invariants must hold mid-operation.
- **A finite universe of objects.** `new` and `destroy` need a bounded pool of model values and an "alive" set (1.10). Unbounded creation has no TLC model.
- **Nested calls.** A labelled operation that calls another labelled operation needs a per-caller stack (1.2). That stack enters the state and grows the state space.
- **Cost of liveness.** Fairness and temporal checks [10] [11] cost far more in TLC than invariant checks and may not combine with symmetry (1.10).

## 4. The description, rewritten

USE is the base for a surface syntax for TLA, in the way that PlusCal and Quint are. A USE model already defines the state, which is the set of variables of the derived spec: attributes, links, and the set of alive objects drawn from a bounded pool of model values with symmetry. It also defines the initial state and a set of actions, one per SOIL operation. The transformed USE adds what TLA+ needs and USE lacks:

- labels that cut an operation body into atomic steps, with a program counter and a call stack per caller;
- declared callers (processes) and environment operations;
- guards that disable a call instead of reporting it as failed;
- choice statements for values and branches;
- weak and strong fairness modifiers on callers, operations, and labels;
- a temporal constraint kind in TOCL syntax, kept apart from SOIL by a mode rule;
- a refinement declaration that maps a labelled model onto its atomic version.

Each addition comes with a derivation rule to TLA+, and frame conditions (`UNCHANGED`) and stuttering are computed, not written. TLC judges the derived spec. A hand-written PlusCal probe gives the independent reference. Trace validation of transformed USE runs against the derived spec gives the step-by-step agreement check.

## Hosts that did not answer during this pass

`lamport.azurewebsites.net`, `arxiv.org`, `learntla.com`, `alloytools.org`, `wiki.event-b.org`, `prob.hhu.de`, `dblp.org`, `doi.org`, and `link.springer.com`. All sources above come from GitHub repositories.
