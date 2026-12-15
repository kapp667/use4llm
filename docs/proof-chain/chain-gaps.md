# Specification gaps of the proof chain

`.claude/skills/maintain-proof-chain-roadmap/scripts/chain_gaps.py` generates this file from `chain-gaps.tsv` and `chain-gap-items.tsv`. Edit the TSV files, then run `python3 -I .claude/skills/maintain-proof-chain-roadmap/scripts/chain_gaps.py`.

This file is the reference annex of the [proof-chain roadmap](../proof-chain-roadmap.md). For each element the chain needs, it states which tool handles it, with evidence that the script checks.

## Legend

- 🟢 The tool handles the element.
- 🟡 The information can be written, but no tool checks it, or the tool covers only part of it.
- 🔴 The tool should handle the element and does not. Each 🔴 has a numbered gap.
- ➖ The element is not this tool's job.
- ❔ The cell is not checked. Each ❔ has a numbered probe.

## Which tool handles what

The last column is filled only where Filmstrip and the TLA+ plugin overlap.

| | Element | useCore | USE checker | TLA+ plugin | ModelValidator | Filmstrip | Best fit |
|---|---|:-:|:-:|:-:|:-:|:-:|---|
| | **Model structure** | | | | | | |
| R01 | Inheritance and abstract classes | 🟢 | 🟢 | 🔴 | 🟢 | ❔ |  |
| R02 | Enumerations | 🟢 | 🟢 | 🔴 | 🟢 | ❔ |  |
| R03 | Derived attributes and ordered ends | 🟢 | 🟢 | 🔴 | ❔ | ❔ |  |
| R04 | Existential or negated invariants | 🟢 | 🟢 | 🔴 | ❔ | ❔ |  |
| | **Operations and contracts** | | | | | | |
| R05 | for loops in a SOIL body | 🟢 | 🟢 | 🔴 | ➖ | ❔ |  |
| R06 | Postconditions | 🟢 | 🟢 | 🔴 | ➖ | 🟢 |  |
| R07 | modifies clause | 🟡 | 🔴 | ➖ | ➖ | 🔴 |  |
| R08 | Expected errors | 🔴 | 🔴 | 🔴 | ➖ | 🔴 |  |
| R09 | Arithmetic aligned with the code, with overflow | 🟡 | 🔴 | 🔴 | ❔ | ➖ |  |
| R30 | Transformed model accepted by the ModelValidator | ➖ | ➖ | ➖ | ➖ | 🔴 |  |
| | **Behaviors** | | | | | | |
| R10 | Explore every behavior from the initial state | ➖ | ➖ | 🟢 | ➖ | 🟢 | TLA+ for small domains and long traces. Filmstrip for large value domains and short traces |
| R11 | Interleavings: labels, await, processes | 🟢 | 🟢 | 🟢 | ➖ | ➖ | TLA+. Filmstrip does not model interleaving |
| R12 | Liveness and fairness | 🟡 | ➖ | 🟢 | ➖ | ➖ | TLA+. A finite sequence of snapshots does not show that an event eventually happens |
| R13 | Refinement between two levels of model | 🟢 | ➖ | 🟢 | ➖ | ➖ | TLA+ |
| R14 | Sequences of operations defined only by their contracts | 🟢 | 🟢 | ➖ | ➖ | 🟢 | Filmstrip. A contract is a constraint that the SAT solver handles directly |
| R15 | One-step inductiveness, from any state | ➖ | ➖ | ➖ | ➖ | 🟢 | Filmstrip. TLC explores only reachable states |
| R16 | Witness that a state is reachable | 🟡 | ➖ | 🔴 | 🟡 | ❔ | TLA+ for small domains, with a real path from the initial state. Filmstrip under constraints, for large domains |
| R17 | Counterexample replayable in USE | ➖ | 🟢 | 🟢 | ➖ | ❔ | TLA+. Replaying its traces in USE is shown |
| | **Chain control** | | | | | | |
| R18 | Role and requirement id of a claim | 🟡 | ➖ | 🔴 | ➖ | ➖ |  |
| R19 | Expected coverage of the actions | 🟡 | ➖ | 🔴 | ➖ | ➖ |  |
| R20 | Empty set of initial states | ➖ | ➖ | 🔴 | ➖ | ➖ |  |
| R21 | Vacuity of a model that uses Map, constants or powerset | ➖ | ➖ | ➖ | 🔴 | ➖ |  |
| | **Environment** | | | | | | |
| R22 | Faults written by hand in the model | 🟢 | 🟢 | 🟢 | ➖ | ❔ |  |
| R23 | Reusable fault library | ❔ | ➖ | 🔴 | ➖ | ➖ |  |
| R24 | Process restart | 🔴 | 🔴 | 🔴 | ➖ | ➖ |  |
| R25 | Fairness of the environment | 🟡 | ➖ | 🔴 | ➖ | ➖ |  |
| | **Link to the code and to Lean** | | | | | | |
| R26 | Link to the code: classes, operations, attributes | 🟡 | ➖ | ➖ | ➖ | ➖ |  |
| R27 | Link to the code: labels | 🔴 | ➖ | ➖ | ➖ | ➖ |  |
| R28 | Postconditions on queries | 🟢 | ❔ | ➖ | ➖ | ➖ |  |
| R29 | Termination measure of recursive queries | 🟡 | ➖ | ➖ | ➖ | ➖ |  |

Notes on some rows:

