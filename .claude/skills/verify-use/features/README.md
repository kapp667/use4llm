# USE shell verification map

This folder is the maintained source for verifying what the USE shell prints. Read this index before you drive USE. Then use the matching feature file as the recipe.

## Baseline preconditions

- Build `bazel-bin/use-assembly/use_home/lib/use-gui.jar` from this checkout, as `SKILL.md` describes in `Launch`.
- Set `USE_HOME` to a USE 7.5.0 release, or let `ci/journeys/use-home.sh` fetch one.
- Run `.claude/skills/verify-use/scripts/doctor.sh` and require `doctor: worth driving`.

## Driving conventions

- Write each journey as a folder with `model.use`, `commands.cmd`, `expected.txt` and the optional files that `SKILL.md` lists in `Drive`.
- Run it with `.claude/skills/verify-use/scripts/drive.sh <journey dir> <evidence>/<name>`.
- End every command file with `exit`.
- Follow every `!` statement whose effect matters with a `?` query.
- Write `expected.txt` only from a transcript that you checked line by line against the model.

## Proof and skip reporting

- A proof is a `PASS` in `<evidence>/<name>/verdict`, reported with the evidence path.
- A refusal proof shows the error line and an unchanged value after it.
- A model that does not load must show its error and exit status `1`.
- Report a feature without a journey as not verified. Do not report it as verified through another feature's journey.

## Feature entry contract

Each feature file starts with an H1 title and one paragraph about the behavior that the user sees. It then has exactly four H2 sections in this order.

1. `Sub-features` lists short IDs with one line for each behavior.
2. `How to get to it (user POV)` lists every entry point.
3. `Driving it with drive.sh` starts with `Preconditions:` and pairs each action with an exact command and an observable result.
4. `Gotchas` lists traps that can waste or invalidate a run.

## Features

- [Label statement](./label.md) covers `label L: stmt` in operations and in the shell, its refusals and `info model`. Journeys: `label`, `label-duplicate`.
- [Assert statement](./assert.md) covers `assert cond [, 'msg']` in operations and in the shell, its error texts, the undo of the whole command and `info model`. Journeys: `assert`, `assert-label`, `assert-nonbool`.
- [Load a model and check invariants](./load-and-check.md) covers model loading, load errors and `check`. Journeys: `check`, `load-error`.
- [SOIL statements and operation calls](./soil-operations.md) covers `!` statements, `?` queries, operation calls with preconditions and postconditions, and `openter` with `opexit`. Journeys: `soil-ops`.
- [Powerset operation](./powerset.md) covers `Set(T)->powerset()`, its values, its refusal for other collections, the 16-element limit and the free name `powerset`. Journeys: `powerset`. The formal check is `verify-powerset`.
- [Map type](./map.md) covers `Map(K, V)`, its literal, `get`, `keys` and `put`, equality, the undefined cases, the refusals and a map-valued attribute. Journeys: `map`. The formal check is `verify-map`.
- [Functions operation](./functions.md) covers `Set(K)->functions(Set(V))`, the set of all total maps: its values, `exists`, `forAll` and `includes` over it, the empty domain and range, the 65536 limit, the undefined cases and the refusals. Journeys: `functions`. The formal check is `verify-map`.
- [Model constants and assume](./constants.md) covers `constants` and `assume` in a model, the shell command `constants`, the refusal of other commands before it, a false assume, an assignment to a constant and `reset`. Journeys: `constants`, `constants-none`. The formal check is `verify-constants`.
- [Goto statement](./goto.md) covers `goto L` in operation bodies, jumps forward, backward and into `while` and `if`, the refusals and `goto` as a name. Journeys: `goto`, `goto-unknown`, `goto-otherop`, `goto-intofor`. The formal check is `verify-goto`.
- [Await statement and resume](./await.md) covers `await cond` anywhere in an operation body except a `for` body, the shell commands `resume` and `resume N`, and the refusal of `undo` while a call is blocked and of `await` in the shell. Journeys: `await`, `await-nested`, `await-for`. The formal check is `verify-await`.
- [Processes and step](./process.md) covers `process`, `fair process` and `fair+ process` operations, the shell commands `step` and `step p`, a race that loses an update, a lock taken by `await`, the refusals, `write` and a compile error. Journeys: `process`, `process-bad`. The formal check is `verify-process`.
- [Exit status of a quiet run](./quiet-exit.md) covers `use -q`: the status of a clean run that ends with an explicit `exit`, of a script that holds only `exit`, of a failed final check and of an error with no status. Journeys: `quiet-exit`, `quiet-exit-only`, `quiet-check-failed`, `quiet-error`. The formal check is `verify-exit-status`.
- [A call that fails](./failed-call.md) covers what a call that fails leaves behind: the missing result, a refused query, a refused nested call, the caller's `self`, a call inside `openter`, `resume` and `step`. Journeys: `failed-call`. The formal check is `verify-failed-call`.
- [Pause after a refused call](./shell-pause.md) covers the pause that a refused call starts: the first call after an `open`, a state change inside the pause and a file that ends on the refused call. Journeys: `pause-after-open`. The formal check is `verify-shell-pause`.
- [Printed expression](./printed-expression.md) covers `@pre`, the source role and the qualifier in the printed model and in a failure message, `@pre` on an operation called on a collection, and the undefined properties of an object that does not exist in the state read. Journeys: `printed-at-pre`. The formal check is `verify-printed-expression`.
- [Imports](./imports.md) covers a model whose import has a compile error: the errors that USE prints, the exit status with and without `-q`, and `open` in a shell that already holds a model. It also covers the invariant of a superclass that no import names, and the refusal of one type name in two files. Journeys: `import-error`, `import-error-quiet`, `import-error-open`, `import-constraints`, `import-constraints-quiet`, `import-type-clash`. The formal check is `verify-imports`.
- [Annotations](./annotations.md) covers `@name(key="value")` before an element: the refusal of a repeated name or key at the start and by `open`, the exit status, and what `info model` prints. Journeys: `annotation-repeated`, `annotation-repeated-quiet`, `annotation-repeated-open`, `annotation-repeated-open-quiet`. The formal check is `verify-annotations`.
