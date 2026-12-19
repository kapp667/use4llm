# Blind check of the production shape, round 2

A fresh agent that wrote no part of the shape and did not run round 1 checked `p2p/tla-plugin/shape.md` at commit 6f353d9, per `briefs/step5-blind-check-2.md`. It returned its findings as text, and the lead saved them here, condensed. Shape line numbers refer to that commit. USE paths are under `use-core/src/main/` of the fork's `TLA+` branch at a7888fc.

BLOCKING: 3

## Round 1 findings

Closed, each checked in the shape itself: B3, B4, B5, M1, M2, M8, M9, M10, M11, M12, M15 and M17. B1 is closed for `ExpStdOp` only (see N1). B2 is still open (see N2). M5 is partly closed (see N4).

## Allow-list against the proved claims

- **Blocking.** The b-12 to b-14 copy of `models/b/probe-soil.use` keeps `os : OrderedSet(Integer)` (line 15), and the attribute row (shape line 275) does not accept `OrderedSet`, so the copy is refused with `UNKNOWN_TYPE`. Dropping `os` narrows b-12's "every other attribute and link keeps its value", and neither shape line 425 nor issue 239 names that narrowing. Fix: name `os` in the copy and in the logged oracle gap, or accept `OrderedSet` with a claim that proves it.
- No other proved claim's model uses a refused feature (measured: greps over `handover/models/`).

## Findings

- **N1, blocking.** Several `ExpQuery` classes change meaning with the range type, and the shape lowers them by class alone (shape line 265). `collect` gives a `Sequence` over a Sequence or an OrderedSet and a `Bag` over a Set or a Bag (read: `uml/ocl/expr/ExpCollect.java` lines 43 to 47, `ExpQuery.java` lines 264 to 267), yet `Expr` has only `SetMap` (line 137). `Set{1,2}->collect(x | 0)->size()` gives 2 in USE and 1 with `SetMap` (inferred). `any`, `sortedBy`, `select`, `reject` and `iterate` have the same problem. Fix: key every `ExpQuery` class on the range collection kind and the element type, as `StdOps` keys an operation, and refuse every pair that no claim proves with `UNKNOWN_OPERATION`.
- **N2, blocking.** The allow-list is not closed: line 264 says every feature outside it is refused, and line 270 says the lowering asks only the table's properties. Read as closed, it refuses proved claims: constants and `assume` (b-3 to b-5), `refines atomic` (b-8, b-9), and attribute `init:` expressions, used by 34 models. Read as open, features pass unchecked: an attribute's `init:` value has no IR field (USE evaluates it at creation, read: `uml/sys/MObjectState.java` line 143), an inactive or negated invariant gives a spec that checks the opposite property (read: `uml/sys/MSystemState.java` lines 1624 to 1628), and data types, signals and imported models have no row, while `classes()` and `classInvariants()` leave out imported elements (read: `uml/mm/MModel.java`). Fix: one row per `MModel` element kind; accept constants, assumptions, the refinement map and attribute `init:` with an IR field for the init value; refuse data types, signals, imported models and inactive or negated invariants, each by its own code; one rule that any kind or property not listed is refused.
- **N3, minor.** Check seam step 2 fails on any error line (line 405), but after the M12 fix every non-`NoError` verdict and every refusal prints through `Log.error`, so every claim that expects a violation or a refusal fails there. Fix: apply step 2 only to the output before the `tla` command.
- **N4, minor.** `DisableRule(CONSTANTS_UNSET)` cannot reach `Source.of` or `SessionReader`, which run before the hooked stages (lines 246, 394 and 398), so the b-7 mutant cannot be built. Fix: let `Source.of` take the disabled codes, or give b-7 another broken variant.
- **N5, minor.** Every SOIL body is an `MBlockStatement` (read: `USEBase.gpart` line 337), and a `declare` in a branch makes an implicit block (`SoilBase.gpart` lines 450 to 461). `NESTED_BLOCK` must mean any block other than the operation's root block.
- **N6, minor.** `State` maps identifiers to an undefined `Value`, and `pc`, `stack` and the frame variables have no key in `Names` (lines 226, 299 and 321), so b-55 cannot compare call frames.
- **N7, minor.** `NAME_RESERVED` (line 300) leaves out the operators of `Integers`, `Sequences`, `FiniteSets` and `TLC`, such as `Len`, `Head`, `Seq`, `Print` and `Assert`. SANY then fails and the runner reports a modelling choice as an `InternalError`.
- **N8, minor.** `ModelAnalysis` refuses "recursion" with no scope (lines 288 and 292), which would refuse the recursive query `fact` of b-2 (`probe-query.use` lines 9 and 15 to 18) and may reach a-8. Inventory 2.9 refuses only recursive procedures.
- **N9, minor.** A `View` needs deadlock checking off (line 312), but no code refuses a view where it is on, and `Viewed` has no deadlock field.
