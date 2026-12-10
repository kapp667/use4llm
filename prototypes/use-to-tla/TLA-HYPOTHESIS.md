# The TLA+ hypothesis: where it stood on 2026-11-28

This note keeps the conclusions of one working session on the prototype. It keeps the conclusions, not the scratch files, which were not kept. Every claim carries a label:

- **measured**: a run made that day, by the session or by an agent it started;
- **read**: a cited file, with its line where the line matters;
- **inferred**: reasoning;
- **from memory**: general knowledge that was not checked.

`TLA-PROTOCOL.md` continues this work. Its first measurement corrects one point of this note: USE 7.5 refuses `openter` on an operation with a SOIL body. The rows of this note that rely on that route are marked below.

## The question

The use4llm fork exists to give an LLM formal verification tools, in a flow where the USE model, the implementation and later model updates stay linked. The ModelValidator already checks states. The question is whether the fork can extend USE with the notation a model needs to translate faithfully to TLA+, and what TLA+ would add then.

## Short answer

It is feasible, with two caveats.

- Part of what TLA+ needs must be written by the model's author and can never be inferred from the model. One example is where the real code splits an operation into several steps.
- Fidelity can only be shown if the fork's USE can execute the new notation itself. That is the main unknown.

## What the translation already does

- State, OCL invariants, pre and postconditions and a subset of SOIL translate with no disagreement with USE: 357 distinct invariants in 37 models, 0 disagreements. The figure comes from an earlier run of `translator/all.sh`, which was not rerun on 2026-11-28 (read, `translator/results/evidence.tsv` and `REPORT.md:283`).
- Each SOIL operation call becomes one atomic step, `Spec == Init /\ [][Next]_vars`, with no fairness (read, `Ops.java:234`). TLC tries whole calls in every order, never parts of a call.

## What the experiments of 2026-11-28 showed

### 1. The defects TLA+ finds best sit between two steps

A uniqueness precondition was added to `birth` in civstat. The generated spec, one step per call, finds no error in 385 distinct states. A hand-written spec where each call checks the name and then writes it, in two steps, breaks `NameIsUnique` with a 5-state counterexample (measured). The same holds for `marry` in a hand-written spec: no error in one step, `MultHusband` broken in two (measured).

### 2. USE alone shows the prototype's headline defect

The duplicate name that the README credits to TLC shows up in USE with four commands: create two persons, two `birth('Ada', #female)` calls, then `check`. USE answers `Person::nameIsUnique: FAILED` (measured). TLC only adds the automatic search for the call sequence.

### 3. TLC does what Filmstrip with the ModelValidator does not

- The shell's `filmstrip` command forces the transformation variant that produces redefined role ends (read, `TransformIntoFilmstripCommand.java` in the FilmstripTransformation plugin). The ModelValidator then rejects any navigation to a redefined end through its old name, with `Cannot find attribute ...`. A model of a few lines reproduces it (measured). The agent that read the source reports that the variants the ModelValidator accepts are offered only in the GUI. That was not rechecked.
- Filmstrip translates only the contracts, never the SOIL bodies, and writes no frame conditions (read by an agent in the generated model). Without frame conditions added by hand, the ModelValidator finds "solutions" that USE contradicts on replay (measured by an agent, 3 cases on civstat).
- On t121, the body of `inc2` adds 2 while its postcondition promises 1. TLC finds it. The ModelValidator answers `UNSATISFIABLE`, while the same goal without the postcondition is `SATISFIABLE` (measured).
- On civstat with 3 persons and `nameIsUnique` left out, TLC shows in 1.2 s that no marriage invariant breaks, over 11,161 states. With complete frame conditions, the ModelValidator had not answered after 550 s (measured by an agent, not rerun).

### 4. On three fresh models, the prototype runs into its coverage

An agent that did not know about TLC wrote three realistic models, for room booking, a shop and a library, with their test scenarios. All scenarios pass (measured). The author's own tests had already found a real design defect in the library model, and the author fixed it (measured).

- The prototype refuses 18 operations out of 28 (measured), including every operation that creates objects. The causes are `for` over a sequence, `any`, inserting into a composition, `oclIsNew`, `sortedBy` and an operation call inside a body.
- The translator leaves compositions out of the TLA+ state but still translates the invariants that read them. TLC then fails while evaluating them (measured).
- `tlaops` cannot start from a state built by USE, although the state encoder of `tla` can produce one (read, `REPORT.md:166`; measured for `tlaops`). Without a start state injected by hand, the runs give only false alarms or empty explorations (measured).
- With that start state, TLC found a real defect the scenarios had missed. A room's capacity can be reduced after a past meeting, which breaks `attendeesFit`, because the precondition of `setCapacity` only looks at upcoming meetings. USE confirms it on replay (measured).

