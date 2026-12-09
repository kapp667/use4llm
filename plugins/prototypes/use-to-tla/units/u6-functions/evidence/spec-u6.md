# Spec U6: a set of all total maps in USE, the form of TLA+'s `[S -> T]`

Goal: USE is never wrong in silence. A TLA+ spec generated from a USE model must mean what USE does. TLA+ quantifies over function sets, as in `\E f \in [S -> T] : P(f)`. This unit gives USE the thinnest form that TLC can judge: one operation, `s->functions(t)`, used with the existing `->exists` and `->forAll`. The form and the rejected forms are in `triage.md` (D4).

Base: kapp667/use4llm `TLA+` at 100ca91. All files named here sit next to this spec.

## 1. Behavior today

USE has no way to build or quantify over a function set. Today's build (a scratch worktree at 100ca91, before the change) runs `funset.use` with `claims.cmd`. The output is `claims/out-today-all.txt`, exit 0. Every `functions` call fails at type check, for example:

```
claims.cmd> ? Set{1, 2}->functions(Set{'a', 'b'})
<input>:1:11: Undefined operation named `functions' in expression `Set(Integer)->functions(Set(String))'.
```

The roadmap's form and the type-based forms are syntax errors. The change does not touch the grammar, and the tried build prints these lines (`rejected.cmd`, output `claims/out-try-rejected.txt`):

```
rejected.cmd> ? exists f : Map(Integer, String) | true
<input>:line 1:7 no viable alternative at input 'f'
rejected.cmd> ? Map(Integer, String)->allInstances()
<input>:line 1:22 no viable alternative at input 'allInstances'
```

## 2. Semantics, settled by the TLA+ judge

`probes/FunSet.tla` is hand-written. Its `ASSUME`s state claims 1 to 11, 22 and 24 in TLA+, numbered as in section 3. Its variable `pc` ranges over `[S -> T]` with `S = {1, 2}` and `T = {"a", "b"}`.

| USE | TLA+ |
|---|---|
| `s->functions(t)` | `[s -> t]` |
| `s->functions(t)->exists(f \| e)` | `\E f \in [s -> t] : e` |
| `s->functions(t)->forAll(f \| e)` | `\A f \in [s -> t] : e` |
| `s->functions(t)->includes(m)` | `m \in [s -> t]` |
| `f->get(k)`, `f->keys()` | `f[k]`, `DOMAIN f` (unit U5) |
| `Set{}->functions(t)` (typed empty set) | `[{} -> t] = {<<>>}` |
| `s->functions(Set{})`, `s` not empty | `[s -> {}] = {}` |

TLC runs (`probes/run-tlc.sh`, tla2tools pinned in `s3env.sh`, `-workers 1`):
- `FunSet.tla`: exit 0. All 14 `ASSUME`s hold. `PrintT` gives `{<<"a", "a">>, <<"a", "b">>, <<"b", "a">>, <<"b", "b">>}`. TLC reports 4 distinct initial states, 20 states generated, 4 distinct states, and `TypeOK` holds. Output `probes/FunSet.out`.
- `FunSetBroken.tla`, made by `probes/mkbroken.sh`, misses the function `1 :> "b" @@ 2 :> "b"`. Exit 10, `Error: Assumption line 11, col 8 to line 12, col 64 of module FunSetBroken is false.` That `ASSUME` is claim 1. Output `probes/FunSetBroken.out`.

Two facts for the translator, measured here:
- TLC prints a function with domain `1..n` as a sequence. A comparison of TLC output with USE output must read `<<"a", "b">>` as `Map{1 |-> 'a', 2 |-> 'b'}`, as in U5.
- TLA+ has no undefined value. USE's undefined result for a set that holds an undefined element (claims 13 and 14) has no TLA+ image. The translator must refuse such a model or guard it. It must not emit `[S -> T]` for it.

## 3. Behavior required

Run `java -jar use-gui/target/use-gui.jar -H=<USE 7.5.0 home> -nogui -nr funset.use claims.cmd < /dev/null` (wrapper `run.sh`). The tried build gives exit 0. Claim N is command N of `claims.cmd`, and its measured output is `claims/out-try-NN.txt` (cut by `split.sh`). Copy expected lines from those files, never by hand.

| # | Input | Expected output | File |
|---|---|---|---|
| 1 | `? Set{1, 2}->functions(Set{'a', 'b'})` | `-> Set{Map{1 \|-> 'a', 2 \|-> 'a'},Map{1 \|-> 'a', 2 \|-> 'b'},Map{1 \|-> 'b', 2 \|-> 'a'},Map{1 \|-> 'b', 2 \|-> 'b'}} : Set(Map(Integer, String))` | 01 |
| 2 | `? Set{1, 2}->functions(Set{'a', 'b'})->size()` | `-> 4 : Integer` | 02 |
| 3 | `...->exists(f \| f->get(1) <> f->get(2))` | `-> true : Boolean` | 03 |
| 4 | `...->forAll(f \| f->keys() = Set{1, 2})` (total maps only) | `-> true : Boolean` | 04 |
| 5 | `...->exists(f : Map(Integer, String) \| f = Map{1 \|-> 'a', 2 \|-> 'b'})` (declared iterator type) | `-> true : Boolean` | 05 |
| 6 | `...->exists(f \| f = Map{1 \|-> 'a'})` (a partial map is not in the set) | `-> false : Boolean` | 06 |
| 7 | `...->forAll(f \| f->get(1) = 'a')` | `-> false : Boolean` | 07 |
| 8 | `? Set{1}->excluding(1)->functions(Set{'a'})` (empty domain) | `-> Set{Map{}} : Set(Map(Integer, String))` | 08 |
| 9 | `? Set{1, 2}->functions(Set{'a'}->excluding('a'))` (empty range) | `-> Set{} : Set(OclVoid)` | 09 |
| 10 | `? Set{1}->excluding(1)->functions(Set{'a'}->excluding('a'))` | `-> Set{Map{}} : Set(Map(Integer, String))` | 10 |
| 11 | `? Set{1, 2}->functions(Set{1..256})->size()` (at the bound) | `-> 65536 : Integer` | 11 |
| 12 | `? Set{1, 2}->functions(Set{1..257})->size()` (past the bound) | `-> Could not evaluate. functions() from a set with 2 elements to a set with 257 elements would have 257^2 elements; the limit is 65536 elements.` | 12 |
| 13 | `? Set{1, null}->functions(Set{'a'})` | `-> null : OclVoid` | 13 |
| 14 | `? Set{1}->functions(Set{'a', null})` | `-> null : OclVoid` | 14 |
| 15 | `? Set{1}->functions(3)` | ``<input>:1:8: Undefined operation `Set(Integer)->functions(Integer)'.`` | 15 |
| 16 | `? Bag{1}->functions(Set{'a'})` | ``<input>:1:8: Undefined operation `Bag(Integer)->functions(Set(String))'.`` | 16 |
| 17 | `? Set{1}->functions(Sequence{'a'})` | ``<input>:1:8: Undefined operation `Set(Integer)->functions(Sequence(String))'.`` | 17 |
| 18 | `? Set{1, 2}->powerset()->size()` (keeps working) | `-> 4 : Integer` | 18 |
| 19 | `? Map{1 \|-> 'a'}->get(1)` (keeps working) | `-> 'a' : String` | 19 |
| 20 to 22 | `!create s : Sys`, `!s.pc := Map{1 \|-> 'a', 2 \|-> 'b'}`, `? Set{1, 2}->functions(Set{'a', 'b'})->includes(s.pc)` | no output, no output, `-> true : Boolean` | 20 to 22 |
| 23, 24 | `!s.pc := Map{1 \|-> 'a'}`, then the query of claim 22 | no output, `-> false : Boolean` | 23, 24 |
| 25 | ShellIT, all pairs up to `t253`, and the use-core suite | pass unchanged | logs, section 5 |

