# Spec U9a: PlusCal `process` in USE

Base: the fork's branch `TLA+` at 03dbaef (U8: `await` at any depth of one body, `resume N`, `write` keeps resumes).
Goal: USE is right or explicitly wrong, and the transformed USE gives the states a hand-written PlusCal probe gives. U9a lets USE run processes that interleave as PlusCal processes do, so the translator can write a multiprocess spec from a native declaration instead of the `@tla(calls)` pool.
Decision and rejected forms: `triage.md` (class D4). Files below are in `claims/` and `probes/` next to this spec.
Run: `bash claims/runall.sh <tag> <use-gui.jar>` runs every claim (USE home 7.5.0 release, `-nogui -nr`, stdin closed) and writes `claims/out-<tag>-<model>-<cmd>.txt`. `claims/mkclaims.sh` regenerates the models and command files. Probes: `bash probes/mk.sh`.

## 1. Behavior today

- `claims/race.use` declares `process run()` in class `Inc`. On 03dbaef it does not load: `race.use:line 13:10 extraneous input 'run' expecting (` (`out-base-race-race.txt`); `fair process` gives `missing ( at 'process'` and `fair+` gives `mismatched input '+' expecting (` (`out-base-loop-loop.txt`).
- The shell has no step command: `step` prints `Error: Unknown command `step'. Try `help'.` (`out-base-names-names.txt`).
- How far U8 goes: two calls blocked at awaits are held off the call stack, each with its own frame and await, and `resume N` continues one. A label does not cut a call: `claims/today.use` (operation `inc()` with `label Read: t := self.c.n; label Write: self.c.n := t + 1`) called as `!p1.inc()` then `!p2.inc()` gives `-> 2 : Integer` (`out-base-today-today.txt`). So no command order reaches the lost update TLC finds (claim 1). A blocked call is numbered, not named after a process, and it starts by a call and goes on by `resume N`.

## 2. The semantics, measured on PlusCal

Declaration. In a class's `operations`, `process op() begin ... end` makes the class a process set: each instance is one process, with id the object. `fair process` is PlusCal's `fair process` (weak fairness), `fair+ process` is `fair+ process` (strong). `process` and `fair` are keywords only right before an operation name, so they stay ordinary identifiers elsewhere (`claims/names.use`). `self` is the instance. The body's `declare` variables are the process's local variables: each process has its own frame, kept between its steps.

Step. The shell command `step p` runs one PlusCal step of process `p`: from its program counter to the next label control reaches, as PlusCal (`tla-reference` pluscal.md rule 1). The step ends at:
- a labelled statement reached (not the one the step starts at): the program counter becomes that label;
- a labelled `while` reached again at the end of a turn: one turn is one step, and the step that finds the condition false leaves the loop and runs on to the next label (rule 17);
- a `goto L`: the step ends and the program counter is `L` (rule 18);
- an `await` that is false: the process stops at that await, and what the step ran before it stays (U8's form: as a label right before the await). An await that holds is run through (#196);
- the end of the body: the process is done (PlusCal `pc = "Done"`), and the operation's postconditions are checked.
A process that has not stepped is at its first label. Calls made inside a step run to their end as today (labels in a non-process operation do not cut; an await that blocks inside one stays U8's error).

Each `step` command is one TLC step, and the state after it is one TLC state: `check`, `?expr` and `info state` read it as any other state. A step clears the undo stack as `resume` does; `write` prints it as `step p`, so a written history replays.

Probes (`probes/`, translated with `pcal.trans`, TLC with `-dump`, states in `*-states.txt`, TLC output in `*-tlc.txt`):
- `Race.tla`: `process Inc \in {"p1","p2"}`, `Read: t := n; Write: n := t + 1`. 13 distinct states; it holds `n = 1 t = [p1 |-> 0, p2 |-> 0] pc = [p1 |-> "Done", p2 |-> "Done"]`, the lost update.
- `Locked.tla`: `Acq: await free; free := FALSE; Read: ...; Write: ...; Rel: free := TRUE`. 17 states; no state has both processes done with `n = 1`; the 2 states with both done have `n = 2`.
- `Stuck.tla`: `Acq: await free; free := FALSE` and no release. TLC: `Deadlock reached` with one process done and the other at `Acq`.
- `Loop.tla` (`fair process`, `Start: k := 0; Turn: while k < 2 do k := k + 1; n := n + 1 end while`) and `LoopUnfair.tla` (no `fair`): 50 states each; `PROPERTY AllDone` (`<>(\A p : pc[p] = "Done")`) holds with `fair` and is violated without it (stuttering). This is what the translator must give `fair`; USE only records it.

Comparison rule for the judge: a USE state after any sequence of `step` commands is a TLC state with pc as follows: not stepped is the first label, `at label L` is `L`, `blocked at await c` is the label the translator puts before that await (for an await first in its step, the label of the step), `is done` is `"Done"`. Unlike U8, no PlusCal state is dropped: labels cut process steps in USE as in PlusCal. A local declared with `declare` is undefined in USE until assigned, while PlusCal gives it an initial value: compare locals only once assigned, or initialise them in the first step as `loop.use` does [inferred].

## 3. Behavior required (claims)

Setup used by the race claims, `claims/setup.cmd`: `c : Counter` with `n = 0`, `p1, p2 : Inc` with `c`. Each quoted line is a whole output line.

1. Lost update (`race.use` + `race.cmd`, `out-try-race-race.txt`). `step` prints `Process p1 at label Read.` and `Process p2 at label Read.`. `step p1` prints `Process p1 at label Write.`; `step p2` prints `Process p2 at label Write.`; `?c.n` gives `-> 0 : Integer`; `step p1` prints `Process p1 is done.`; `step p2` prints `Process p2 is done.`; `?Tuple{n = c.n, last = c.last}` gives `-> Tuple{n=1,last=p2} : Tuple(n:Integer,last:Inc)` (the state TLC finds, claim on `Race.tla`).
2. Serial order (`race.use` + `serial.cmd`): `step p1`, `step p1`, `step p2`, `step p2` gives `Tuple{n=2,last=p2}`.
3. `self` is the instance: `self.c.last := self` runs in the last step of each process, so `last` names the process that stepped last (`p2` in claim 1, `p1` in claim 9).
4. Lock taken by `await` (`locked.use` + `locked.cmd`, `out-try-locked-locked.txt`). `step p1` prints `Process p1 at label Read.`; `step p2` prints `Process p2 blocked at await self.c.free.` and changes nothing; `step p2` again prints `Error: Process p2 is still blocked: `self.c.free' is false.`; after p1 steps to `Rel`, `step` lists `Process p1 at label Rel.` and `Process p2 blocked at await self.c.free.`; after `step p1` (`Process p1 is done.`), p2 steps through `Read`, `Write`, `Rel` to `Process p2 is done.`, and `?c.n` gives `-> 2 : Integer`.
5. A process that ends: `step p1` on a done process prints `Error: Process p1 is done.` and changes nothing; the listing prints `Process p1 is done.` (claim 1).
6. All blocked (`stuck.use` + `stuck.cmd`): `step p1` prints `Process p1 is done.`; `step p2` prints `Process p2 blocked at await self.l.free.`; `step p2` prints `Error: Process p2 is still blocked: `self.l.free' is false.`; `step` lists `Process p1 is done.` and `Process p2 blocked at await self.l.free.`. This is TLC's deadlock state of `Stuck.tla`. USE does not detect deadlock itself.
7. Loops and goto (`loop.use` + `loop.cmd`, `out-try-loop-loop.txt`). Labelled `while`, one turn per step: p1's first step prints `Process p1 at label Turn.` (after `Start: k := 0`), its second `Process p1 at label Turn.` with `?c.n` `-> 1 : Integer`; after p2 two steps and p1 one, `-> 3 : Integer`; p1's next step finds `k < 2` false and prints `Process p1 is done.`; after p2's two last steps, `-> 4 : Integer`. `goto`: class `Strong` has `label A: goto A`; `step s` twice prints `Process s at label A.` each time (each goto ends a step).
8. `fair` recorded (`loop.use` + `loop.cmd`, `info model`): prints `  fair process run()`, `  fair+ process go()` and `  process go()` before each body. Unit level: after compiling `loop.use`, `MOperation.isProcess()` is true for the three and `processFairness()` is `"weak"`, `"strong"`, `"none"`; for `Counter`'s and every other operation `isProcess()` is false and `processFairness()` is null.
9. `write` and replay (`race.use` + `write.cmd`, then `replay.cmd`). After `step p1`, `step p2`, `!c.n := 7`, `step p2`, `step p1`, `write` prints the setup commands, then exactly `step p1`, `step p2`, `!c.n := 7`, `step p2`, `step p1` (no `!` before `step`). `write written.soil` writes the same; `replay.cmd` reads it and prints the same step lines, then `Tuple{n=1,last=p1}` and both processes done (`out-try-race-replay.txt`).
10. Runtime errors (`race.use` + `errors.cmd`): `!p1.run()` prints `Error: Operation `Inc::run' is the body of a process; run its steps with `step p1'.`; `step c` prints `Error: Object `c' is not a process: class `Counter' has no process operation.`; `step zz` prints `Error: No object `zz'.`. After `step p1`, `!c.n := 5` then `undo` gives `?c.n` `-> 0 : Integer` (commands after a step stay undoable).
11. Compile errors (`bad.use` + `info.cmd`, `out-try-bad-info.txt`), one per class:
    `bad.use:5:10: Process operation `withParam' cannot have parameters.`
    `bad.use:13:10: Process operation `withResult' cannot have a result type.`
    `bad.use:21:10: In process operation `noLabel': the body of a process operation must start with a label.`
    `bad.use:30:10: In process operation `loop': a while loop in a process body must be labelled.`
    `bad.use:40:10: In process operation `branch': the statement after an if that holds a label or a goto must be labelled.`
    `bad.use:50:10: In process operation `forLabel': a for loop in a process body cannot hold a label or a goto; use a while loop.`
    `bad.use:59:10: Class `G' has more than one process operation: `two' and `one'.` (and the same at 63:10 for `two`).
