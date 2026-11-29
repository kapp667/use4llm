# TLA+ and PlusCal inventory against USE

The goal is a USE language that contains the modeling subset of TLA+ and PlusCal, so that a TLA+ spec at their full modeling power compiles from a USE model. The 14 notions of `coverage.tsv` came from what our probes needed. This inventory measures USE against TLA+ itself.

## How the list is built

`tla-inventory/extract.py` reads `tla2tools.jar` as a zip file and runs none of its code. It takes 535 names from six places:

- SANY's built-in operators, the string constants of `tla2sany/semantic/BuiltInOperators`.
- SANY's token images, `TLAplusParserConstants.tokenImage`.
- The operators each standard module defines, from `tla2sany/StandardModules/*.tla`.
- The PlusCal keywords that `pcal/ParseAlgorithm` compares tokens with.
- The PlusCal statement kinds, one `pcal/AST$<Kind>` class each.
- The keywords of a TLC configuration file, `tlc2/tool/impl/ModelConfig`.

A table in the script groups the names into 91 modeling constructs. It sets aside 37 proof-only names (TLAPS: `THEOREM`, `PROOF`, `BY`, `QED`, `PICK`, `SUFFICES`, `ASSUME ... PROVE` steps), 120 lexical names (punctuation, comments, Unicode spellings of ASCII tokens, the trace-explorer modules) and 39 tool-only names (`TLCGet`, `TLCExt`, `Json`, `Randomization`, `ALIAS`, `POSTCONDITION`). The script exits 1 if a name of the jar is in no group and no scope, or if the table names something the jar lacks.

`tla-inventory/tla-inventory.tsv` has one row per construct, written by hand. Each `native` or `translated` cell cites a grammar or translator file and line. `tla-inventory/coverage.py` checks the cells and the construct names against the extract, then scores them.

```
python3 -I tla-inventory/extract.py <tla2tools.jar> tla-inventory/extract.tsv
python3 -I tla-inventory/coverage.py
```

## Score

| `use_today` | rows | `target_form` | rows |
|---|---|---|---|
| native | 15 | ocl | 51 |
| translated | 42 | native-extension | 18 |
| annotation | 11 | annotation | 12 |
| none | 23 | out-of-scope | 10 |

The score is 60.5 of 81 in-scope constructs, 75% [measured]. Native or translated counts 1, annotation 0.5, none 0.

| Category | Score |
|---|---|
| expression | 32.0 of 36 |
| PlusCal | 11.5 of 17 |
| model checking | 6.0 of 10 |
| structure | 5.0 of 7 |
| action | 3.0 of 5 |
| temporal | 2.0 of 5 |
| state | 1.0 of 1 |

The 75% overstates USE. Every row weighs the same, and expressions are 36 of the 81 rows. A `native` row counts 1 even when the translator refuses it: records, Cartesian product, `SortSeq`, `SubSeq`, procedure calls and macros. What a TLA+ author misses most is in the PlusCal, action and temporal rows, and in the Map type.

The 10 out-of-scope rows are unbounded quantifiers, reals, `IsFiniteSet`, `\cdot`, `\EE` and `\AA`, `-+->`, `LAMBDA`, higher-order operator parameters, `LOCAL` and PlusCal `print`. TLC checks none of the first six [inferred for `\cdot` and `-+->`]. The other four change no behavior that TLC checks.

## Constructs with no form in USE, by modeling value

The order is a judgment [inferred]. It ranks how often a TLA+ spec needs the construct and whether a workaround exists.

