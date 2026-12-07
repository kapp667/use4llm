# Await statement and resume

`await cond;` as a top-level statement of an operation body stops the call when `cond` is false. When the call is a whole shell command, the command succeeds and prints `Call N <command> blocked at await <cond>.`. The call becomes blocked call N, and the statements it ran before the await keep their effects. The shell command `resume` lists the blocked calls. `resume N` continues call N only when its condition holds, up to the next await or the end of the body. While a call is blocked, `undo` and `redo` are refused. An `await` outside an operation body is refused.

## Sub-features

- `await-block` blocks a call whose await condition is false and keeps the statements before the await.
- `await-list` lists the blocked calls with `resume`, or prints `No blocked calls.`.
- `await-resume` refuses `resume N` while the condition is false, and finishes the call once another call made it true. The postcondition is checked at the end, with `@pre` the state at the first entry.
- `await-undo` refuses `undo` while a call is blocked.
- `await-refused` refuses `await` at the shell, in a `begin ... end` block, and a `resume` of a call that is not blocked.

## How to get to it (user POV)

- Write `await cond` as a statement of an operation body in the `.use` file, optionally under `label L:`.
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

For the promise over every schedule of a small producer and consumer system, run `verify-await`.

## Gotchas

- A call blocks only when it is the whole shell command. A call that blocks inside another call or a `begin ... end` block is an error, and USE undoes the command. No journey drives it.
- `resume` is not written to the session history, so `write` of a session does not replay it.
- Each `resume` empties the undo and redo stacks, so `undo` after a finished call prints `Error: nothing to undo`.
- The compile errors for an await inside an `if` and for a condition that is not Boolean have no journey here.