12. Unchanged: `names.use` + `names.cmd` (attributes `process`, `fair`, operations `process(x)` and `fair()`) gives `Tuple{p=2,f=2}` on both builds, and `step` prints `No processes.`; `today.use` + `today.cmd` gives `-> 2 : Integer` on both builds (labels outside a process do not cut); the nine U8 transcripts (`claims/u8/`, pairs nest/nest, loop/loop, pc/toywrite, labelled/run, goto/goto, names/names, pc/more, pc/morewrite, forwait/info) are byte-identical base against try; ShellIT 227/227 and `mvn -pl use-core test` 420/420 pass on the tried build.

## 4. Root of the change

- `use-core/src/main/resources/grammars/base/USEBase.gpart` (LF), rule `operationDefinition` (line 287): no way to mark an operation as a process.
- `use-core/.../uml/sys/soil/MLabelledStatement.java` (CRLF) `execute`, `MWhileStatement.java` (CRLF) `execute`/`resume`, `MGotoStatement.java` (CRLF) `execute`: a label, a loop turn and a goto never end a step; one call runs atomically through them.
- `use-core/.../uml/sys/MSystem.java` (LF): only numbered blocked calls (`BlockedCall`, `runBlockedCall`); no state per process.

Smallest change, in plain words (tried: `fix-1.diff`, 11 files, 10 production files plus one new class, line endings kept, 603 diff lines):
1. Grammar: before the operation name, optional soft keywords `fair` (with an optional `+`) and `process`, recognised only when an operation name follows (as `keyLabel`, `keyAwait` do in `SoilBase.gpart`); `ASTOperation.setProcess(fairness)`.
2. `MOperation`: `isProcess()`, `processFairness()` ("none", "weak", "strong", null when not a process). `ASTOperation.genSignature` refuses parameters, a result type, or no SOIL body; `genFinal` checks the body's labelling rules and that the class has one process operation. `MMPrintVisitor.visitOperation` prints the keywords.
3. A new `MProcessStep` (in `uml/sys/soil`): the shell statement `step p` (runs `MSystem.runProcessStep`), the signal `Yield(label)`, `firstLabel(body)` and `checkBody(body)`.
4. `MSystem.inProcessStep()`: true when the only open call runs a process operation. In that case `MLabelledStatement.execute` throws `Yield(name)`, a labelled `MWhileStatement` throws `Yield(label)` before re-testing its condition (the label constructor tells the loop its label), and `MGotoStatement.execute` throws `Yield(target)` instead of `Jump`.
5. `MSystem.runProcessStep(self, step, ...)`: refuse a non-process, a done process, an open call; start the call (`enterNonQueryOperation`, run from the first label) or restore the held frame and call (test a held await first, as `runBlockedCall`); run `MGotoStatement.runBody(body, pc)`; on `Yield` or `Blocked`, keep frame, call and pc in a map per object; at the end, `exitNonQueryOperation` and mark done; on failure, exit the call and leave the process where it was. On success, move the undo stack to `fWrittenHistory`, add the step, clear undo and redo. `describeProcesses()` for the listing; `writeSoilStatements` prints a step as `step p`.
6. `MObjectOperationCallStatement.execute`: refuse a call of a process operation (claim 10).
7. `Shell.java`: `step` lists, `step p` runs `system.execute(new MProcessStep(p), true, false, true)` (`step on` keeps its meaning: it is matched first).

