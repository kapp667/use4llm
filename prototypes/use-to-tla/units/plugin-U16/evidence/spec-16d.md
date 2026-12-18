# Spec of U16, round 4: action coverage matched by exact name

Goal: the TLA+ plugin is never wrong in silence. A pass never claims that an action fired when TLC's graph has no edge for it.

Base of the tried diff: `beaeac13` with `fix-16c.diff` applied. `fix-16-comb2.diff` does not apply on `beaeac13`, forward or reversed, because `beaeac13` already holds a reworked form of it (measured: `git apply --check` fails on 60 files, and `--check -R` fails too). The base therefore leaves it out.

Files of this spec are in `spec-16d-files/`: `u16-prefix.use`, `u16-prefix-both.use`, `u16-process-fires.use`, `u16-inv-named-process.use`, and the verdict files of the Prefix model before and after the fix. Every run below uses `script.cmd` = `tla -check -tlc J out` then `exit`, with `-q` for the exit code. `J` is the pinned `tla2tools.jar`.

## 1. Behavior today

Measured on the base build (`bazel build --config=ci //use-assembly:use_home`, exit 0).

| Model | `-q` exit | `outcome` | `never_enabled` | Note |
| --- | --- | --- | --- | --- |
| `u16-prefix.use` | 0 | `pass` | `[]` | `C::inc` has precondition `false` and never fires. TLC's graph labels only `C_new` (1 edge) and `C_inc_x` (2 edges). `RunScope.of` counts `C_inc_x` as an edge of `C_inc` because `"C_inc_x".startsWith("C_inc_")` |
| `u16-prefix-both.use` | 0 | `pass` | `[]` | Both operations fire. Correct today |
| `u16-inv-named-process.use` | 3 | `partial_pass` | `[]` | Invariant `W::run` is refused (`UNKNOWN_OPERATION`, a `Real` literal). Invariant `Lock::SomeoneCanMove` reads `w.oclIsEnabled()` of process `W::run`, which is translated, yet it is removed with `ENABLED_OF_REFUSED_STEP`. TLC therefore never checks it, and its violation stays hidden |

The sibling of the brief is confirmed: `Refusals.refused(String)` matches a refusal by site string only, and an invariant prints the same site string as the process `W::run`.

What TLC labels (measured, `-dump dot,actionlabels` on the generated `InvNamed.tla`): a process action marks its edges with its `_next` operator (`W_run_next`, 2 edges) and never with a step operator such as `W_run_Acq`. The head's prefix rule matched `W_run_next` by accident. A creation or call step marks its edges with its own action name (`C_new`, `C_inc_x`).

## 2. Behavior required

The never-enabled outcome is the one `spec-16.md` C2 and `shape.md` (outcome `partial_pass`, status 3) already define. Nothing new is invented.

| # | Test class, target | Input | Expected | Judge | Broken variant that must fail it |
| --- | --- | --- | --- | --- | --- |
| C16d-1 | `org.tzi.use.tla.shell.TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `u16-prefix.use` | Transcript holds `tla: slice removed=none omitted=none`, `tla: scope actions=C_new,C_inc,C_inc_x invariants=none properties=none never_enabled=C::inc distinct_states=4 initial_states=1` and `Error: tla: PARTIAL_PASS the run did not cover C::inc`. `-q` exit 3. `out/` holds `Prefix.tla`, `Prefix.cfg`, `tla-verdict.json`; `outcome` `partial_pass`, `never_enabled` `["C::inc"]`, every slice entry `translated` | USE: precondition `never: false` makes `inc` uncallable in every state | The head's rule `l.equals(action) \|\| l.startsWith(action + "_")` in `RunScope.of`: exit 0, `pass`, `never_enabled` `[]` (measured on the base) |
| C16d-2 | `TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `u16-prefix-both.use` (`inc` has `pre once: self.n < 1`) | `tla: scope actions=C_new,C_inc,C_inc_x ... never_enabled=none distinct_states=4 initial_states=1`, no `PARTIAL_PASS` line. `-q` exit 0. `outcome` `pass`, `never_enabled` `[]` | USE: from `n = 0` both `inc` and `inc_x` are callable | An over-correction that counts an action as never enabled whenever another action name extends its name with `_`: `never_enabled` `["C::inc"]`, exit 3 (inferred) |
| C16d-3 | `TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `u16-process-fires.use`, one process `W::run` with labels `Acq` and `Rel` | `actions` `["W_run","Terminating"]`, `never_enabled` `[]`, `outcome` `pass`, `distinct_states` 3. `-q` exit 0 | USE: `step` runs `Acq` then `Rel` from the init state | `sources` keyed by step operator names (`W_run_Acq`, `W_run_Rel`) in place of `W_run_next`: `never_enabled` `["W::run"]`, exit 3 (measured on `u16-inv-named-process.use` with that variant; inferred for this model) |
| C16d-4 | `TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `u16-inv-named-process.use` | `-q` exit 12. `outcome` `invariant_violated`, `violated` `["SomeoneCanMove"]`. The `slice` holds invariant `W::run` `removed` code `UNKNOWN_OPERATION` and invariant `Lock::SomeoneCanMove` `translated`. No `ENABLED_OF_REFUSED_STEP` anywhere | USE: after `Rel` the only `W` is done, so `W.allInstances()->exists(w \| w.oclIsEnabled())` is false (inferred from the process semantics; the test writer confirms it with `step` in the shell) | `Refusals.refused` by site string only, as today: exit 3, `partial_pass`, `SomeoneCanMove` removed with `ENABLED_OF_REFUSED_STEP` (measured on the base) |

