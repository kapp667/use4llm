# Plan: from proof of concept to operations

Goal: use TLC to check the behavior of USE models (sequences of operations), which the current validator does not do. Each unit ends in a check. Work moves to the next unit only once the previous one passes its check.

## Order and dependencies

```
P0 (back up the prototype)     session branch of kapp667/use4llm-plugins, draft PR "do not merge"
A1 (issue 2)  ─┐  independent, public, in kapp667/use4llm
A2 (issue 1)  ─┘
B1 -> B2 -> B3 -> B4 -> B5     the code stays in prototypes/use-to-tla/, never merged
                         └-> G (decision: make it a real plugin or not)
A2 before B1 if possible: the USE fix removes a workaround in the prototype.
```

The author approves A1 and A2 (public PRs) and G (the move to a real plugin).

## P0. Back up the prototype

- [x] Folder `prototypes/use-to-tla/` on the session branch of use4llm-plugins. A README says that the prototype is throwaway, that nobody should merge it or copy it, and how to rerun it.
- [x] The container paths are replaced by `USE_HOME`, `USE_SRC`, `MV_JAR` and `TLA2TOOLS`. Generated output and jar files are not under version control.
- [x] Check: three cases rerun from the repository copy (witness t048, probe, Cars) give the same values as the original, with no disagreement.
- [x] Draft PR kapp667/use4llm-plugins#43 "do not merge". The `build-and-test` CI runs on it and passes. CodeQL is red for two alerts whose source is in the old SVN copies. The USE4LLM session owns their removal.
- [ ] After each step of the B series, the folder is updated on the same branch. Done for B1 to B3.

## A1. Fix `assert valid invs` (kapp667/use4llm#2)

- [x] Files: `MAssertGlobalInvariants.java`, plus a JUnit 5 test (`MTestSuiteTest`) instead of a shell test. PR kapp667/use4llm#3.
- [x] Change: pass an empty list instead of `null`.
- [x] The test fails before the change and passes after it, locally. `mvn verify` passes, including 129 `ShellIT` tests. No CI: Actions is not enabled on the fork.
- [x] The minimal case from the issue succeeds with the built version. The test reproduces that case.

## A2. Fix the state copy (kapp667/use4llm#1)

- [x] File: `MSystemState.java:156-158`, plus a unit test that reproduces the variant from the issue.
- [x] Change: give the three controllers the tables of the copy.
- [x] The test fails before and passes after, locally. No CI, for the same reason.
- [ ] The prototype's invariant comparison runs without the reflection workaround, with 0 disagreements and 11 of 11 planted bugs detected. Pending: the prototype runs on release 7.5.0, which does not have the fix.

## B1. Object identifiers as model values

- [x] Baseline measurement first: `all.sh` gives 0 disagreements and 11 of 11 planted bugs detected.
- [x] Change: objects become TLC model values, which enables symmetry.
- [x] Check: the same figures as before, and TLC accepts the symmetry on one model.

## B2. Settings file

- [x] Data shape first: number of objects per class, value domains, operations that the environment can call, when the invariants must hold, and groupings such as `new` followed by `birth()`.
- [x] Check: with this file, `civstat` gives the same spec as the hand translation (`ops-probe/`).

## B3. Translate SOIL bodies into actions

- [x] Change: SOIL body -> action with `UNCHANGED` for everything else, `pre` -> guard, `post` checked with `@pre`. Explicit refusal of whatever is not translated.
- [x] Check on `civstat`. TLC finds `nameIsUnique`, detects the broken `marry()`, and counts 11 161 states (3 persons) and 524 545 states (4 persons) without symmetry, like the hand-written version.
- [x] Measurement on the 20 corpus models that have SOIL bodies, 17 of which load in USE: number translated, refusals by construct.

## B4. Behavior oracle, in both directions

- [x] Each TLC counterexample is replayed in USE, step by step. USE must accept each step and observe the same violation. Done for 9 counterexamples and 28 coverage traces (one per operation), with the USE state equal to the TLC state at each step.
- [x] Each existing scenario (18 example scripts, and 9 shell tests with pre/post, not 10: t093 only has "0 pre-/postconditions") must be an execution that the spec allows. 26 of 27, with 3 046 agreeing verdicts. t095 stops TLC on an `Assert` (navigation over a violated multiplicity).
- [x] The states that TLC reaches serve as witnesses for the ModelValidator, which must find a solution. 36 solutions, no UNSAT. 3 validator errors (`substring`).
- [x] Budget: stay in the range of the 11 minutes of the current oracle. 142 s.

## B5. Behavior probes and planted bugs

- [x] Probes derived from the 23 `StatementEffectTest` tests and from the 10 contract shell tests, not invented. The test has 32 cases, 15 of which have a behavior probe. The 9 contract shell tests are the scenarios of B4.
- [x] Planted bugs in the translation of actions: forgotten frame, ignored guard, `@pre` read in the wrong state, and others. 16 bugs, measured before any probe: 9 detected.
- [x] Criterion: each planted bug is detected. An undetected bug is a coverage gap to close. 10 of 16 with the derived probes, 16 of 16 after two oracle fixes and gap-closing probes written after the fact (REPORT, section 8).

## G. Publication decision (yours)

- [ ] If yes: a plugin in use4llm-plugins, a file `ci/oracle/expected/tla/{examples,tests}.tsv` and a separate CI step. The format is agreed with the USE4LLM session, which stays responsible for the oracle.

## Not proven so far

- Operations without a SOIL body, with only pre/post: the translation would have to choose among all states that satisfy the postcondition. The frame problem remains open.
- State machines: only one example in the corpus.
- TLC performance on large models.
- Lean and TLAPS: outside the scope of this plan.
