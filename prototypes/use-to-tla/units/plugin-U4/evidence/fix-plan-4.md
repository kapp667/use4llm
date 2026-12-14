# U4 fix plan

## 3. Where the change goes (shape.md components)

Data shape first:
- `Ir.Query(OpRef op, Expr body)` and `Ir.Model.queries: List<Query>`: the Boolean queries that a property names, each once. It crosses the USE adapter to core boundary in `LoweredModel` (shape.md's `List<Operator> queries`, reduced to the queries U4 needs).
- `core.CheckPlan(Map<OpRef, Fairness> fairness, Safety safety, List<PropertyCheck> properties)`. `core.PropertyCheck` is sealed: `Temporal(TemporalProperty)` and `Angle(OpRef step)`. Deviation from shape.md: `Exploration` (`Safety | Liveness | Viewed`) stays flat until U13 brings `Viewed` and the reductions, which are the only reason for the split; `Angle` is new, because shape.md has no variant for `<<A>>_v`.

| Component | File | Change |
| --- | --- | --- |
| USE adapter | `read/StateLowering.run` | lower `op.expression()` of each queried `OpRef` with `ExprLowering` into `Ir.Query` |
| Core | `core/ModelAnalysis.check` | root cause of the refusal: drop the `later` rows for `property`, `fair`, `angle`; keep one for `infinitelyOften` |
| Core | `core/CheckPlanner.plan` | build the fairness map and the property list from `Settings` |
| Core | `core/Emitter.cfg`, `module` | `PROPERTY` lines; `WF_vars`/`SF_vars` conjuncts in `Spec`; one operator `C_q(self)` per query; one definition per property |
| Model checker | `tlc/TlcRunner.parse` | rows 2114, 2116, 2264, 2192, 2212, 2267, 2122, 2218, 2259; `PropertyViolated` and `Deadlock` verdicts |
| Shell | `shell/Reporter.verdict` | `tla: PROPERTY_VIOLATED <name> after <n> steps`, `tla: DEADLOCK after <n> steps`, both through `Log.error` |

## 4. Smallest change and the tried diff

`fix-4.diff` (in this folder). Main code: the table above.

Gate line: `claims live=19 pending=57 failed=0 surviving-mutants=0` (`closed-units.txt` gains `U4`; the five U4 rows of `coverage.tsv` get the mutations above).