Claims 3 to 7 abbreviate `? Set{1, 2}->functions(Set{'a', 'b'})` as `...`. The full lines are in `claims.cmd`.

Hidden check for the test writer: drop one map from the enumeration, for example the last one. Claims 1 and 2 must fail, as `FunSetBroken.tla` fails in TLC. A second variant returns partial maps too. Claims 2, 4 and 6 must fail.

## 4. Root cause

Not a bug, a missing feature. `StandardOperationsSet.registerTypeOperations` (`use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsSet.java`, line 33) registers `powerset` as the only operation that enumerates a set of values (`Op_set_powerset`, line 452). No operation builds a set of `MapValue`s. The grammar has no quantifier over a type.

## 5. Smallest change

Tried in a scratch worktree. Diff: `fix-1.diff`, one file, +64 lines, CRLF kept as in the file.

- Add `Op_set_functions` to `StandardOperationsSet.java` and register it after `Op_set_powerset`. Its kind is `OPERATION`, so an undefined receiver or argument gives undefined with no extra code.
- `matches`: two `Set` types, result `Set(Map(K, V))` through `TypeFactory.mkMap`.
- `eval`: return undefined if either set holds an undefined element. Compute `|t|^|s|` and stop the product once it passes 65536. Past 65536, throw `MultiplicityViolationException` with the message of claim 12, as `powerset` does. Otherwise enumerate the maps in odometer order and return a `SetValue`. `SetValue` sorts the maps with `MapValue.compareTo`.

Runs on the tried build (exit codes measured):
- build `mvn -q -B -o -pl use-core,use-gui -am package -DskipTests`: exit 0.
- claims `run.sh`: exit 0, output `claims/out-try-all.txt`. The run after the full rebuild gives the same file.
- `mvn -B -o -pl use-core test`: exit 0, 449 tests, 0 failures.
- ShellIT (the brief's command): exit 0, 265 tests, 0 failures. The run also writes the untracked `docs/archunit-results/cycles-current-failure-report.txt`, as in U5.
- TLC `probes/run-tlc.sh`: `FunSet` exit 0, `FunSetBroken` exit 10.

Tests to copy: a ShellIT pair `use-gui/src/it/resources/testfiles/shell/tNNN.use` + `tNNN.in` from `funset.use` and `claims.cmd`, numbered from `t254`. Build the `.in` from `claims/out-try-NN.txt` the way U5's `gen-pairs.sh` does. Add a use-core unit test next to the U1 powerset test for the count, the empty domain and the bound.

## 6. Found, not fixed

- An empty set prints `Set{} : Set(OclVoid)`, its dynamic type, even when its static type is `Set(Map(Integer, String))` (claim 9). This is USE's existing behavior for every empty set: `? Set{1}->excluding(1)` prints `Set{} : Set(OclVoid)`.
- `Set{1, null}` keeps the undefined element. Any operation that enumerates a set must handle it. `powerset()` builds subsets that hold it, and this spec does not check whether that is right.
- TLC prints a function on `1..n` as a sequence. The U6 translator rule must read both forms, as U5 found.