Nearby cases that keep working (measured on the tried diff, all pass):

- C16d-5: `EnabledRefusalsTest.C5`, `//plugins/TlaPlugin:it_EnabledRefusalsTest`. A refused process (`b/refuse-enabled-body.use`) still removes the invariants that read its enabled value with `ENABLED_OF_REFUSED_STEP`.
- C16d-6: `spec-16.md` C2 (`u14-neverfire.use`, `never_enabled=Counter::tick`, exit 3) and C12 (`never_enabled=none`, exit 0), in `it_TlaCommandTest` and `it_VerdictFileTest`.
- C16d-7: every process and call-record model of `//plugins/TlaPlugin:it` keeps `never_enabled=none` where it has it today.

Existing tests whose output changes: none. Measured: `:unit`, `:gate_test`, `it_TlaCommandTest`, `it_VerdictFileTest`, `it_EnabledRefusalsTest`, `it_EnabledClaimsTest` and the whole `:it` pass on the tried diff.

Gate line: U16 is outside the claim harness. It stays `claims live=72 pending=4 failed=0 surviving-mutants=0` (read, `spec-16c.md`).

## 3. Where the change goes

Root cause 1, `RunScope.of` (`api/RunScope.java`, line 27 on the base): `labelled` tests each edge label against the action name by prefix. Edge labels are exact TLA+ operator names, so a prefix test confuses two actions whenever one name extends the other with `_`. The symptom ties to it directly: on the Prefix model, the only labels are `C_new` and `C_inc_x`, and `C_inc_x` starts with `C_inc_`.

Root cause 2, `Refusals.refused(String)` (`read/Refusals.java`), called from `StateLowering.invariants` for `ENABLED_OF_REFUSED_STEP`: it compares site strings only. `Refusals` already records the entered owner of each refusal (an `InvariantName` while lowering an invariant), and the method ignores it.

Types of `shape.md` stay as they are. No record changes shape.

- `GeneratedSpec.sources` (`shape.md` line 373) gains one key per process and call-record action: its `_next` operator, mapped to the same element. The `shape.md` text of `sources` adds "and the `_next` operator of each process set and call record set".
- `RunScope.of` (`shape.md` line 433): "A never-enabled element is the `sources` entry of an action whose element no edge label maps to through `sources`, by exact name."
- `Refusals.refused` takes the `ElementRef` of the process (`OpRef`) in place of its string. It is package-private, so no port changes.

## 4. Smallest change

1. In `Emitter.processes` and `Emitter.callRecords`, next to `sources.put(b, op)`, put `b + "_next"` with the same element.
2. In `RunScope.of`, count an action as fired when some edge label maps through `spec.sources()` to the action's element. Drop the prefix test.
3. In `Refusals`, `refused(ElementRef element)` is true for a refusal whose site prints `element` and whose owner is empty or equals `element`. `StateLowering` passes the `OpRef`.
4. Update the Javadoc of `GeneratedSpec` and `RunScope` to match.

Tried diff: `fix-16d.diff`, 5 files under `src/main`, 16 insertions and 6 deletions, on top of the base above.

| Command, on the tried stack | Exit |
| --- | --- |
| `bazel build --config=ci //use-assembly:use_home` | 0 |
| The four models of section 2 in the real shell with `-q` | 3, 0, 0, 12 as claimed |
| `bazel test --config=ci //plugins/TlaPlugin:unit :gate_test :it_TlaCommandTest :it_VerdictFileTest :it_EnabledRefusalsTest :it_EnabledClaimsTest` | 0, 6 of 6 pass |
| `bazel test --config=ci //plugins/TlaPlugin:it` | 0, 52 of 52 pass |
| `hidden/live.sh USE_HOME J SCRATCH` | 0, `PASS live` (`hidden/live-16d.txt`) |

## 5. Found, not fixed

- `GeneratedSpec.actions` lists `W_run` for a process while `Next` joins `W_run_next`, so the scope line's `actions=` does not match the `Next` line that `shape.md` says it comes from. No verdict changes.
- A call step of an operation named `inc_next` and the call records of `inc` in one class would both define `C_inc_next`. TLC would refuse the module at parse time, so the failure is loud (inferred, not probed).