Tests to copy: `use-core/src/test/java/org/tzi/use/parser/soil/AwaitStatementTest.java` for the compile rules and the `MOperation` flags (claims 8 and 11); ShellIT pairs `use-gui/src/it/resources/testfiles/shell/t203.use`/`.in` to `t207` for the shell claims (new pairs from `t216`, the last existing pair is `t215`).

## 5. Expected states for the translator unit's PlusCal judge

Toy `claims/race.use`, judge `probes/Race.tla` (ids `"p1"`, `"p2"` stand for the objects). Each `step` is one judge step:

| step | USE command | n | pc p1 | pc p2 | t p1, t p2 |
|---|---|---|---|---|---|
| 0 | setup | 0 | Read | Read | -, - |
| 1 | `step p1` | 0 | Write | Read | 0, - |
| 2 | `step p2` | 0 | Write | Write | 0, 0 |
| 3 | `step p1` | 1 | Done | Write | 0, 0 |
| 4 | `step p2` | 1 | Done | Done | 0, 0 |
| - | `step p1` | refused, done | Done | Done | |

State 4 is the lost update; `Race-states.txt` holds each of these states (with `t` initialised to 0 in PlusCal). With the lock (`locked.use`, `Locked.tla`) no order reaches both done with `n = 1`.

How the translator reads the declaration: a class whose `processOperation` (`MSystem.processOperation(cls)`) is not null is a process set `process <Class> \in <instances at Init>`, prefixed by `fair` when `processFairness()` is `"weak"` and `fair+` when `"strong"`; the body's labels are the PlusCal labels, its `declare` variables the process `variables`, `self` stays `self`. The body already keeps PlusCal's labelling rules 16, 17 and 19, so the translator adds no label and the step granularity is USE's. A false await not first in its step needs the label the translator already writes for U8 (`AwaitK`). Broken variant for the judge: a translator that drops the label `Write` makes each process one step, and TLC no longer reaches `n = 1` with both done [inferred].

## 6. Found, not fixed

- An object created after the first step is still a process (`step` accepts it); PlusCal's process set is fixed at Init. The translator must take the instances at Init and refuse a trace that steps a later one.
- An object named `on` cannot be stepped: `step on` keeps its script-stepping meaning.
- Rule 19 is checked for an `if` directly in a sequence; an `if` holding a label that ends an inner block followed by a statement is not refused.
- A failing step (a runtime error in the segment) is undone and the process stays where it was; not covered by a claim. Pre- and postconditions of a process operation run at its first step and at its end, as for any call; a failing postcondition pauses as in U8 (found there).
- `step p` does not detect deadlock; claim 6 lists the processes and leaves the verdict to TLC.
