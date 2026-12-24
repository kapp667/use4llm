# U8 spec addendum: a procedure call inside a choice

Goal: the TLA+ plugin is never wrong in silence. A process step that calls a procedure inside an `either` branch or a `with` body is refused with an explicit message, because USE fails that call when the step runs.

Files next to this spec: `models/refuse-call-in-either.use`, `models/refuse-call-in-with.use`, `fix-8b.diff` (main code only, against the U8 head), `runs/b/` (transcripts, `-q` exit codes, the process check output and its local `proc-either` pair as `process-check-pair.diff`).

Commands are those of `spec-8.md`: from a folder holding `model.use`, `script.cmd` holds the one line `tla -check -tlc <tla2tools.jar> out`; `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr -q model.use script.cmd < /dev/null` gives the exit code, and the same without `-q` gives the transcript. USE's own behavior comes from `step.cmd`:

```
!create c : C
!set c.n := 0
!create p : P
!set p.c := c
step p 1
step p 2
?c.n
```

## 1. USE's rule

`MProcessStep.check` (use-core, `MProcessStep.java`, line 136) marks each call of a process or procedure body with whether a label, a goto, or the end of a loop turn or of the body follows it. It walks sequences, labels, blocks, `if` and `while`, and does not enter `either` or `with`. A call inside a branch of `either` or the body of `with`, at any depth, keeps the mark false. `MObjectOperationCallStatement.execute` (line 149) then fails every call of a procedure (an operation whose body holds a label) from there, and the step is undone. No position inside a choice is accepted, so the plugin refuses them all. A call of an operation with no label inside a choice is not a procedure call: the plugin already refuses it (`only an operation whose body holds a label is called`), and this addendum does not change that.

## 2. Behavior today (U8 head)

Measured with the Bazel-built `use_home` of the head:

| Model | `-q` exit | Transcript after the command | Files under `out/` |
| --- | --- | --- | --- |
| `refuse-call-in-either.use` | 0 | none | `CallInEither.tla`, `CallInEither.cfg` |
| `refuse-call-in-with.use` | 0 | none | `CallInWith.tla`, `CallInWith.cfg` |

The spec lets the process enter `C::bump` from `Alt` and reach `End`; USE never leaves `Alt`. The process check (`verify-tla-plugin-process`) with the pair `proc-either` (both processes run `label Alt: either self.c.@bump(1) | self.c.@bump(2) end; label End: t := n`) reports `FAIL 336 findings in 3 cases`.

## 3. Behavior required

| # | Input | Expected transcript line | `-q` exit | Files under `out/` | USE, `step.cmd` |
| --- | --- | --- | --- | --- | --- |
| C9 | `models/refuse-call-in-either.use` | `Error: tla: UNKNOWN_STATEMENT P::run: a procedure call inside an either branch (a procedure call needs a label, a goto or the end of a loop turn or body after it) is not supported.` | 2 | none | U9 below |
| C10 | `models/refuse-call-in-with.use` | `Error: tla: UNKNOWN_STATEMENT P::run: a procedure call inside a with body (a procedure call needs a label, a goto or the end of a loop turn or body after it) is not supported.` | 2 | none | U10 below |
| C11 (keeps working) | every claim of `spec-8.md` and every pair of the process check | unchanged | as before | as before | as before |

USE's transcript of `step.cmd`, the lines after each command (U9 for C9, U10 for C10):

```
U9   step p 1  Error: Procedure `C::bump' is called from `self.c.bump(1)', which no label, goto or end of a loop turn or body follows; label the statement after the call. The step of p is undone.
U9   step p 2  Error: Procedure `C::bump' is called from `self.c.bump(2)', which no label, goto or end of a loop turn or body follows; label the statement after the call. The step of p is undone.
U9   ?c.n      -> 0 : Integer
U10  step p 1  Error: Procedure `C::bump' is called from `self.c.bump(v)', which no label, goto or end of a loop turn or body follows; label the statement after the call. The step of p is undone.
U10  step p 2  the same line as U10 step p 1
U10  ?c.n      -> 0 : Integer
```

The refusal site is the calling process operation (`P::run`). It is the only line of the transcript after the command. A call nested deeper in the choice, such as inside an `if` in an `either` branch, gives the C9 line too.

## 4. Root cause

`BodyLowering.inChoice` (`plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java`, line 300) refuses a label or a goto inside a choice and nothing else. The branch then goes through `cut`, which hands the call to `BodyLowering.call` (line 259). `call` accepts it because the continuation after the choice is one `Goto` to the next label, the same shape as a call that ends its step. It lowers a `ProcCall` that USE never runs.

## 5. The fix

`inChoice` also refuses a choice whose statements call a procedure at any depth, with `UNKNOWN_STATEMENT` and the rule in the message. A new predicate `callsProcedure` walks the choice like `endsStep` does and is true for a call of an operation whose body holds a label. Nothing else changes: no IR type, no emitter code, no new refusal code.

Measured with `fix-8b.diff` applied:

- `bazel build //use-assembly:use_home`: exit 0. C9 and C10 give the lines above, `-q` exit 2, no file.
- The process check with the pair `proc-either` added, and a refused pair counted as agreement when the plugin refuses with `UNKNOWN_STATEMENT` and USE makes no move: `PASS 3 cases, 3 states, 0 transitions and 3 deadlock states in USE's graphs`.
- `bazel test //plugins/TlaPlugin/... //use-assembly:release_entries_test -- -//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT`: exit 0, 40 of 40 tests pass.
