# U6 triage: the form of a function set in USE

Class D4. The unit adds one OCL operation to USE's `Set`. Every later TLA+ unit that quantifies over functions uses it.

## Chosen

| Form | TLA+ judge | Why it is in the slice |
|---|---|---|
| `s->functions(t)`, with `s : Set(K)` and `t : Set(V)`, of type `Set(Map(K, V))` | `[S -> T]` | One operation gives the set. The quantifiers come for free. |
| `s->functions(t)->exists(f \| e)` | `\E f \in [S -> T] : e` | The existing iterator, unchanged. |
| `s->functions(t)->forAll(f \| e)` | `\A f \in [S -> T] : e` | The existing iterator, unchanged. |

The domain and the range are set values, as in TLA+, where `S` and `T` are sets and not types. A type such as `Map(Integer, String)` names an infinite set, so a quantifier over a type cannot be enumerated.

Settled semantics, each one checked by `probes/FunSet.tla` or measured on the tried build:
- The result holds the total maps only. Each map has the domain `s`, exactly as in `[S -> T]`. A partial map is not in the result.
- `K` and `V` are any element types that `Set` accepts. The operation takes `Set` on both sides. A `Bag`, a `Sequence` or a non-collection argument has no match, so USE reports `Undefined operation`.
- An empty domain gives one element, the empty map: `Set{Map{}}`. TLA+ gives `[{} -> T] = {<<>>}`. The U5 literal `Map{}` stays refused. The empty map exists only as a value, and it prints as `Map{}`.
- An empty range with a non-empty domain gives the empty set. An empty domain with an empty range gives `Set{Map{}}`, as `[{} -> {}] = {<<>>}`.
- `?` prints the result as a `Set` of `Map` values, in `MapValue.compareTo` order. That order compares the key lists first, then the value lists. The empty result prints `Set{} : Set(OclVoid)`, as every empty set does in USE today.
- The size bound is 65536 maps, the largest result of `powerset()` (2^16). A larger result is an explicit error with the sizes in the message. The operation never truncates.
- An undefined receiver or argument gives an undefined result. USE's OPERATION kind gives this already. A set that holds an undefined element, on either side, gives an undefined result. That rule follows U5, where an undefined key or value makes a map undefined.

## Rejected, each with its message today

| Form | Why out | Message today (`claims/out-try-rejected.txt`) |
|---|---|---|
| `exists f : Map(S, T) \| e`, the roadmap's form | A new quantifier syntax in `OCLBase.gpart`. It ranges over a type, not over two sets. The operation reaches the same `\E f \in [S -> T]` with no grammar change. | `<input>:line 1:7 no viable alternative at input 'f'` |
| `Map(S, T)->allInstances()` or `Map(S, T).allInstances()` | `allInstances` takes a class. Its domain would be a type, so the set is infinite for `Integer` or `String`. | `<input>:line 1:22 no viable alternative at input 'allInstances'` |
| An iterator variable with a declared map type and no source set | `->exists(f : Map(K, V) \| e)` needs a source collection. A declared type only checks the variable. Claim 5 keeps this form working. | n/a, existing syntax |
| Partial maps, TLA+ `UNION {[D -> T] : D \in SUBSET S}` | `[S -> T]` holds total functions only. `powerset()` and `functions` compose to give partial maps if a model needs them. | n/a |
| `Bag`, `Sequence` or `OrderedSet` as domain or range | TLA+ sets have no order and no duplicates. `asSet()` converts when a model needs it. | `Undefined operation` (claims 16 and 17) |
| A name such as `maps`, `funs` or `->`-free infix `[S -> T]` | `functions` says what the result holds. An infix form needs grammar work. | n/a |

## Blast radius

- One class, `Op_set_functions`, in `StandardOperationsSet.java`, registered next to `Op_set_powerset`. No grammar, type, value or visitor changes. The tried diff is `fix-1.diff`, one file, +64 lines.
- No existing model, ShellIT pair or use-core test calls an operation named `functions` (searched `*.use`, `*.in` and `*.cmd` in the fork).
- The ModelValidator is not touched. What it does with a model that calls `functions` is not measured.
- The translator maps `s->functions(t)` to `[s -> t]`. That rule is translator work, outside this USE change.
