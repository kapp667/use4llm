# U14 prototype runs

Every run below used the plugin built at `42d673c6` (`bazel build //use-assembly:use_home`) and the pinned `tla2tools.jar`. A prototype run used a copy of that USE home with patched classes in `TlaPlugin.jar`. The patches were throwaway and are not in the repository. Each model ran as `use -nogui -nr <model> c.cmd`, then again with `-q` for the exit status.

## Probe models

Each probe is one class `Counter` with `n : Integer init: 0`, an operation `tick()` with the body `self.n := self.n + 1` and the precondition `self.n < K`, an operation `reset()` with a body and no `@tla` key, and the invariant `Small: self.n <= 3`. The model has `@tla(domain_Integer="0..5", invariants="every-state")`.

| Probe | Class settings | `tick` | `K` |
| --- | --- | --- | --- |
| `fire` | `objects="1", step="new"` | `step="call"` | 3 |
| `nostep` | `objects="1"` | no key | 3 |
| `neverfire` | `objects="1", step="new"` | `step="call"` | 0 |
| `neverfire2` | `objects="1"` | `step="call"` | 3 |
| `selfloop` | `objects="1"`, model `init="C::setup"` | `same()` with `self.n := self.n`, `step="call"` | none |

## Base plugin

| Probe | `Next` | Console | Exit under `-q` |
| --- | --- | --- | --- |
| `fire` | `Counter_new \/ Counter_tick` | nothing | 0 |
| `nostep` | `FALSE` | nothing | 0 |
| `neverfire` | `Counter_new \/ Counter_tick` | nothing | 0 |
| `neverfire2` | `Counter_tick` | nothing | 0 |

## Two rules for a run in which no step can fire

TLC run by hand with `-coverage 1` prints one message 2772 per action, as `<Name line ...>: distinct:generated`.

| Probe | Coverage of each action | Distinct states | Initial states |
| --- | --- | --- | --- |
| `fire` | `Counter_new` 1:1, `Counter_tick` 3:3 | 5 | 1 |
| `neverfire` | `Counter_new` 1:1, `Counter_tick` 0:0 | 2 | 1 |
| `neverfire2` | `Counter_tick` 0:0 | 1 | 1 |
| `selfloop` | `C_same` fired | 1 | 1 |

Rule "coverage" refuses a run when no action has a generated count above 0. Rule "states" refuses a run when the distinct-state count equals the initial-state count. Both rules refuse `nostep` and `neverfire2` and pass `fire` and `neverfire`. They differ on `selfloop`. Coverage passes it, and states refuses it with "the invariants were checked on the initial states only", which is true for that run.

Cost of `-coverage 1`, measured on `Perf4` (`fire` with `objects="4"` and `domain_Integer="0..30"`, 954,305 distinct states), TLC alone, 3 runs per side, alternating:

| Run | Without coverage | With coverage |
| --- | --- | --- |
| 1 | 4.73 s | 6.56 s |
| 2 | 5.37 s | 6.85 s |
| 3 | 4.88 s | 6.95 s |

The spread per side is at most 0.64 s, and the gap is 1.2 s to 2.1 s. Coverage counts every expression evaluation, so its cost grows with the states explored.

## Where the scope reaches the reader

The prototype printed `tla: scope ...` with `System.out.println`, wrote `out/<Model>.scope`, and refused through `Log.error`.

- Without `-q`, the scope line and the refusal line are in the transcript. The exit status is 0 in both cases, including a refusal.
- With `-q`, the transcript has no line at all, for a pass or a refusal. The exit status is 0 for a pass and 2 for a refusal.
- `out/<Model>.scope` is readable after a `-q` run. After a later run of the same model that the plugin refuses (`tla -check out` with no `-tlc`), `SpecWriter.clear` deleted `Fire.cfg` and `Fire.tla` and left `Fire.scope`. A reader of the file then reads the scope of an earlier pass.

## Corpus

`corpus-base.tsv` is the base plugin and `corpus-all.tsv` is the prototype with every patch (scope line, rule "states", the quantifier fix and the `@tla` walk). The only rows that differ are `Cars.use`, `CallSequence.use` and `RecursiveOperations.use`. Each one goes from exit 0 with nothing printed to a refusal with exit 2 and a scope line that names no action, 1 distinct state and the operations left alone.

## Issues

- #239. `TlcRunner` builds `NoError` in two places. Line 286 passes the initial-state count, and line 120 copies the value that line 286 built. In `fire` the field `generated` holds 1, and TLC reports 5 states generated. The two paths agree. The field name is wrong.
- #233 item 1. A small Java main called `TlcRunner.check` on the files that `tla out` wrote for `models/u9c-locked.use`. Fresh files gave `NoError[distinct=17]`. With `Next == FALSE` written into the body of `LockedAtomic.tla` and its header kept, the call gave `PropertyViolated[name=Refines]` with no `OUTPUT_MIXED`. A header comparison that includes the atomic module still passes on that file. A SHA-256 of the three bodies, compared with the header digest, matched on the fresh files and differed on the edited file.
- #238. `@tla(fair="weak")` on an attribute and on an association: the base plugin wrote the spec and exited 0. On an enumeration and a postcondition, the base plugin refused the element itself (`ENUM_TYPE`, `POSTCONDITION`) and never named the key. A walk in `SettingsParser` over attributes, pre and postconditions, associations, association ends and enumerations refused all four with `SETTING_WRONG_ELEMENT` and the element as site. `fire` still passed.
- #252, range. `Set{1..self.u}` with `u` undefined. USE gives `Set{null}`, size 1, and `includes(1)` false. The spec writes `{Undef}`. TLC checked both invariants in the state after `C_new` and found no error. USE's `check` reported both invariants OK. They agree.
- #252, quantifier. `inv AllPos: self.s->forAll(x | x > 0) or true` with `s : Set(Integer)` undefined. USE gives `null` for the `forAll`, and `check` reports the invariant OK. The plugin refused with `TLC_OUTPUT_UNKNOWN ... unknown TLC message 2111: Evaluating invariant AllPos failed`. With the quantifier written as `IF set = Undef THEN Undef ELSE \A ...`, as `AnyOf` already does, the run passed with exit 0.
- #220 item 4. A process `P::run` calls `C::mk`, which creates a `P`. The plugin refused with `LATE_PROCESS_CREATION C::mk`. With `C::mk` calling `C::mk2`, which creates the `P`, it refused with `LATE_PROCESS_CREATION C::mk2`. The item does not reproduce.
- #241. A copy of `steps_check.py` logged each case that reached the `kind == "assert"` branch of `compare_one`, then ran the full scope on the base jar with `--jobs 4`. It printed `scope: 279 bodies, 7524 cases judged (USE ok 3296, refused 798, assert 886, other error 2544)` and `PASS 7524 cases`. 886 cases reached the branch, and all 886 were USE `assert` cases, 28 of them on the pool bound. None of the 2544 `error` cases met a TLC `Assert`. A rule that refuses a TLC `Assert` for an `error` case therefore fails no case of the real jar.
