# Functions operation

A user writes `s->functions(t)` on two sets and gets every total map from `s` to `t`, typed `Set(Map(K, V))`. This is TLA+'s function set `[S -> T]`, and `s->functions(t)->exists(f | e)` is `\E f \in [S -> T] : e`. Each map has exactly the keys of `s`. An empty domain gives one empty map. An empty range with a non-empty domain gives no map. A result above 65536 maps is an explicit error, and a set that holds an undefined element gives an undefined result. USE never answers with a partial map or with a map missing from the set.

## Sub-features

- `functions-values` prints every total map once, in sorted order, and `size()` is `|t|^|s|`.
- `functions-quantify` works with `exists`, `forAll` and `includes`, with or without a declared iterator type. A partial map is not in the set.
- `functions-empty` gives `Set{Map{}}` for an empty domain, and `Set{} : Set(OclVoid)` for an empty range and a non-empty domain.
- `functions-limit` accepts 65536 maps and refuses 66049 maps with a `Could not evaluate.` line.
- `functions-undefined` gives `null : OclVoid` when either set holds `null`.
- `functions-refused` refuses, at compile time, an argument that is not a Set and a receiver that is a Bag.
- `functions-attribute` tests a map-valued attribute for membership.

## How to get to it (user POV)

- Type `? Set{1, 2}->functions(Set{'a', 'b'})` at the USE shell.
- Write `s->functions(t)->exists(f | ...)` in an invariant, a pre- or postcondition, or a SOIL statement.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`. The jar must be built from a checkout whose `StandardOperationsSet` has `Op_set_functions`.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/functions <evidence>/functions` must print `PASS`.
- **Values.** `? Set{1, 2}->functions(Set{'a', 'b'})` gives `-> Set{Map{1 |-> 'a', 2 |-> 'a'},Map{1 |-> 'a', 2 |-> 'b'},Map{1 |-> 'b', 2 |-> 'a'},Map{1 |-> 'b', 2 |-> 'b'}} : Set(Map(Integer, String))`. `->size()` gives `-> 4 : Integer`.
- **Quantify.** `->exists(f | f->get(1) <> f->get(2))` and `->forAll(f | f->keys() = Set{1, 2})` give `true`. `->exists(f | f = Map{1 |-> 'a'})` and `->forAll(f | f->get(1) = 'a')` give `false`.
- **Empty.** `? Set{1}->excluding(1)->functions(Set{'a'})` gives `-> Set{Map{}} : Set(Map(Integer, String))`. `? Set{1, 2}->functions(Set{'a'}->excluding('a'))` gives `-> Set{} : Set(OclVoid)`.
- **Limit.** `? Set{1, 2}->functions(Set{1..256})->size()` gives `-> 65536 : Integer`. With `Set{1..257}` it prints `-> Could not evaluate. functions() from a set with 2 elements to a set with 257 elements would have 257^2 elements; the limit is 65536 elements.`
- **Undefined.** `? Set{1, null}->functions(Set{'a'})` and `? Set{1}->functions(Set{'a', null})` give `-> null : OclVoid`.
- **Refusal.** `? Set{1}->functions(3)` prints ``<input>:1:8: Undefined operation `Set(Integer)->functions(Integer)'.`` A `Bag{1}` receiver and a `Sequence{'a'}` argument print the same line with their own types.
- **Attribute.** After `!create s : Sys` and `!s.pc := Map{1 |-> 'a', 2 |-> 'b'}`, `? Set{1, 2}->functions(Set{'a', 'b'})->includes(s.pc)` gives `true`. After `!s.pc := Map{1 |-> 'a'}`, it gives `false`.
- **Proof.** The run prints `PASS` and `verdict` holds `PASS`.

For the promise over every pair of small sets, run `verify-map`.

## Gotchas

- A refused query or a `Could not evaluate.` line is not an exit status. USE exits `0`. Read the line.
- The empty range prints the type `Set(OclVoid)`, not `Set(Map(K, V))`. USE prints the type of an empty set from its elements.
- Write a typed empty set as `Set{1}->excluding(1)`.
- TLA+ has no undefined value. A model whose sets can hold `null` has no `[S -> T]` image, so the translator must refuse it.