- **R06.** The prototype translated postconditions in phase D3.
- **R07.** An operation with a SOIL body does not need one: the translation computes what does not change.
- **R08.** Today the only expected refusal is a false precondition.
- **R09.** The information can be written as an annotation. No tool enforces it.
- **R14.** The TLA+ plugin could translate them later, with a modifies frame.
- **R15.** This will never be the role of TLC.
- **R16.** The ModelValidator finds a snapshot that satisfies the query, without proving that it is reachable.
- **R20.** TLC prints "No error has been found" when no initial state exists.
- **R21.** A project rule forbids changing the ModelValidator during the TLA+ work.
- **R24.** Each process runs its body only once.
- **R30.** Filmstrip produces redefined association ends that the ModelValidator rejects.

## The gaps, by stage of the roadmap

### Stage 1: cover plain UML

- **G01** (R01, TLA+ plugin, TLA+ plugin). Translate inheritance and abstract classes instead of refusing them.
- **G02** (R02, TLA+ plugin, TLA+ plugin). Translate enumerations to sets of values.
- **G03** (R03, TLA+ plugin, TLA+ plugin). Translate derived attributes and ordered ends.
- **G04** (R04, TLA+ plugin, TLA+ plugin). Translate existential and negated invariants.
- **G05** (R05, TLA+ plugin, TLA+ plugin). Translate for loops over a collection.
- **G06** (R06, TLA+ plugin, TLA+ plugin). Carry the prototype's translation of postconditions into the production plugin.

### Stage 2: make the verdicts explicit

- **G16** (R18, TLA+ plugin, TLA+ plugin). Read the role and the requirement id of each claim, and carry them into the verdict.
- **G17** (R19, TLA+ plugin, TLA+ plugin). Read TLC's coverage report, and fail when an expected action never fires.
- **G18** (R20, TLA+ plugin, TLA+ plugin). Fail when the set of initial states is empty.
- **G19** (R21, ModelValidator, decision). Choose between projecting the structural part of the model and extending the ModelValidator after the TLA+ work.

### Stage 3: derive scenarios in the model

- **G15** (R16, TLA+ plugin, TLA+ plugin). Generate a witness for each reachability target, with an invariant written to fail.
- **G20** (R23, TLA+ plugin, TLA+ plugin). Accept an imported fault model, if useCore can import a model. Depends on P04.
- **G24** (R25, TLA+ plugin, TLA+ plugin). Translate fairness on object creation instead of refusing it.

### Stage 4: extend the chain to the code

- **G09** (R08, useCore, useCore grammar). Add a SOIL statement that raises a named error.
- **G10** (R08, USE checker, useCore evaluator). Evaluate that statement, and tell an expected error from a violation. Depends on G09.
- **G11** (R08, TLA+ plugin, TLA+ plugin). Translate the expected error to an error variable, with an invariant that forbids undeclared errors. Depends on G09, G10.
- **G13** (R09, USE checker, useCore evaluator). Evaluate the arithmetic declared for a type, for example bounded integers.
- **G14** (R09, TLA+ plugin, TLA+ plugin). Translate the same arithmetic into the TLA+ spec. Depends on G13.
- **G21** (R24, useCore, useCore grammar). Declare that a process can restart.
- **G22** (R24, USE checker, useCore evaluator). Restart a process in the evaluator. Depends on G21.
- **G23** (R24, TLA+ plugin, TLA+ plugin). Translate the restart to an action that sets the program counter back to the start. Depends on G21, G22.
- **G25** (R27, useCore, useCore grammar). Accept an annotation on a SOIL statement, to link each label to a suspension point of the code.

### Stage 5: check inductiveness with Filmstrip

- **G07** (R07, USE checker, useCore checker). Make opexit check that only the elements listed in modifies changed.
- **G08** (R07, Filmstrip, Filmstrip). Generate the frame conditions from modifies.
- **G12** (R08, Filmstrip, Filmstrip). Take the declared errors into account in the contracts. Depends on G09.
- **G26** (R30, Filmstrip, Filmstrip). Fix the redefined association ends, or decide to do without Filmstrip.

## The changes to useCore

These 7 gaps change the grammar, the evaluator or the checker of useCore. Each one follows the three-role procedure of the protocol.

- **G07**, useCore checker. Make opexit check that only the elements listed in modifies changed.
- **G09**, useCore grammar. Add a SOIL statement that raises a named error.
- **G10**, useCore evaluator. Evaluate that statement, and tell an expected error from a violation.
- **G13**, useCore evaluator. Evaluate the arithmetic declared for a type, for example bounded integers.
- **G21**, useCore grammar. Declare that a process can restart.
- **G22**, useCore evaluator. Restart a process in the evaluator.
- **G25**, useCore grammar. Accept an annotation on a SOIL statement, to link each label to a suspension point of the code.

## The probes to write

- **P01** (R01, Filmstrip · R02, Filmstrip · R03, Filmstrip · R04, Filmstrip · R05, Filmstrip). Run a model that holds these constructs through Filmstrip, then through the ModelValidator.
- **P02** (R03, ModelValidator · R04, ModelValidator · R09, ModelValidator). Check whether the ModelValidator accepts derived attributes, ordered ends, and existential and negated invariants, and which arithmetic it applies.
- **P03** (R16, Filmstrip · R17, Filmstrip · R22, Filmstrip). Ask Filmstrip for a sequence of snapshots that reaches a given state, then replay it in USE.
- **P04** (R23, useCore). Check whether useCore can import one model into another.
- **P05** (R28, USE checker). Check whether the checker evaluates the postcondition of a query called in an OCL expression.

## Totals

30 elements, 26 gaps and 5 probes. 7 of the gaps change useCore.

| Status | Cells |
|---|--:|
| 🟢 | 33 |
| 🟡 | 10 |
| 🔴 | 26 |
| ➖ | 68 |
| ❔ | 13 |
