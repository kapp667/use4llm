# Await statement and resume

`await cond;` stops the call when `cond` is false. The await may stand anywhere in an operation body, labelled or not: at the top level, in an `if` branch, in a `while` body, or in a nested block. An await inside a `for` body is a compile error. When the call is a whole shell command, the command succeeds and prints `Call N <command> blocked at await <cond>.`. The call becomes blocked call N, and the statements it ran before the await keep their effects. The shell command `resume` lists the blocked calls. `resume N` continues call N only when its condition holds. The body then runs on from just after the await, through the rest of each enclosing statement, up to the next false await or the end of the body. An enclosing `while` re-tests its condition. `write` lists each `resume N` that ran, so a replay of the written file gives the same run. While a call is blocked, `undo` and `redo` are refused. An `await` outside an operation body is refused.

## Sub-features

- `await-block` blocks a call whose await condition is false and keeps the statements before the await.
- `await-list` lists the blocked calls with `resume`, or prints `No blocked calls.`.
- `await-resume` refuses `resume N` while the condition is false, and finishes the call once another call made it true. The postcondition is checked at the end, with `@pre` the state at the first entry.
- `await-undo` refuses `undo` while a call is blocked.
- `await-nested` blocks at an await in an `if` branch, and at an await in a `while` body on each turn until the loop ends.
- `await-write` lists each `resume N` that ran in the output of `write`, and leaves out a refused one.
- `await-for` refuses an await in a `for` body when the model loads.
- `await-refused` refuses `await` at the shell, in a `begin ... end` block, and a `resume` of a call that is not blocked.

## How to get to it (user POV)

- Write `await cond` as a statement anywhere in an operation body in the `.use` file, optionally under `label L:`. Do not put it inside a `for`.
- Call the operation with `!o.op()` at the shell, then type `resume` or `resume N`.
- Type `!await cond` or `!begin await cond end` at the shell to see the refusal.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`. The jar must be built from a checkout that has `await`.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/await <evidence>/await` must print `PASS`.
- **Block.** With `n = 0`, `!c.take()` prints `Call 1 !c.take() blocked at await (self.buf.n > 0).`. The query gives `Tuple{n=0,got=0,ticket=1}`. The statement before the await ran, and the rest did not.
- **List.** `resume` prints the same line as the block.
- **Still blocked.** `resume 1` prints ``Error: Call 1 !c.take() is still blocked: `(self.buf.n > 0)' is false.`` and the state is unchanged.
- **Undo refused.** `undo` prints `Error: Cannot undo while a call is blocked at await.` and the state is unchanged.
- **Finish.** After `!p.put()` the query gives `n=1`. `resume 1` prints `Call 1 !c.take() finished.` and the query gives `Tuple{n=0,got=1,ticket=1}`. The postcondition `one` compares with the state at the first entry, so it holds and prints nothing.
- **Empty list.** `resume` prints `No blocked calls.` and `resume 1` prints `Error: No blocked call 1.`.
- **Shell refusal.** `!await b.n > 0` prints `<input>:1:0: await is allowed only in an operation body`. `!begin await b.n > 0 end` prints the same message at `<input>:1:6`. The state is unchanged.
- **Proof.** The run prints `PASS` and `verdict` holds `PASS`.

- **Run nested.** `drive.sh .claude/skills/verify-use/journeys/await-nested <evidence>/await-nested` must print `PASS`.
- **If branch.** `!b.guarded(true)` prints `Call 1 !b.guarded(true) blocked at await (self.n > 0).` and the query gives `Tuple{n=0,log=1}`. The statement before the `if` ran. After `!b.put()`, `resume 1` prints `Call 1 !b.guarded(true) finished.` and the query gives `log=11`. The rest of the branch and the statement after the `if` ran.
- **While loop.** `!b.consume()` blocks as call 2. After one put, `resume 2` runs one turn and prints `Call 2 !b.consume() blocked at await (self.n > 0).` again. With `n = 0`, `resume 2` prints ``Error: Call 2 !b.consume() is still blocked: `(self.n > 0)' is false.``. After two puts, `resume 2` leaves the loop and prints `Call 2 !b.consume() finished.`, and the query gives `Tuple{n=1,log=111}`.
- **Write.** `write` prints every successful command in order. It writes each resume that ran as `resume N`, and it leaves out the refused `resume 2`.
- **For refused.** `drive.sh .claude/skills/verify-use/journeys/await-for <evidence>/await-for` must print `PASS`. Loading the model prints ``Could not compile soil defined operation `each()'`` and `model.use:10:6: await is not allowed inside a for loop; use a while loop`, and USE exits with status 1.

For the promise over every schedule of a small producer and consumer system, run `verify-await`.

## Gotchas

- A call blocks only when it is the whole shell command. A call that blocks inside another call or a `begin ... end` block is an error, and USE undoes the command. No journey drives it.
- `write` does not record the `c` that continues a paused evaluation. A replay of a run whose resumed segment failed a postcondition pauses at the same place.
- An operation that fails to compile stops the load of the whole model, so the `for` refusal has its own journey.
- Each `resume` empties the undo and redo stacks, so `undo` after a finished call prints `Error: nothing to undo`.
- The compile error for a condition that is not Boolean has no journey here.
