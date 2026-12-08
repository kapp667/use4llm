# Spec U5: a finite-map type `Map(K, V)` in USE

Goal: USE is never wrong in silence. A TLA+ spec generated from a USE model with a Map-valued attribute must mean what USE does. This unit gives USE the thinnest finite map that a TLA+ function can judge. The form and the refusals are in `triage.md` (D4).

Base: kapp667/use4llm `TLA+` at de1eec7. All files named here sit next to this spec.

## 1. Behavior today

USE has no map. Both the literal and the type are syntax errors.

- `empty.use` + `today.cmd` (`? Map{1 |-> 'a'}`), output `claims/out-today-literal.txt`, exit 0:
  ```
  <input>:line 1:3 no viable alternative at input '{'
  <input>:line 1:10 no viable alternative at input ''a''
  ```
- `map.use` (attribute `pc : Map(Integer, String)`), output `claims/out-today-attr.txt`, exit 1:
  ```
  map.use:line 5:10 no viable alternative at input '('
  ```

## 2. Semantics, settled by the TLA+ judge

`probes/MapAttr.tla` is hand-written. Its `ASSUME`s state claims 1 to 11 in TLA+, and its state machine is `Sys::step` of `map.use`. `Put(f, k, v) == (k :> v) @@ f`.

| USE | TLA+ |
|---|---|
| `Map(K, V)` | a function, `DOMAIN f \subseteq K` |
| `Map{k1 \|-> v1, ..., kn \|-> vn}` | `Put(...Put(k1 :> v1, k2, v2)..., kn, vn)` |
| `m->put(k, v)` | `(k :> v) @@ m` |
| `m->get(k)`, k in the map | `m[k]` |
| `m->get(k)`, k not in the map | USE: undefined. TLC: error (`probes/GetMissing.out`) |
| `m->keys()` | `DOMAIN m` |
| `m1 = m2` | `m1 = m2` |

TLC runs (tla2tools pinned in `s3env.sh`, `-workers 1`):
- `MapAttr.tla`: exit 0, all 10 `ASSUME`s hold, 73 states generated, 12 distinct (domains {1} and {1, 2} over 3 values: 3 + 9), `TypeOK` and `PutIsExcept` hold. `MapAttr.out`.
- `MapAttrBroken.tla`, where put drops the old keys: exit 12, `TypeOK` violated at `pc = (2 :> "a")`. `MapAttrBroken.out`.
- `GetMissing.tla`: exit 10, `Attempted to apply function: <<"a">> to argument 3, which is not in the domain of the function.` `GetMissing.out`.

Two facts for the translator, measured here:
- `[f EXCEPT ![k] = v]` with k outside `DOMAIN f` leaves f unchanged in TLC, with no error. `put` must translate to `(k :> v) @@ f`, never to `EXCEPT` alone.
- TLC prints a function whose domain is `1..n` as a sequence: `1 :> "a"` prints `<<"a">>`. A comparison of TLC output with USE output must parse both forms.

## 3. Behavior required

Run `java -jar use-gui/target/use-gui.jar -H=<USE 7.5.0 home> -nogui -nr map.use claims.cmd < /dev/null` (wrapper `run.sh`). The tried build gives exit 0. Command N of `claims.cmd` and its output are in `claims/out-try-NN.txt`. Copy expected lines from those files.

