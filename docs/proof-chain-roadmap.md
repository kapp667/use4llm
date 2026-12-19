# use4llm proof-chain roadmap

This roadmap states intuitions. Only stage 0, the TLA+ plugin, rests on measured results. Each later stage states a hypothesis, the result that would confirm it, and the result that would invalidate it.

The [gap annex](proof-chain/chain-gaps.md) is the reference that goes with this roadmap. For each tool, it states what the tool already handles and what is missing, with evidence that a script checks. The stages below refer to its numbered gaps, G01 to G26, and to its probes, P01 to P05.

## Agent-written code needs proof before a team accepts it

Agents write code faster and in larger volume than a person can review. To accept that code, a team needs a guarantee other than review. That guarantee is a proof chain. A proof chain is a sequence of algorithmic judges whose verdicts, taken together, justify acceptance.

use4llm, the hard fork of USE, is the center of this chain. One amended USE model describes the system. Every judge works on that model, or on translations generated from it.

This document uses the term automated checks for two families:

- Algorithmic checks are deterministic and replayable. No LLM takes part in their verdict.
- Agentic checks are systematic tasks given to agents. Agents write and maintain proofs, propose lemmas and properties, generate mutants, and derive scenarios.

The chain aims at a feedback loop between the two families. Each algorithmic verdict creates an agentic task. Each accepted agentic result becomes an algorithmic check.

## Six principles set the shape of the chain

1. **The amended USE model is the only source of the specification.** TLA+ specs, Lean definitions and theorem statements are generated from the model. Nobody writes them by hand.
2. **Agents propose candidates, and judges give the verdicts.** An algorithmic judge examines each output of an agent before it enters the chain. An agent never changes a judge, a generated statement or an acceptance criterion.
3. **Each judge answers one question.** No other judge asks that question. Each verdict states its scope: one state, finite bounds, or all sizes.
4. **Each claim of the model has an explicit status.** A claim that no judge has handled stays visible as unhandled. It never passes for validated.
5. **Two independent translations check each other.** The translators are the least trusted component of the chain. When two translations of the same model run on the same cases, a difference exposes the error of one of them.
6. **The architecture of the code decides the prover.** The generated code separates a core of pure functions from a thin layer that performs the effects. Proofs about functions cover the core. Proofs about state systems cover the effect layer, with the order of calls and concurrency.

## Each judge answers one question

| Judge | Question | Scope | Outside its role |
|---|---|---|---|
| USE and its checker | Is the model well formed? Do this state and this step satisfy the invariants, the preconditions and the postconditions? | One state or one scenario. USE sets the reference semantics | Exploring every behavior |
| ModelValidator | Does an instance exist that satisfies every invariant? | Snapshots of the structure, within finite bounds | Judging behaviors over time |
| Filmstrip, with the ModelValidator | Does each operation preserve an invariant, from any state that satisfies it? Can operations defined only by their contracts lead to a bad state? | Short sequences of snapshots, within finite bounds, including from unreachable states | Judging interleaving, liveness or refinement |
| TLA+ plugin and TLC | Can a behavior violate a safety, liveness or refinement property? | Every behavior, within finite bounds | Guaranteeing a result outside the bounds |
| TLAPS | Do the safety invariants and the refinement hold for all sizes? | Unbounded | Proving liveness or pure functions |
| Lean | Do the pure functions satisfy their lemmas for all inputs? | Unbounded | Proving temporal or concurrency properties |
| Model-to-code bridge | Does the code still match the model? | The structure. Atomicity too, once trace validation is added | Proving a behavior |

## Checks sit at four boundaries

Inside the chain, each component trusts the types it receives. Checks happen at these four boundaries:

1. **An agent's output enters the system.** The output is a model, code, a proof, a scenario or a mutant. An algorithmic judge accepts or refuses it.
2. **The USE model becomes the intermediate representation.** The translation refuses, with a named code, every construct it cannot handle. Downstream, no tool reads the USE model directly.
3. **An external tool returns a result.** The chain turns the tool's raw output into a typed verdict at this boundary, and nowhere else.
4. **The code must match the model.** The bridge and trace validation connect the proofs to the code that runs.

## The status of a claim decides the next task

A claim is an invariant, a temporal property or a lemma of the model. Each claim has a status. The status names the next agentic task, so agents are never started case by case.

| Status | Judge that sets it | Next agentic task |
|---|---|---|
| Not attempted | None | Propose properties and bounds |
| Vacuous | ModelValidator, which finds no valid instance | Diagnose the contradictory invariants |
| Refuted | TLC, with a trace | Derive a regression scenario |
| Holds within bounds | TLC | Write the proof and its lemmas |
| Proved | TLAPS or Lean | None |
| Needs repair | None. The model changed, and the generated statement no longer matches the proof | Repair the proof |
| Refused | The translation, with a named code | Extend the notation or the translation |

