# Powerset operation

A user writes `s->powerset()` on a `Set(T)` and gets the set of all subsets of `s`, typed `Set(Set(T))`. This is TLA+'s `SUBSET s`. A `Bag`, a `Sequence` or an `OrderedSet` is refused at compile time. A set with more than 16 elements gives an explicit evaluation error, never a hang or a truncated set. USE never reports a wrong family of subsets as a success.

## Sub-features

- `powerset-values` gives `Set{Set{}}` for `Set{}` and every subset for `Set{1,2}`, typed `Set(Set(Integer))`.
- `powerset-size` gives `2^n` elements, as `->size()` shows.
- `powerset-use` works with `includes`, `exists`, `forAll` and `select` on the result, and over `Item.allInstances()`.
- `powerset-refused` refuses a `Bag` or `Sequence` receiver, and a call with an argument. An `OrderedSet` is refused too.
- `powerset-undefined` gives `null : OclVoid` for an undefined receiver.
- `powerset-limit` answers for 16 elements and prints an evaluation error for 17, in a query and in a `!` statement.
- `powerset-name` keeps `powerset` usable as an attribute name and as an operation name of a model class.

## How to get to it (user POV)

- Type `?s->powerset()` at the USE shell, where `s` is a `Set` expression.
- Write `s->powerset()` in an invariant, a pre- or postcondition, or a SOIL statement.
- Write `bag->asSet()->powerset()` for a bag.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`. The jar must be built from a checkout that has `Op_set_powerset`.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/powerset <evidence>/powerset` must print `PASS`.
- **Values.** `?Set{}->powerset()` gives `-> Set{Set{}} : Set(Set(OclVoid))`. `?Set{1,2}->powerset()` gives `-> Set{Set{},Set{1},Set{2},Set{1,2}} : Set(Set(Integer))`. `?Set{1,2,3}->powerset()->size()` gives `-> 8 : Integer`.
- **Use in expressions.** `includes(Set{1})` gives `true`. `includes(Set{3})` gives `false`. `exists(s | s->size() = 2)` gives `true`. `forAll(s | s->includesAll(Set{1}))` gives `false`. `select(s | s->size() = 2)` over `Set{1,2,3}` gives the three pairs.
- **Refusal.** `?Bag{1,2}->powerset()` prints ``<input>:1:10: Undefined operation `Bag(Integer)->powerset()'.`` The `Sequence` form prints the same text with its own type and column. `?Bag{1,1,2}->asSet()->powerset()` works.
- **Undefined receiver.** `?oclUndefined(Set(Integer))->powerset()` gives `-> null : OclVoid`.
- **Limit.** `?Set{1..16}->powerset()->size()` gives `-> 65536 : Integer`. With `Set{1..17}` the query prints `-> Could not evaluate. powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.` The statement `!i1.powerset := Set{1..17}->powerset()->size()` prints ``Error: Evaluation of expression `Set {1..17}->powerset->size' failed due to following reason:`` and the same reason on a line indented by two spaces. Then `?i1.powerset` still gives the old value `3`.
- **Objects and the free name.** After `!new Item('i1')` and `!new Item('i2')`, `?Set{i1,i2}->powerset()` gives `Set{Set{},Set{i1},Set{i2},Set{i1,i2}} : Set(Set(Item))`. The model's attribute `powerset` and operation `powerset()` still work. `?i1.powerset` gives `3` and `?i1.powerset()` gives `7`.
- **Proof.** The run prints `PASS` and `verdict` holds `PASS`.

For the promise over every subset of a small universe, run `verify-powerset`.

## Gotchas

- A limit error is not an exit status. USE exits `0`. Read the error line and a `?` query after it.
- `check` counts an invariant whose evaluation throws the limit error as `N/A`, not as a failure. A model invariant over a set of more than 16 elements can therefore pass `check` unseen. This is a known problem of USE, not of this feature.
- `OrderedSet` is not a set in USE's type system, so `OrderedSet{1,2}->powerset()` is refused. The journey does not drive it. Use `->asSet()`.
- The printed result lists the subsets in USE's set order, by size and then by element, not in insertion order.
