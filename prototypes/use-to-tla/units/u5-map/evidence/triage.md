# U5 triage: the form of a finite map in USE

Class D4: a new type, a new literal and three operations in USE's OCL, used by every later TLA+ unit that keeps state in a function.

## Chosen

| Form | TLA+ judge | Why it is in the slice |
|---|---|---|
| Type `Map(K, V)` | a function with domain in K and range in V | A Map-valued attribute needs a type. |
| Literal `Map{k1 \|-> v1, ..., kn \|-> vn}`, n >= 1 | `Put(...Put(k1 :> v1, k2, v2)..., kn, vn)` | Gives an attribute its first value. |
| `m->put(k, v)` | `(k :> v) @@ m` | The only update. It adds or replaces a key. |
| `m->get(k)` | `m[k]` with k in `DOMAIN m` | Reads a value. |
| `m->keys()` | `DOMAIN m` | Needed to state what `get` may read. |

Settled semantics:
- Conformance is covariant in K and V, like `Set` and `Tuple`. `Map(K, V)` also conforms to `OclAny`.
- Equality is equality of the pair sets. Key order in the literal does not matter.
- `?` prints `Map{k |-> v, ...} : Map(K, V)` with keys in `Value.compareTo` order, the order `Set` prints in.
- A repeated key in a literal keeps its last value, as the put chain gives.
- `get` on a missing key is undefined (`null : OclVoid`). TLC stops with an error on `f[x]` outside `DOMAIN f`. The translator must keep that explicit: guard `get` with `DOMAIN` or refuse. It must never emit a bare `f[x]` that USE can reach with a missing key.
- An undefined key or value makes the literal or the `put` undefined. USE's OPERATION kind already gives this for `put` and `get`.

## Rejected, each with its message today

| Form | Why out | Message the tried build gives |
|---|---|---|
| `Map{p in S \| e}` (TLA+ `[p \in S \|-> e]`) | Needs a binding expression and a new visitor method. The literal plus `put` reaches every finite map. Next unit. | `mismatched input 'in' expecting \|` |
| `Map{}` | Needs a typed empty form and void conformance. | `no viable alternative at input '}'` |
| `@@` as a USE operation (merge) | `put` covers the slice. A general merge is not needed. | no syntax for it; not measured |
| `Map` as a keyword | Breaks `class Map` in ShellIT `t086`, `t101` and the `Lists` example. `Map` stays an identifier, gated in the grammar by its text. | none, rejected by design |
| `put` translated as `[f EXCEPT ![k] = v]` | TLC leaves `f` unchanged when k is outside `DOMAIN f` (measured, `probes/MapAttr.tla`). That is silent loss of the new key. | translator rule, not a USE message |
| Function sets `[S -> T]` | Unit U6. | n/a |

## Blast radius

- Grammar: `primaryExpression` gets a first alternative gated by `"Map".equals(input.LT(1).getText())` and `options { k = 4; }`. Without the text gate, `IDENT {` steals the qualifier syntax `!insert (m{1}, x) into A` of SOIL. Without `k = 4`, ANTLR's LL(*) analysis of that decision fails (5 build errors, measured). With both, ANTLR reports 0 warnings and every grammar (USE, Soil, ShellCommand, Generator, TestSuite) builds. A variable or object named `Map` followed by `{` would now parse as a literal. No test has that.
- `type` gets `IDENT ( type , type )`. Any other name is refused by `ASTMapType` with a message.
- `|->` is the two existing tokens `BAR ARROW`. The lexer is unchanged.
- `->` on a Map gives no "single value" warning. The dot form `m.get(k)` also works.
- `ExpressionVisitor` gains a default `visitMapLiteral` that throws `UnsupportedOperationException`. Visitors outside use-core, the ModelValidator's included, still compile and fail loudly on a map literal instead of skipping it. `ExpressionPrintVisitor` and `AbstractCoverageVisitor` implement it.
- use-core: 449 tests, 0 failures. ShellIT: 262 tests, 0 failures.