A "holds within bounds" or "proved" verdict has value only when the model has at least one instance. The ModelValidator's satisfiability check therefore gates every positive verdict downstream.

## Agents propose and judges decide

The loop between the two families of automated checks runs in both directions.

- **From algorithmic checks to agentic checks.** Each verdict creates a typed gap: a trace to turn into a scenario, an unproved obligation, a surviving mutant or a claim not attempted. That gap becomes the input of an agentic task.
- **From agentic checks to algorithmic checks.** Each accepted result becomes a fixed check: a replayed proof, a deterministic scenario, a property added to the configuration or a mutant added to the catalog. When an agent makes the same fix twice, the rule moves into a generator, a linter or a refusal code.

With each round, the algorithmic share grows. Agent effort moves to the new gaps.

Each agentic task has an algorithmic acceptance criterion:

| Agentic task | Acceptance criterion |
|---|---|
| Write or repair a proof | The proof checker accepts the proof against the generated statement. The proof omits no step and adds no axiom |
| Propose a lemma | TLC confirms the lemma within bounds, and the model stays satisfiable |
| Propose a property | The property holds on the correct model and refutes at least one mutant |
| Derive a scenario | USE replays the scenario with the expected verdict, and the scenario kills at least one mutant |
| Generate a mutant | The mutant differs from the original model on at least one trace. It is equivalent to no mutant of the catalog |
| Write a property-based test of the code | The test passes on the code and fails on a mutant of the code |

## Judges also produce scenarios

A scenario is a replayable sequence of steps. It holds its origin in the chain, an initial state, the steps with their interleaving, and the expected verdict at each step. The chain replays the same scenario in three ways: in USE, as a trace that TLC validates, and in the code through the bridge.

The judges supply these scenarios:

- A safety counterexample from TLC becomes a regression test.
- A liveness counterexample becomes a starvation or deadlock scenario.
- An invariant written to fail supplies a witness that a wanted state is reachable.
- A witness per action shows that each action of the model can fire.
- A small set of paths covers every transition of the state graph.
- A ModelValidator instance supplies an initial state at the limits of the multiplicities.
- A trace that tells a mutant from the original model becomes a mutant-killing scenario.
- A case of the inductive step of a proof points to a critical state to test.
- A log of the real code that the TLA+ spec refuses becomes a divergence scenario.

## Mutation measures the chain itself

Mutation measures the chain at three levels:

1. **The mutated model.** The share of mutants detected measures the strength of the properties.
2. **The mutated code.** The share of mutants detected measures the link between the model and the code.
3. **The mutated translators.** The share of mutants that the differential judges detect measures the trust in the translations.

Each release publishes these three scores and the number of claims in each status. These numbers are the acceptance proof of the generated code.

## Nine stages lead from TLC to unbounded proofs

### Stage 0, in progress: finish the TLA+ plugin

**Intuition.** An amended USE model can carry all the information of a TLA+ spec. The plugin generates the spec with no manual edit.

**Measured results.** The proof of concept holds on the measured scope. A hand-written spec or a replay in USE confirms each generated verdict. At commit `50a2ed0` of branch `TLA+`, [the TLA+ protocol](../prototypes/use-to-tla/TLA-PROTOCOL.md) records 80 of the 81 in-scope modeling constructs of its inventory as complete.

**Done when** the production plugin translates the model, runs TLC, and refuses with a named code each construct it cannot handle. Every pass states its scope, and a run in which no step can fire is not a full pass. Unit U14 of `p2p/tla-plugin/plan.md` delivers both.

### Stage 1: cover plain UML

**Intuition.** The chain is worth only as much as the models it accepts. Today the production plugin refuses inheritance, enumerations, postconditions, derived attributes, ordered ends, `for` loops, and existential or negated invariants. Models of real applications use all of them, and navigation, data types and state machines as well. useCore and the checker already handle these constructs, so the work is in the plugin alone. Acceptance is measured by running the plugin on the shipped USE examples and on the plugin's own model, with `docs/proof-chain/metrics/corpus.py`. 38 of the 43 shipped examples with operations have no SOIL body, so the measure counts actions, postconditions and translated elements, not only accepted models.

**Hypothesis.** The plugin can translate these constructs without a change to useCore. Each translation can be judged like the earlier ones, against a hand-written spec and by a replay in USE.

