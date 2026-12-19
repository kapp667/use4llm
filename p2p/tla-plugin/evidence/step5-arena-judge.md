# Cross-judge of step 5: the plugin's production shape

Goal: the production TLA+ plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. This file scores the three `shape.md` candidates against the step 5 rubric. It was written read-only, with no access to the prototype's translator.

Labels: "read" means a file says it, "measured" means a command counted it, "inferred" means this judge concludes it.

## Scores

| Criterion | cand-1 | cand-2 | cand-3 |
| --- | --- | --- | --- |
| 1. Refusals at the boundary | 4 | 4 | 5 |
| 2. Contracts | 5 | 4 | 5 |
| 3. Parsed model only, illegal states | 4 | 5 | 5 |
| 4. Coverage | 4 | 3 | 3 |
| 5. Check seam | 4 | 5 | 4 |
| 6. Smallest API, reader load | 5 | 3 | 4 |
| 7. Open questions | 4 | 4 | 5 |
| Total | 30 | 28 | 31 |

### cand-1

1. 4. One `RefusalKind` registry, and `Lowering` is total (section 2, `Lowering`). One silent path remains: `ModelReader` walks bodies with `MStatementVisitor` and "overrides every method". `MEitherStatement.processWithVisitor` and `MWithStatement.processWithVisitor` have empty bodies (read, use-core `sys/soil/`), so the visitor never sees `either` or `with`.
2. 5. Each component lists input, output, refusals and never-does. `SpecWriter` is the only owner of the output folder (section 2).
3. 4. The `Exploration` sum type makes `VIEW` next to an invariant unwritable (section 1). The await rule is a runtime smart constructor, not a type (`ProcessStepBlock`). The text does not say that a process comes from `MOperation.isProcess()`. The annotation schema lists `step` and `fair` keys instead.
4. 4. All 74 ids are mapped (measured against both TSV files). a-17 is mapped to `ModelReader`, but USE refuses `mapempty.use` with a parse error first (read, claim a-17). It is the only candidate that sees that b-12 to b-14 share `probe-soil.use` with the refused b-15 and b-16 (section 9).
5. 4. The facade runs in process, comparators form a closed type, and the mutant is a rewrite of the `TlaModule` tree (section 6). It misses b-5. USE refuses `constants N = 0`, so a session-driven generation cannot reach those values.
6. 5. One command, a facade of three methods, four stages and two adapters (section 2, `Tla`).
7. 4. The await answer is backed by inventory 2.8 and the verdict. The `OclDiv` helper is right on signs. Its zero divisor raises `Assert`, but `ExpStdOp.eval` turns `ArithmeticException` into undefined (read, `ExpStdOp.java` line 310). The candidate does ask for a measurement first.

### cand-2

1. 4. Refusals are values from four named stages (section 1, rule 3). Section 8.2 then makes `ExprWriter` refuse some `IntDiv` forms, which contradicts its own "four stages" rule and "`ExprWriter` is total" (section 3.5).
2. 4. The contracts and the owner table are complete (section 3.11). The `ExprWriter` contract does not match section 8.2.
3. 5. Only `ModelReader` imports `org.tzi.use.uml`, and a build test checks it (rule 1). `Pred` versus `Expr`, a single `guard` field per `Step`, and a required `Stutter` field encode rules 2.20, 1.8 and 1.11 in the types.
4. 3. All 74 ids are mapped. a-17 is mapped to `ModelReader`, and USE refuses it first. b-62 is mapped to `ModelReader`, but its 3 invariant errors are `Admission` rules (2.20), and "a stage never continues into the next stage after a refusal" (section 2.6). So the 3 invariant errors never print. b-12 to b-14 on the shared `probe-soil.use` would be refused whole.
5. 5. The typed `Expect`, a `Mutation` on `Program` through a package-private hook, one `TlcRunner` for both sides, and a test that the coverage ids equal the TSV ids (section 6).
6. 3. Eight stages plus `Pcal`, `NameTable` and `Directives`. The rationale admits two places to look for a refusal (section 9.3).
7. 4. The await answer is backed by log row 86 and the verdict. The div answer is sound, but the interim refusal and the `Assert` on a zero divisor are weaker than the source supports. The overflow note says TLC does not wrap. TLC stops with "Overflow" instead (inventory 3.9).

### cand-3

