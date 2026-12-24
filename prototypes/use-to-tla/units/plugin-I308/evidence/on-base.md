# The four findings on the main branch

Question: does `origin/TLA+` at `d5bf9263` give the same silent wrong verdict on the same model?

**Yes, for all four.** The branch at `371e77b4` introduced none of them. Each row is one model, run in the real shell of each version: USE's `check` after the listed calls, then `tla -check`. The two versions give the same outcome on every row.

| Finding | Model | USE | `d5bf9263` | `371e77b4` | Same |
| --- | --- | --- | --- | --- | --- |
| 1 | reassigned parameter of a `calls` operation, `self.x = 0 or self.x = 2` | OK then FAILED | `pass` | `pass` | yes |
| 1 | the same, `self.x <> 2` | OK then OK | `invariant_violated` | `invariant_violated` | yes |
| 2 | `if` over a set of objects or integers, then `=` | FAILED | `pass` | `pass` | yes |
| 2 | `let q : Set(OclAny)` | FAILED | `pass` | `pass` | yes |
| 2 | sequences behind an `if` | FAILED | `pass` | `pass` | yes |
| 2 | sets of sets behind an `if` | FAILED | `pass` | `pass` | yes |
| 2 | tuples behind an `if` | FAILED | `pass` | `pass` | yes |
| 2 | `Set{self.u}` against `Set{self.ou}` behind an `if` | FAILED | `pass` | `pass` | yes |
| 3 | invariant named `CONSTRAINT` | OK then FAILED | `pass` | `pass` | yes |
| 3 | invariant named `INVARIANT` | OK then FAILED | `pass` | `pass` | yes |
| 3 | invariant named `INVARIANTS` | OK then FAILED | `pass` | `pass` | yes |
| 3 | invariant named `PROPERTY` | OK then FAILED | `pass` | `pass` | yes |
| 3 | invariant named `PROPERTIES` | OK then FAILED | `pass` | `pass` | yes |
| 3 | invariant named `CONSTRAINTS` | OK then FAILED | `pass` | `pass` | yes |
| 3 | invariant named `ACTION_CONSTRAINT` | OK then FAILED | `pass` | `pass` | yes |
| 3 | invariant named `ACTION_CONSTRAINTS` | OK then FAILED | `pass` | `pass` | yes |
| 3 | invariant named `POSTCONDITION` | OK then FAILED | `pass` | `pass` | yes |
| 4 | the init operation inserts one link twice | refuses the init call, invariant FAILED | `pass` | `pass` | yes |
| 4 | the init operation inserts a link with an undefined end | refuses the init call, invariant FAILED | `pass` | `pass` | yes |

A `pass` is wrong when USE says FAILED at any point. `invariant_violated` is wrong when USE says OK at every point. So `TLA+` is wrong in silence on every row today, and merging `371e77b4` before this fix makes none of them worse.
