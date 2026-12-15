# use4llm proof-chain roadmap

This roadmap states intuitions. Only stage 0, the TLA+ plugin, rests on measured results. Each later stage states a hypothesis, the result that would confirm it, and the result that would invalidate it.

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

## Seven stages lead from TLC to unbounded proofs

### Stage 0, in progress: finish the TLA+ plugin

**Intuition.** An amended USE model can carry all the information of a TLA+ spec. The plugin generates the spec with no manual edit.

**Measured results.** The proof of concept holds on the measured scope. A hand-written spec or a replay in USE confirms each generated verdict. At commit `50a2ed0` of branch `TLA+`, [the TLA+ protocol](../prototypes/use-to-tla/TLA-PROTOCOL.md) records 80 of the 81 in-scope modeling constructs of its inventory as complete.

**Done when** the production plugin translates the model, runs TLC, and refuses with a named code each construct it cannot handle.

### Stage 1: make the verdicts explicit

**Intuition.** A proof chain starts with a registry. The registry gives each claim a status, a judge and a scope.

**Hypothesis.** The verdicts of USE, the ModelValidator and TLC map onto the statuses of the status table, with no special case.

**Confirmed if** each claim of the reference models gets a status, and the vacuity check detects a model whose invariants contradict each other.

**Invalidated if** a real verdict matches no status without a loss of information.

### Stage 2: derive scenarios in the model

**Intuition.** The judges already produce traces. When the chain keeps these traces as scenarios, it gets a regression suite at no extra cost.

**Hypothesis.** A suite derived from TLC and the ModelValidator kills most mutants of the model. Deduplication keeps the suite small.

**Confirmed if** the model's mutation score rises with each round of the loop, and the size of the suite stays stable.

**Invalidated if** the derived scenarios kill only mutants that the properties already killed.

### Stage 3: extend the chain to the code

**Intuition.** The scenarios hold for the code if the bridge replays their interleaving.

**Hypothesis.** Each label of the model matches a suspension point of the code. A deterministic test scheduler can then follow a TLC trace. In the other direction, trace validation checks the logs of the real code against the TLA+ spec.

**Confirmed if** a race scenario taken from the model reproduces the same defect in the code, and the defect goes away once the code is fixed.

**Invalidated if** the atomicity of the code cannot be aligned with the atomicity of the model. For concurrency, the chain then stops at the model.

### Stage 4: prove state systems without bounds with TLAPS

**Intuition.** TLAPS proves the TLA+ spec that the plugin already generates, with no new translator. The safety invariants and the refinement then hold for all sizes, at a low infrastructure cost.

**Hypothesis.** Agents write proofs that TLAPS accepts, on the invariants of the reference models. The statements are generated, and the lemmas come from the model after the TLC filter.

**Confirmed if** the invariants with the status "holds within bounds" move to "proved". No accepted proof contains an omitted step or an added axiom. A change to the model moves the affected proofs to "needs repair".

**Invalidated if** TLAPS accepts the proof of a false statement because of a backend, or if the proofs break from one backend version to the next.

### Stage 5: prove pure functions with Lean

**Intuition.** Lean is the best tool for functions without state. Its small kernel rechecks every proof. That kernel suits proofs that agents write and nobody reviews.

**Hypothesis.** A Lean translation of the pure part of the intermediate representation stays small. TLC can judge that translation on the same cases as the TLA+ translation.

**Confirmed if** the two translations agree on every probe, a deliberately broken Lean translation is detected, and agents prove lemmas about the model's queries.

**Invalidated if** the semantic gap between the two translations cannot be closed. The sensitive cases are the undefined value, three-valued logic and errors.

### Stage 6: generalize the loop

**Intuition.** Once every judge is in place, the chain improves with each release. Each gap starts an agent, and each accepted result becomes an algorithmic check.

**Hypothesis.** The share of proved claims and the three mutation scores rise with each release. No person steps in on the verdicts.

**Confirmed if** the scores rise over several successive releases of a real project of generated code.

**Invalidated if** agents meet the acceptance criteria without making the chain stronger. The criteria must then become stricter before the work goes on.

## What the chain does not guarantee

- TLC checks bounded models only. A claim with the status "holds within bounds" holds for its bounds only.
- Only TLC checks liveness. Unbounded liveness proofs stay hard, in TLAPS and in Lean alike.
- The judges prove properties of the model. The link to the code depends on the bridge and on trace validation, and that link is not yet shown.
- A judge checks only the properties it receives. A model with weak properties passes every judge. Only mutation measures that risk.

## Open questions

- Should the ModelValidator take on the vacuity check, beyond checking the model of the plugin?
- Should refinement between two levels of models stay with TLAPS, or should it one day be encoded in Lean?
- Do the pure functions proved in Lean come only from the model's queries? Should functions that exist only in the code also enter the model?
- Which part of the chain can publish proofs that a kernel rechecks? Which part rests on trust in the solvers?

## Glossary

- **Automated checks.** Checks that need no person, in two families. Algorithmic checks are deterministic and use no LLM. Agentic checks are systematic tasks that agents carry out.
- **Claim.** An invariant, a temporal property or a lemma of the model.
- **Feedback loop.** The cycle in which each algorithmic verdict creates an agentic task, and each accepted agentic result becomes an algorithmic check.
- **Intermediate representation.** The form of the model that the translators read, with no USE object and no text.
- **Judge.** A tool that gives a verdict without an LLM.
- **Mutant.** A deliberately changed version of the model, the code or a translator, which the chain must detect.
- **Proof chain.** The sequence of judges whose verdicts justify the acceptance of generated code.
- **Scenario.** A replayable sequence of steps, with an expected verdict at each step.
- **Trace validation.** A TLC check that an execution log of the code describes a behavior that the TLA+ spec allows.