1. **Function construction `[x \in S |-> e]`.** A function over objects is an attribute. A function over values, such as `pc[self]` or `msgs[p]`, has no type in USE.
2. **PlusCal `either`/`or`.** A step today is a function of the state, so USE cannot write a choice between actions.
3. **PlusCal `with x \in S`.** SOIL `for` is deterministic, and the translator refuses it on an unordered collection.
4. **Function set `[S -> T]`.** USE typing covers `TypeOK`, but `\E f \in [S -> T]` has no form.
5. **`ENABLED`.** The precondition of an operation decides it, but no OCL expression asks it.
6. **`SUBSET`.** `\E s \in SUBSET S` is the usual way to choose a set.
7. **PlusCal `assert`.** TLC reports a failed assertion with its trace. SOIL has no assert statement.
8. **`:>` and `@@`.** These are function literals and need the Map type.
9. **PlusCal `goto`.** The workaround is `while` and `if` over a phase attribute.
10. **`ASSUME` on constants.** It needs value constants first.

Lower value: `<<A>>_v` outside `WF`, `ACTION_CONSTRAINT`, `VIEW`, real-time bounds (an attribute `now` and an invariant express them) and TLC `Print`/`Assert`.

## Smallest grammar change per native extension

Each new word below is a contextual keyword. It is an `IDENT` with a predicate, like `keyLabel` at `SoilBase.gpart:326` and `keyInit` at `USEBase.gpart:584`. A model that uses the word as a name still parses, so none of these changes breaks a model USE accepts today [inferred]. The USE test suite is the check. The one exception is `Map`, which becomes a type name, so a user class named `Map` would clash. `powerset` and the other new collection operations shadow nothing, because a model cannot define collection operations.

| Construct | USE snippet | Grammar file |
|---|---|---|
| `CONSTANT`, `ASSUME` | `constants N : Integer assume N > 0` after `model M` | `USEBase.gpart` |
| `INSTANCE ... WITH` | `refines Atomic map Atomic::Account::balance = self.ledger->sum()` | `USEBase.gpart` |
| `SUBSET` | `s->powerset()`, a standard operation, so no grammar change | none |
| Function values | `pc : Map(Proc, Integer) init = Map{p in Proc.allInstances() \| 0}` | `OCLBase.gpart` |
| Application, `DOMAIN`, `EXCEPT` | `pc->get(p)`, `pc->keys()`, `pc := pc->put(p, 2)` | none, standard operations |
| `[S -> T]` | `exists f : Map(S, T) \| ...`, typed by the Map type | `OCLBase.gpart` |
| `:>`, `@@` | `Map{1 \|-> 'a', 2 \|-> 'b'}` | `OCLBase.gpart` |
| `ENABLED` | `enabled self.lock.acquire()` | `OCLBase.gpart` |
| Initial `x \in S` | `x : Integer init in Set{0..3}` | `USEBase.gpart` |
| `await`, `when` | `await self.lock.free;` | `SoilBase.gpart` |
| `either`/`or` | `either self.x := 1 or self.x := 2 end` | `SoilBase.gpart` |
| `with` | `with v in self.free do self.held := v end` | `SoilBase.gpart` |
| `goto` | `goto Retry;` after `label Retry:` | `SoilBase.gpart` |
| `assert`, TLC `Assert` | `assert self.count >= 0;` | `SoilBase.gpart` |
| `process` | `@tla(fair="weak") process Caller[2] var lock : Lock begin label A: await lock.free; lock.free := false end end` | `USEBase.gpart` |

The grammar is the smallest part of each change. `either`, `with` and the initial `in` need a SOIL evaluator that picks one branch per run, and the translator needs relational steps (`gaps.md` notion 6). `await` and `process` need the stop-and-resume evaluator of `gaps.md` notions 4, 5 and 7. The Map type needs a new value class and its typing.

## Where the inventory contradicts `gaps.md` and `coverage.tsv`

- `gaps.md` says the inventory finds no notion beyond the reference list. The jar adds function values, `[S -> T]`, `SUBSET`, `ENABLED`, `assert`, `goto` and value constants with `ASSUME`.
- `coverage.tsv` notion 14 says constants are written in USE. Only object pools are (`Settings.java:288`). A value constant `N` has no form.
- `gaps.md` notion 11 costs temporal properties as grammar, metamodel and evaluator. USE cannot judge liveness on finite traces, so the target is annotation, which already exists (`Ops.java:313`).