| # | Input | Expected output | File |
|---|---|---|---|
| 1 | `? Map{1 \|-> 'a'}` | `-> Map{1 \|-> 'a'} : Map(Integer, String)` | 01 |
| 2 | `? Map{2 \|-> 'b', 1 \|-> 'a'}` | keys print sorted: `-> Map{1 \|-> 'a', 2 \|-> 'b'} : Map(Integer, String)` | 02 |
| 3 | `? Map{1 \|-> 'a'}->put(2, 'b')` | `-> Map{1 \|-> 'a', 2 \|-> 'b'} : Map(Integer, String)` | 03 |
| 4 | `? Map{1 \|-> 'a'}->put(1, 'z')` | `-> Map{1 \|-> 'z'} : Map(Integer, String)` | 04 |
| 5 | `? Map{1 \|-> 'a'}->get(1)` | `-> 'a' : String` | 05 |
| 6 | `? Map{1 \|-> 'a'}->get(3)` | `-> null : OclVoid` (undefined, never a value) | 06 |
| 7 | `? Map{1 \|-> 'a', 2 \|-> 'b'}->keys()` | `-> Set{1,2} : Set(Integer)` | 07 |
| 8 | `? Map{1 \|-> 'a', 2 \|-> 'b'} = Map{2 \|-> 'b', 1 \|-> 'a'}` | `-> true : Boolean` | 08 |
| 9 | `? Map{1 \|-> 'a'} = Map{1 \|-> 'b'}` | `-> false : Boolean` | 09 |
| 10 | `? Map{1 \|-> 'a', 1 \|-> 'b'}` | last value wins: `-> Map{1 \|-> 'b'} : Map(Integer, String)` | 10 |
| 11 | `? Map{1 \|-> null}` | `-> null : OclVoid` | 11 |
| 12 | `? Map{1 \|-> 'a'}->get('x')` | ``<input>:1:16: Undefined operation `Map(Integer, String).get(String)'.`` | 12 |
| 13 | `? Map{1 \|-> 'a'}->put(1, 2)` | ``<input>:1:16: Undefined operation `Map(Integer, String).put(Integer, Integer)'.`` | 13 |
| 14 | `? Map{}` (refused) | `<input>:line 1:4 no viable alternative at input '}'` | 14 |
| 15 | `? Map{p in Set{1} \| 0}` (refused) | `<input>:line 1:6 mismatched input 'in' expecting \|` | 15 |
| 16 | `? Set{1, 2}` (keeps working) | `-> Set{1,2} : Set(Integer)` | 16 |
| 17 | `? Tuple{a = 1}` (keeps working) | `-> Tuple{a=1} : Tuple(a:Integer)` | 17 |
| 18 | `!create s : Sys`, `? s.pc` | `-> null : OclVoid` | 18, 19 |
| 19 | `!s.pc := Map{1 \|-> 'a'}`, `!s.step(2, 'b')`, `!s.step(1, 'z')`, `? s.pc` | `-> Map{1 \|-> 'z', 2 \|-> 'b'} : Map(Integer, String)`, the value of the last `ASSUME` of `MapAttr.tla` | 20 to 23 |
| 20 | `? s.pc->get(2)` | `-> 'b' : String` | 24 |
| 21 | `!s.pc := Map{'x' \|-> 'a'}`, then `? s.pc` | ``<input>:1:0: Type mismatch in assignment expression. Expected type `Map(Integer, String)', found `Map(String, String)'.`` and the value of claim 19 unchanged | 25, 26 |
| 22 | ShellIT `t086` and `t101` (`class Map`, qualifier `m{1}`) | pass unchanged | ShellIT |

Hidden check for the test writer: replace `put` by a version that drops the old keys. Claims 3 and 19 must fail, as `MapAttrBroken.tla` fails in TLC.

## 4. Root cause

Not a bug, a missing feature. `OCLBase.gpart` has no map type or literal: `type` (line 601) knows simple, collection, tuple and model-qualified types, and `primaryExpression` (line 270) has no `IDENT {` form. No `Type`, `Value` or `OpGeneric` exists for a map (`uml/ocl/type`, `uml/ocl/value`, `OpGeneric.registerOperations`).

## 5. Smallest change

Tried in a scratch worktree. Diff: `fix-1.diff`, 13 files, +472 -2.

- `MapType` (covariant conformance, least common supertype, `Map(K, V)` print) and `TypeFactory.mkMap`.
- `MapValue`: an immutable map sorted by key, printed `Map{k |-> v, ...}`, equal on pairs.
- `ExpMapLiteral`, `ASTMapLiteral` and `ASTMapType`. `Map` stays an identifier. Both AST classes refuse any other name with a message.
- `StandardOperationsMap` with `get`, `keys` and `put`, registered in `OpGeneric`.
- Grammar: `mapType` in `type`, and `mapLiteral` as the first alternative of `primaryExpression`, gated on the text `Map`, with `options { k = 4; }`. ANTLR reports 0 warnings.
- `ExpressionVisitor.visitMapLiteral` as a default method that throws. `ExpressionPrintVisitor` and `AbstractCoverageVisitor` implement it.
- `ASTOperationExpression`: no "single value" warning for `->` on a Map.

Runs on the tried build (exit codes measured):
- build `mvn -q -B -o -pl use-core,use-gui -am package -DskipTests`: exit 0.
- claims `run.sh`: exit 0, output `claims/out-try-all.txt`.
- `mvn -B -o -pl use-core test`: exit 0, 449 tests, 0 failures.
- ShellIT (the brief's command): exit 0, 262 tests, 0 failures, `t086` and `t101` included. The test run also writes the untracked `docs/archunit-results/cycles-current-failure-report.txt`, which names no new class.

Tests to copy: a ShellIT pair `use-gui/src/it/resources/testfiles/shell/tNNN.use` + `tNNN.in` with `map.use` and `claims.cmd`. A use-core unit test next to the U1 powerset test for `MapValue` equality and order.

## 6. Found, not fixed

- TLC prints a function on `1..n` as a sequence (`<<"a">>`). The U5 translator must read both forms.
- `[f EXCEPT ![k] = v]` silently ignores a key outside `DOMAIN f` in TLC. Any translator rule that emits `EXCEPT` for a USE update that can add a key is wrong in silence.
- USE's undefined value has no type: `get` on a missing key prints `null : OclVoid`, not `null : String`. This is USE's existing convention, kept here.
- The shell run of `run.sh` without `< /dev/null` waits on stdin after the script and never exits.