**Confirmed if** gaps G01 to G06 are closed, and each translation has its independent judge and a detected mutant.

**Invalidated if** one of these constructs cannot be translated faithfully. The plugin then keeps refusing it with its code, and the roadmap must state which models the chain does not cover.

### Stage 2: make the verdicts explicit

**Intuition.** A proof chain starts with a registry. The registry gives each claim a status, a judge and a scope.

**Hypothesis.** The verdicts of USE, the ModelValidator and TLC map onto the statuses of the status table, with no special case. The model can carry the role and the requirement id of each claim as annotations, without a change to useCore.

**Confirmed if** each claim of the reference models gets a status, and two vacuity checks work. The plugin fails when the set of initial states is empty or when no step can fire, and the ModelValidator detects a model whose invariants contradict each other. The gaps in question are G16 to G19.

Each outcome of the plugin also has its own exit status and a verdict file (unit U15). Only then does the plugin translate a slice of a model instead of refusing the whole model (unit U16), and a judge replays TLC's traces of the slice in USE.

**Decision to make (G19).** The ModelValidator does not know the fork's constructs, such as `Map`, constants or `powerset`. One option gives it only the structural part of the model. The other extends it once the TLA+ work is done. With the first option, the registry must flag the invariants that the vacuity check did not see.

**Invalidated if** a real verdict matches no status without a loss of information.

### Stage 3: derive scenarios in the model

**Intuition.** The judges already produce traces. When the chain keeps these traces as scenarios, it gets a regression suite at no extra cost.

**Hypothesis.** A suite derived from TLC and the ModelValidator kills most mutants of the model. Deduplication keeps the suite small.

**Confirmed if** the model's mutation score rises with each round of the loop, and the size of the suite stays stable.

**Invalidated if** the derived scenarios kill only mutants that the properties already killed.

**Gaps in question.** G15 generates the reachability witnesses. G20 and G24 let a team write the faults and the fairness of the environment once, instead of in each model. Probe P04 will show whether useCore can already import a fault model.

### Stage 4: extend the chain to the code

**Intuition.** The scenarios hold for the code if the bridge replays their interleaving, and if the model states what the code must do on an error.

**Hypothesis.** Each label of the model matches a suspension point of the code. A deterministic test scheduler can then follow a TLC trace. In the other direction, trace validation checks the logs of the real code against the TLA+ spec.

**Prerequisites in useCore.** This stage is the only one that depends on changes to useCore. It needs an annotation on SOIL statements to link each label to the code (G25), and a statement for expected errors (G09 to G11). If the code has bounded arithmetic, it also needs matching arithmetic in the evaluator (G13 and G14). Process restart (G21 to G23) follows the same procedure.

**Confirmed if** a race scenario taken from the model reproduces the same defect in the code, and the defect goes away once the code is fixed. A scenario whose expected verdict is an error must also fail in the code with the declared error.

**Invalidated if** the atomicity of the code cannot be aligned with the atomicity of the model. For concurrency, the chain then stops at the model.

### Stage 5: check inductiveness with Filmstrip

**Intuition.** Before the chain proves an invariant without bounds, it must know whether the invariant is inductive. Each operation preserves an inductive invariant, from any state that satisfies it. TLC cannot answer, because it explores only reachable states. Filmstrip, with the ModelValidator, searches from arbitrary states. It is also the only tool that explores operations defined only by their contracts.

**Hypothesis.** For each invariant, Filmstrip can show either that the invariant is inductive within the bounds, or a start state that breaks it in one step. That counterexample points to the lemma to add to the model.

**Prerequisites.** Fix the redefined association ends that Filmstrip produces and the ModelValidator rejects (G26), or decide to do without Filmstrip. Add the `modifies` frame, checked by `opexit` (G07) and used by Filmstrip (G08). Write probes P01 and P03 on its coverage.

**Confirmed if** the invariants that TLC holds within bounds are sorted into inductive and non-inductive, and the lemmas taken from the counterexamples make the non-inductive ones inductive.

**Invalidated if** Filmstrip fails on the reference models, or if its verdicts contradict TLC's verdicts on the reachable states. In the second case, one of the two translations is wrong.

### Stage 6: prove state systems without bounds with TLAPS

**Intuition.** TLAPS proves the TLA+ spec that the plugin already generates, with no new translator. The safety invariants and the refinement then hold for all sizes, at a low infrastructure cost.

**Hypothesis.** Agents write proofs that TLAPS accepts, on the invariants of the reference models. The statements are generated. The lemmas come from the model, after the TLC filter and the inductiveness check of stage 5.

