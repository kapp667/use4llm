# Spec 305: a variable with no binding becomes Undef

Goal: the plugin gives USE's answer or refuses with a message. Base: a17157f0. Models: `models/<name>/m.use`, with USE's script in `use.cmd` where USE is the judge. Command: `tla -check -tlc <jar> out`. Exit codes are read under `-q`: 0 pass, 3 partial pass, 4 refusal or unknown TLC output, 12 violated invariant.

## 1. Behavior today (measured)

`context a : C inv` gives `\A self \in C`, with every use of `a` written `Undef`. The run passes with exit 0, and USE's `check` says FAILED. Three more inputs lose a variable the same way: `new` in one step read after a label (`recnew3`, `procnew`, `proclocal2`), an attribute init that reads `self` inside `if` or a query call (`initself3`, `initquery2`), and a parameter of the init operation (`setupparam`).

USE's meaning, from `models/sem`:

- Each named variable ranges over all instances of the class, independently. Two variables can be the same object: `context a, b : C inv: a <> b` is FAILED with one object.
- With no object, every invariant is OK. An undefined result counts as FAILED.
- With names, `self` does not compile. A bare attribute resolves to a named variable. `context self : C` is legal. A repeated name does not compile.
- An invariant with no name is called `inv1`, `inv2`.

## 2. Behavior required

New test class `org.tzi.use.tla.harness.UnboundVariableTest`, target `//plugins/TlaPlugin:it_UnboundVariableTest` (run `bazel run //tools/buildgen` after adding it). V13 goes in `StepsCoreTest`, target `it_StepsCoreTest`. Judge of V1 to V12: USE's `check`.

| Claim | Model | Expected | Broken variant |
| --- | --- | --- | --- |
| V1 one variable | `one` | exit 12, `Lt after 2 steps`; `Lt == \A c__a \in C : ` | bind `self` only |
| V2 two variables | `two` | exit 12, `Lt after 3 steps` (x = 2 and x = 1); `\A c__a, c__b \in C : ` | bind the first name only |
| V3 three variables | `three` | exit 12, `Lt after 2 steps` (one object at 2, all three on it, or two at 1) | bind two names only |
| V4 same object twice | `same` | exit 12, `Lt after 0 steps` | add `c__a # c__b =>` |
| V5 they hold | `one` with `a.x < 3`; `two` with `< 5`; `three` with `< 7` | exit 0, 9 distinct states | negate the body |
| V6 next to an unnamed one | `mixed` | exit 12, `Un after 2 steps`; `Un` keeps `\A self \in C` | bind `self` as `c__self` |
| V7 undefined result | `undefres` | exit 12, `Lt after 1 steps` | write the body as `# FALSE` |
| V8 `self`, bare attribute, inner variable of the same name | `namedself`, `bare`, `shadow` | exit 12, `Lt after 2 steps` each | use the prefix `it__` (`shadow` fails to parse) |
| V9 `oclIsEnabled()` on a named variable | `enabneg` | exit 12, `Lt after 0 steps` | as V1 |
| V10 `new`, then a label | `recnew3`, `procnew`, `proclocal2` | exit 12, after 2, 2 and 3 steps | leave the target of `new` out of the frame variables |
| V11 init that reads state | `initself3`, `initall2`, `initquery2` | exit 3, `C::y(INIT_READS_STATE),C::Lt(depends C::y)`; `initlet` stays exit 0 | answer true for `IfThen`, `AllOf`, `QueryCall` |
| V12 parameter of the init operation | `setupparam` | exit 4, `UNKNOWN_MODEL_ELEMENT C::setup: a parameter of the init operation, which no caller binds: k of C::setup is not lowered yet` | drop the refusal |
| V13 unbound variable | a lowered model with `VarRead("zz")` in an invariant | `PluginError`: `the variable zz has no declaration in scope` | return `Undef` |
| V14 declared, never assigned (works today) | `decl` | exit 12, `Lt after 2 steps` | do not bind declared variables |

Gate line unchanged: `claims live=72 pending=4 failed=0 surviving-mutants=0`. No row of `coverage.tsv` changes.

## 3. Root cause

- `StateLowering.invariants()` (line 568) never reads `MClassInvariant.vars()`, and `Ir.Invariant` has no place for the names. This is where the names are lost.
- `Emitter.actionsAndChecks()` binds only `self` for an invariant.
- `Emitter.ex()` (line 1262) and `Emitter.undef()` (line 1049) turn a missing binding into `Undef`. This hides every such loss.
- `Emitter.locals()` collects `AssignLocal` and not `Create`, so the target of `new` has no frame variable.
- `StateLowering.closed()` ends with `default -> true`, so an expression it does not know counts as closed.
- `StateLowering.run()` (line 96) lowers the init body and ignores the operation's parameters.

One legitimate case relies on the default: a declared variable that nothing has assigned yet, and `result`. It gets its own form, `Ir.Body.locals`.

## 4. Smallest change

`fix-305.diff`. `Ir.Invariant` holds its variables. `Ir.Body` holds its declared variables, bound to `Undef` on entry. The emitter throws `PluginError` on a variable with no binding. The target of `new` is a frame variable in call records, processes and procedures. `closed()` lists every expression with no default case. An init parameter is refused. In `Emitter`, no operand printing changes, so the change does not touch what issue #299 edits.

One case loses coverage and stays honest: an init that calls a constant query (`initquery`) passed and now gives a partial pass.

No existing test changed its output on the tried diff.

## 5. Found, not fixed

Models in `found/`. The first four pass on a model that USE does not accept.

- `iterundef`: an iterator over a set that holds Undef is marked as always defined, so `if e then ..` gives a value where USE gives undefined.
- `undefrecvq`: a query called on an undefined receiver returns its body's value. USE gives undefined.
- `setuppre2`: a precondition of the init operation is ignored. `procpre`: the same for a procedure (seen as a violation that USE never reaches).
- `querypre2`: a precondition of a query is ignored. USE prints N/A.
- `recreuse`: with `calls="1 reuse"`, a declared variable keeps the value of the previous call. False violation.
- Loud, exit 4: `propparam` (a temporal query with a parameter), `nestedsame` (two nested iterators with one name), `undefin` (`includes` on an undefined set), `undefrecv` (an undefined receiver in the init operation).
- USE itself: `proclocal`, a process that reads a declared, unassigned variable after a label ends in INTERNAL ERROR `unbound variable`.
