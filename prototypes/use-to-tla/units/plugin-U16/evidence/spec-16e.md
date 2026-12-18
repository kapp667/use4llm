# Spec of U16, round 5: action labels of call records and processes

Goal: the TLA+ plugin is never wrong in silence. A run never reports a partial pass for an action that fired, and never a pass for an action that did not.

Base: `4ccc46b2`. Tried diff: `fix-16e.diff`, 3 files under `src/main`, 15 insertions, 4 deletions. Files of this spec are in `spec-16e-files/`. Every run uses `script.cmd` = `tla -check -tlc J out` then `exit`, with `-q` for the exit code, `J` the pinned `tla2tools.jar`, on a USE home from `bazel build --config=ci //use-assembly:use_home`.

## 1. Behavior today

Measured on the base build, over the 48 models of `p2p/tla-plugin/handover/models/b/` (`spec-16e-files/corpus-b-head.tsv`: model, `-q` exit, `never_enabled`, outcome, operator names of TLC's edge labels).

Seven models report a fired element as never enabled, `-q` exit 3, `partial_pass`:

| Model | `never_enabled` on the base | Edge labels TLC gives the element |
| --- | --- | --- |
| `u8-loop.use` | `Buf::consume` | `Buf_consume_consume(1)`, `Buf_consume_Turn(1)`, `Buf_consume_await_1(1)` |
| `u8-if.use` | `Buf::guarded` | `Buf_guarded_guarded(1)`, `Buf_guarded_await_1(1)` |
| `u8-busy.use` | `B::take` | `B_take_take(1)` (one step, no label) |
| `await-toy.use` | `Buffer::take` | `Buffer_take_take`, `_Wait`, `_await_1`, each with `(1)` |
| `g1-locked.use` | `Bank::transfer` | `Bank_transfer_transfer`, `_debit`, `_credit`, `_release`, each with `(r)` |
| `u3b-goto-holds.use` | `Counter::count` | `Counter_count_count`, `_Loop`, `_Jump`, `_Fin`, each with `(1)` |
| `i193-entry.use` | `Counter::count` | `Counter_count_count`, `_Top`, `_Inc`, `_Back`, each with `(1)` |

Every other model keeps its exit and `never_enabled`.

What TLC labels, by action kind (measured with `-dump dot,actionlabels` on the generated specs):

| Action kind | Operator the Emitter defines | Edge label | Models |
| --- | --- | --- | --- |
| Creation step | `<C>_new == \E ...` | `<C>_new` | every `step="new"` model |
| Settings step | `<C>_<op> == \E self \in <C> : ...` | `<C>_<op>` | `e1-counter`, `s5-flip`, `u16-prefix` |
| Call record, no label | step `<C>_<op>_<op>(r)` | `<C>_<op>_<op>(r)` with `r` the record | `u8-busy`, `u16e-records` |
| Call record, labels, `while` label, `await`, `goto` | one step operator `<C>_<op>_<label>(r)` per label, `<C>_<op>_await_<k>(r)` per unlabelled `await` | that step operator with `(r)` | `u8-loop`, `u8-if`, `g1-locked`, `u3b-goto-holds`, `i193-entry`, `u16e-records` |
| Process, any body: labels, `await`, `goto`, `either`, `with`, procedure call and return, nested call | step operators `<C>_<op>_<label>(r)`, disjunction `<C>_<op>(r)`, `<C>_<op>_next == \E r \in <C> : <C>_<op>(r)` | `<C>_<op>_next`, no arguments | `u4a-choice`, `u9a-*`, `u9b-proc`, `u9b-procrace`, `u7-*`, `u16-process-fires` |

The rule behind the table (inferred from the measured labels and the Emitter's text): TLC splits `Next` at each disjunction, each user-defined operator and each `\E` whose domain is constant, and labels an edge with the last operator it expanded, followed by that operator's arguments. A call record's `\E r \in 1..N` is constant, so TLC reaches the step operator, whose body is a conjunction headed by the `pc` test, and stops there. A process's `\E r \in <C>` ranges over a state variable, so TLC stops at `<C>_<op>_next`.

Two root causes, both on the base:

1. `TlcRunner.readDot` (`tlc/TlcRunner.java`, the `edges.add(new Edge(from, to, label.group(1)))` line) keeps the arguments in the label, so `Edge.action` is `B_take_take(1)`, not the TLA+ name that `shape.md` promises.
2. `Emitter.callRecords` and `Emitter.processes` (`core/Emitter.java`) put only `<b>` and `<b>_next` in `sources`, never the step operators that TLC labels a call record's edges with.

Round 4 measured only process models, whose label is `<b>_next`, so both causes stayed hidden. Before `ecd19086` the prefix rule matched `Buf_consume_Turn(1)` against `Buf_consume` by accident.

## 2. Behavior required

The never-enabled outcome is the one `spec-16.md` C2 and `shape.md` (outcome `partial_pass`, status 3) already define. Nothing new is invented.

| # | Test class, target | Input | Expected | Judge | Broken variant that must fail it |
| --- | --- | --- | --- | --- | --- |
| C16e-1 | `org.tzi.use.tla.shell.TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `p2p/tla-plugin/handover/models/b/u8-loop.use` | `-q` exit 0. Scope line ends `never_enabled=none`, no `PARTIAL_PASS` line. `outcome` `pass`, `never_enabled` `[]` | USE: `consume()` runs its first step from the init state; journey `labelled-body-lowered` | The base: exit 3, `never_enabled` `["Buf::consume"]` (measured) |
| C16e-2 | `TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `spec-16e-files/u16e-records.use`: call records `plain` (no label), `lab` (labels), `wait` (`await`), `jump` (`goto`), and the settings step `wait_x` | `-q` exit 0, `outcome` `pass`, `never_enabled` `[]` | USE: each operation is callable from the init state (`wait` once `plain` ran) | (a) `Edge.action` keeps the arguments; (b) `sources` lacks the step operators. Each alone gives exit 3 and `never_enabled` `["R::plain","R::lab","R::wait","R::jump"]` (measured, section 4) |
| C16e-3 | `TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `spec-16e-files/u16e-records-never.use`: the same with `pre never: false` on `wait` | `-q` exit 3, `outcome` `partial_pass`, `never_enabled` `["R::wait"]`. Transcript lines `tla: slice removed=none omitted=none`, `tla: scope actions=R_new,R_wait_x,R_plain,R_lab,R_wait,R_jump,Terminating invariants=none properties=none never_enabled=R::wait distinct_states=33 initial_states=1` and `Error: tla: PARTIAL_PASS the run did not cover R::wait` (measured without `-q`). `out/` holds `Records.tla`, `Records.cfg`, `tla-verdict.json` | USE: `never: false` makes `wait` uncallable in every state | The round 3 prefix rule `l.startsWith(action + "_")`: label `R_wait_x` counts for `R_wait`, exit 0 (measured, section 4) |
| C16e-4 | `TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `spec-16e-files/u16e-proc-never.use`: process `Inc::run` whose `Acq` awaits a lock that starts taken, and settings step `Inc::run_x` | `-q` exit 3, `outcome` `partial_pass`, `never_enabled` `["Inc::run"]` | USE: `step` on either `Inc` blocks at `Acq` in every state | The round 3 prefix rule: label `Inc_run_x` starts with `Inc_run_`, exit 0 (measured, section 4) |
| C16e-5 | `TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `u8-busy.use`, `u3b-goto-holds.use`, `g1-locked.use` | Each `-q` exit 0, `never_enabled` `[]` | USE: each call record runs from the init state | The base: exit 3 each (measured) |

Process claims that keep working, unchanged by this round: `spec-16d.md` C16d-3 (`u16-process-fires.use`, exit 0) and C16d-4 (`u16-inv-named-process.use`, exit 12). Processes with `either`, `with`, procedure calls, returns and nested calls are covered by `u4a-choice`, `u9a-*`, `u9b-proc`, `u9b-procrace` (corpus, unchanged) and by the skill check `verify-tla-plugin-process`.

The round 4 models keep their round 4 results on the tried diff (measured, `spec-16e-files/round4-fix.tsv`):

- `u16-prefix.use`: exit 3, `never_enabled` `["C::inc"]`.
- `u16-prefix-both.use`: exit 0.
- `u16-process-fires.use`: exit 0.
- `u16-inv-named-process.use`: exit 12, `invariant_violated`.

Existing tests whose output changes: none. No existing test asserts a never-enabled call record (read: every `never_enabled=` and `PARTIAL_PASS` assertion under `plugins/TlaPlugin/src/test` and the journeys names a settings step or a removed element). `TlcRunnerTest` line 276 asserts the labels `Counter_new` and `Counter_tick`, which have no arguments, and still passes.

Gate line: U16 is outside the claim harness. It stays `claims live=72 pending=4 failed=0 surviving-mutants=0` (read, `spec-16c.md`).

## 3. Where the change goes

Types of `shape.md` stay as they are.

- `Edge` (`shape.md` line 384) already says `action` "carries the TLA+ name of the action". `TlcRunner` makes that true: it keeps the label up to its first `(`. A TLA+ identifier has no `(`, so the cut is exact.
- `GeneratedSpec.sources` (`shape.md` line 373). The sentence "and the `_next` operator of each process set and call record set, mapped to the same element" becomes "and, for each process set and call record set, its `_next` operator, its disjunction per record or object, and each of its step operators, mapped to the same element".
- `RunScope.of` (`shape.md` line 433) is unchanged. The match stays exact, so the round 4 prefix defect stays fixed.

One source of truth: the Emitter puts a `sources` key at the line that writes each operator of an action, so every operator TLC can stop at is a key. No list of suffixes exists anywhere.

## 4. Smallest change

1. In `TlcRunner.readDot`, cut each edge label at its first `(`.
2. In `Emitter.processes` (main body and procedure steps) and `Emitter.callRecords`, put each step operator name `n` in `sources`, next to `stepNames.add(n + "(r)")`.
3. Update the Javadoc of `GeneratedSpec` and of `TlcRunner.readDot`.

| Command, on the tried diff | Exit |
| --- | --- |
| `bazel build --config=ci //use-assembly:use_home` | 0 |
| The 48 `b/` models, base and tried diff (`corpus-b-head.tsv`, `corpus-b-fix.tsv`) | 7 models go from 3 to 0, the other 41 keep exit and `never_enabled` |
| `u16e-records.use`, `u16e-records-never.use`, `u16e-proc-never.use`, `-q` | 0, 3, 3. The base gives 3, 3, 3 and names all four records for the first two |
| The four round 4 models | 3, 0, 0, 12 |
| `bazel test --config=ci //plugins/TlaPlugin:unit :gate_test :it` | 0, 54 of 54 pass |
| `bazel test --config=ci` on `//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-pipeline`, `_labels`, `_process` | 0, 3 of 3 pass |
| `verify-tla-plugin` `doctor.sh`, then `drive.sh` on journey `labelled-body-lowered` | 0, 0, `PASS labelled-body-lowered` |
| `hidden/live.sh USE_HOME J SCRATCH` | 0, `PASS live` (`hidden/live-16e.txt`) |

Broken variants, each one file of the tried diff reverted, rebuilt and run:

| Variant | `u16e-records.use` | `u16e-records-never.use` | `u16e-proc-never.use` |
| --- | --- | --- | --- |
| Tried diff | 0, `none` | 3, `R::wait` | 3, `Inc::run` |
| (a) `TlcRunner` keeps the arguments | 3, `R::plain,R::lab,R::wait,R::jump` | 3, the same four | 3, `Inc::run` |
| (b) `Emitter` puts no step operator in `sources` | 3, the same four | 3, the same four | 3, `Inc::run` |
| (c) `RunScope` uses the round 3 prefix rule | 0, `none` | 0, `none` | 0, `none` |

Each variant fails at least one claim. Variants (a) and (b) fail C16e-2 and C16e-3. Variant (c) fails C16e-3 and C16e-4. Under (a) and (b) the process model keeps exit 3, because TLC labels a process edge `<b>_next`, which has no arguments and is a `sources` key on the base. The variant that fails a process that fires is the one of `spec-16d.md` C16d-3.

## 5. Found, not fixed

- `never_enabled` is decided per element, so a call record step that TLC never reaches, inside a record whose other steps fire, is not reported. The tried diff adds the step keys that a per-step check would need. `shape.md` line 433 already names this gap.
- `edgesPerAction` counts edges after the cut, so two edges with the same ends and the same operator but different arguments count once. Only "zero or not" is read today.
- A call record of `either` or `with` is removed from the slice (`R::pick`, `R::choose` in a first draft of `u16e-records.use`), so this round could not measure their labels inside a call record.