1. 5. Dispatch is a `switch` over the concrete class with a refusing `default`. The candidate names the visitor defaults that drop `assert`, `await`, `goto`, `either` and `with` (section `Lowering`, all read and correct). `Reporter` writes refusals through `Log.error`, so a `-q` run exits 2 (read, `Shell.java` lines 701 to 713).
2. 5. Each component has input, output, refusals, never-does and owns.
3. 5. `Formula` keeps `ENABLED` out of action bodies. `Step` has one optional opening `await`, and `Stmt` has no `While`. `OpRole` makes two roles on one operation unwritable. A process comes from `MOperation.isProcess()` (read, it exists). `null` from `MModel.refinement()` becomes `Optional` (read).
4. 3. All 74 ids are mapped, and a-17 is right (the USE parser refuses it). b-62 is split between `ExprLowering` and `ModelAnalysis`, but `ModelAnalysis` takes an `Ir.Model` that a refused `Lowering` never produces. b-12 to b-14 on the shared `probe-soil.use` would be refused whole, which the candidate does not see.
5. 4. The harness runs the real shell, `tla -check` reads USE's compiled model, and b-5 is handled by passing `ConstantValues` directly. Broken variants are patches on the generated text, which is the regex-over-text weakness of U6 finding 3.
6. 4. Nine components and one command. The public API is two methods.
7. 5. The await answer cites log row 86 and its narrower reason cell. `UseDiv` gives `Undef` on a zero divisor, which matches `ExpStdOp.eval` (read). The judge covers `-20..20` by `-5..5`, and the 32-bit overflow note is correct.

## Base

Pick cand-3. Its types and boundary are the strictest, and it is the only candidate whose source claims all checked out against the USE checkout. cand-1 is one point behind. Its API is smaller, but its `either` and `with` silent path sits at the plugin's main boundary.

## Grafts

From cand-1:

- The shared-model fix for b-12 to b-16. All-or-nothing generation refuses `probe-soil.use`. The harness cases of b-12 to b-14 need a model copy without the refused operations, logged as an oracle gap (cand-1 section 9).
- One stage for both halves of b-62. The step refusal and the 3 invariant refusals both go to `ModelAnalysis`, or `Lowering` emits a partial IR that `ModelAnalysis` still checks. The `Exploration` sum type of cand-1 can also replace the refusals of `CheckPlanner`.
- Stale output removal. On a refusal, delete the `<Module>.tla` and `<Module>.cfg` of an earlier run that carry the generated header (cand-1 `SpecWriter.clear`, cand-2 section 4.3). cand-3 writes no new file but leaves the old ones.

From cand-2:

- Mutants as `Program -> Program` functions through a package-private `generate` hook, instead of patches on the generated text (section 6, item 4).
- The build test that only the reader imports `org.tzi.use.uml`, and the test that the coverage ids equal the TSV ids (sections 1 and 6).

## Where the candidates disagree

PlusCal through `pcal.trans` versus direct TLA+. cand-1 and cand-3 write TLA+ directly. cand-2 writes PlusCal and says its choice is inferred. The handover supports direct TLA+ (inferred). Inventory 1.5, 1.13 and 1.19 say that a failed step is undone and counts as disabled. That is a property of one atomic action, which TLA+ writes as the action's guard. PlusCal has no undo. Inventory 1.8 records a step meaning that PlusCal does not share. cand-2's reason, that "the handover judges are PlusCal and compare PlusCal's own step structure", does not hold. 24 of the 44 judge files hold a PlusCal algorithm (measured). The judges are compared by TLC verdicts and states, not by step text. doubtful-b.md dropped a judge because it copied translator choices.

div and mod. All three translate with truncating helpers. cand-2 adds an interim refusal unless both operands are non-negative literals. USE computes `i1 / i2` and `i1 % i2` in Java (read, `StandardOperationsNumber.java`), so the helpers keep USE's meaning. a-4 covers only `7 div 2` and `7.mod(2)` (read). Decision 1.3 needs a judged claim before negative operands ship. The evidence supports cand-3: land the helpers and the exhaustive claim in one unit, so no interim exists. A literal-only refusal would refuse every `div` on an attribute. A zero divisor gives `Undef`, not `Assert`, because USE turns `ArithmeticException` into undefined (read, `ExpStdOp.java` line 310).

All-or-nothing generation. All three write no spec on a refusal. The brief, inventory section 2 ("a warning followed by a spec counts as silent") and claim b-7 ("No spec file is written") support it. Claim b-15's predicate, "the spec has no action for it", leans toward a partial spec. Only cand-1 sees that this choice collides with b-12 to b-14 and logs the fix.

`await` in a nested block. All three refuse, with inventory 2.8, the verdict and claim b-46 as evidence. They agree.

## Claims the handover or the USE source contradicts

- cand-1 and cand-2: a-17 is refused by `ModelReader`. Claim a-17 says USE refuses `mapempty.use` with a parse error, so the plugin never runs.
- cand-1: overriding every `MStatementVisitor` method is enough. `MEitherStatement` and `MWithStatement` never call the visitor (read).
- cand-1 and cand-2: a zero divisor should raise `Assert`. `ExpStdOp.eval` gives undefined (read). Both candidates ask for a measurement, so the claim is weak, not wrong.
- cand-2: "TLA+ integers are unbounded" as the overflow risk. TLC stops with an overflow error (inventory 3.9), so the gap is explicit, not silent.
- cand-2: section 8.2's refusal in `ExprWriter` against section 3.5's "total" contract.
- cand-3: "USE exits 2 under `-q` after an error" against inventory 3.17, which says USE exits 0 after a failed statement (fork#27). The source supports cand-3 for `-q` runs with `Log.error`. Inventory 3.17 still holds without `-q`, and cand-3's harness reads output lines anyway.