The refusal messages for `for` and nested calls give one reason only, for `for` over a set: "USE iterates in hash order". Nothing is written for `for` over a sequence or for nested calls (read, `Ops.java:864-885`). These refusals are prototype choices, not mathematical limits. The refusal on sets protects the oracle, which compares states field by field (inferred).

## Decisions taken on the way

1. **The translator no longer has to stay faithful to the USE 7.5 language.** The fork may extend the language. That premise carried the first verdict of the day, "drop the plugin". The verdict became "TLA+ as one link of the bridge between model and code", then decision 2 replaced it.
2. **TLA+ is generated from USE and never maintained by hand against the code.** The only maintained link is between USE and the code. The code's conformance is checked by replaying its traces, written as operation calls, in USE itself (inferred). TLA+ keeps one role: exploring every sequence of the model's operations, and their overlaps when the model declares them. Common practice points the same way. A spec is written by hand from the design, and its steps must match the code once code exists (read, pstack skill `create-formal-verification-skill`).
3. **The bridge between model and code is not the unknown.** It has been built in other projects. For a while the unknown became the small-scope hypothesis: does exploration find real defects with 2 or 3 objects per class? It was set aside when the question became one of notation.
4. **The gap is not in OCL.** OCL describes states, not executions. The gap is in the part of UML that USE kept. UML describes active classes and concurrent operations (from memory), and USE's metamodel has no trace of them (read, search for "concurren" in USE's source: 0 hits).
5. **Splitting an operation into several steps is possible when the author writes it down.** It cannot be inferred.

## The notation USE would need

| What TLA+ needs | What USE offers | How to write it |
|---|---|---|
| Split a call into entry then exit | `openter` and `opexit`, nested, never crossing (read, `MSystem.java:470-549`). **Refused for an operation with a SOIL body** (measured later, see `TLA-PROTOCOL.md`) | An annotation per operation, plus a checker change so that entering a SOIL operation is defined. USE already accepts `@Name(key="value")` on operations (read, `USEBase.gpart:474`). |
| Split inside a body | Nothing. The SOIL grammar has no annotations (read, `Soil.gpart`: 0 hits) | A split statement, so a grammar change |
| Say which operations may overlap | Nothing in the metamodel (read, search in the source: 0 hits) | An annotation modelled on UML |
| Order the operations | Protocol state machines, over whole calls (read, `USEBase.gpart:497-525`) | Already there. The translator must accept them. |
| The environment, and when invariants must hold | A settings file outside the model (read, `Settings.java`) | Annotations in the model |
| The iteration order over a set | Java's hash order (read, `Ops.java:866`) | A semantic choice: the order is free, and TLC tries every order |
| Liveness | Nothing. OCL has no temporal operator (read, `OCL.gpart`: 0 hits) | A fairness annotation, or a temporal extension of OCL, which exists in research (from memory) |
| A start state | The state encoder of `tla`, which `tlaops` does not use (read, `REPORT.md:166`) | Name a USE script as the initial state |

Where the real code splits an operation can only come from the author or the LLM. The bridge between USE and the code must keep it accurate. An annotation that drifts silently would give "no error" on a split that no longer exists (inferred).

## The main unknown

"Faithful" means TLC gives the same verdict as USE on the same notation. That is what the prototype's oracle checks. A new notation can only be checked if the fork's USE can execute it too.

Today, `opexit` always closes the most recent call (read, `MSystem.java:470`), and `openter` refuses operations with a SOIL body (measured). USE can therefore replay only nested overlaps of contract-only operations. `TLA-PROTOCOL.md` turns this into a gap to price in the checker, not into a verdict on the hypothesis.

## What this note does not cover

- The prototype's long suites were not rerun: `translator/all.sh` (27 min) and `ops-mutants.sh` (42 min).
- The three fresh models come from a single author. That is a small sample.
- Claims about common TLA+ practice come from memory. The only source read is the tlaplus/Examples README. None of its 120 examples is a class model, and at least 70 are concurrent or distributed systems.
- The small-scope hypothesis was not tested on USE models.
- Two defects have no ticket yet. The ModelValidator does not handle navigation to a redefined role end, and the shell's `filmstrip` command forces a variant the ModelValidator cannot read.