**Confirmed if** the invariants with the status "holds within bounds" move to "proved". No accepted proof contains an omitted step or an added axiom. A change to the model moves the affected proofs to "needs repair".

**Invalidated if** TLAPS accepts the proof of a false statement because of a backend, or if the proofs break from one backend version to the next.

### Stage 7: prove pure functions with Lean

**Intuition.** Lean is the best tool for functions without state. Its small kernel rechecks every proof. That kernel suits proofs that agents write and nobody reviews.

**Decision to make.** The pure functions can come from two sources. The first is the pure part of the intermediate representation, that is, the model's queries. The second is the code itself. [`recommendations.md`](../prototypes/use-to-tla/analysis/recommendations.md) advises the second path, with LemmaScript or Thalès, and advises against a translation of the USE model to Lean for now. The first path needs a postcondition on queries and a termination measure for recursive queries. Whether the checker checks such a postcondition is not yet established (P05). The second path needs no change to the model, but its proofs do not go through the bridge.

**Hypothesis, if the first path is chosen.** A Lean translation of the pure part of the intermediate representation stays small. TLC can judge that translation on the same cases as the TLA+ translation.

**Confirmed if** the two translations agree on every probe, a deliberately broken Lean translation is detected, and agents prove lemmas about the model's queries.

**Invalidated if** the semantic gap between the two translations cannot be closed. The sensitive cases are the undefined value, three-valued logic and errors.

### Stage 8: generalize the loop

**Intuition.** Once every judge is in place, the chain improves with each release. Each gap starts an agent, and each accepted result becomes an algorithmic check.

**Hypothesis.** The share of proved claims and the three mutation scores rise with each release. No person steps in on the verdicts.

**Confirmed if** the scores rise over several successive releases of a real project of generated code.

**Invalidated if** agents meet the acceptance criteria without making the chain stronger. The criteria must then become stricter before the work goes on.

## Four or five changes touch useCore

Most gaps close in the TLA+ plugin, in Filmstrip, or through annotations that USE parses and then ignores, like the annotations of [phase E](../prototypes/use-to-tla/analysis/phase-e.md). The changes below modify the grammar, the evaluator or the checker of useCore. Each one therefore follows the three-role procedure of the protocol:

1. **The check of the `modifies` frame by `opexit`** (G07).
2. **A statement for expected errors**, with its evaluation (G09 and G10).
3. **Arithmetic that matches the code**, if the code bounds its integers (G13).
4. **Annotations on SOIL statements**, to link the labels to the code (G25).

Process restart (G21 and G22) would be a fifth change, if the chain must cover faults with restart.

## What the chain does not guarantee

- TLC checks bounded models only. A claim with the status "holds within bounds" holds for its bounds only.
- Only TLC checks liveness. Unbounded liveness proofs stay hard, in TLAPS and in Lean alike.
- The judges prove properties of the model. The link to the code depends on the bridge and on trace validation, and that link is not yet shown.
- A judge checks only the properties it receives. A model with weak properties passes every judge. Only mutation measures that risk.

## Open questions

- For the vacuity check, should the ModelValidator receive the structural part of the model, or be extended to the fork's constructs after the TLA+ work? Stage 2 depends on the answer.
- Should the chain keep Filmstrip, which the protocol judges "not convincing", when it is the only tool that can run the inductiveness check of stage 5?
- Do the pure functions proved in Lean come from the model's queries, or from the code through LemmaScript or Thalès? Stage 7 depends on the answer.
- Should refinement between two levels of models stay with TLAPS, or should it one day be encoded in Lean?
- Which part of the chain can publish proofs that a kernel rechecks? Which part rests on trust in the solvers?

## Glossary

- **Automated checks.** Checks that need no person, in two families. Algorithmic checks are deterministic and use no LLM. Agentic checks are systematic tasks that agents carry out.
- **Claim.** An invariant, a temporal property or a lemma of the model.
- **Feedback loop.** The cycle in which each algorithmic verdict creates an agentic task, and each accepted agentic result becomes an algorithmic check.
- **Inductive invariant.** An invariant that each operation preserves, from any state that satisfies it, reachable or not.
- **Intermediate representation.** The form of the model that the translators read, with no USE object and no text.
- **Judge.** A tool that gives a verdict without an LLM.
- **Mutant.** A deliberately changed version of the model, the code or a translator, which the chain must detect.
- **Proof chain.** The sequence of judges whose verdicts justify the acceptance of generated code.
- **Scenario.** A replayable sequence of steps, with an expected verdict at each step.
- **Trace validation.** A TLC check that an execution log of the code describes a behavior that the TLA+ spec allows.
