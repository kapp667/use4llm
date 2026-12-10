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

There are two scores because they answer two questions. `probe.sh` settles the first. It runs `tlaops` on grouped probe models in `tla-inventory/probes/`, then SANY and TLC on the spec that `tlaops` writes. A row is `generated` when its probe translates with 0 refusals and TLC parses the spec. It is `annotation-generated` when only an `@tla` annotation produces it, `refused` when the translator stops with a message, and `no-form` when USE cannot write it. A group row counts `generated` only if every operator in the group translates.

| `tla_today` | rows | `use_today` | rows | `target_form` | rows |
|---|---|---|---|---|---|
| generated | 41 | native | 15 | ocl | 51 |
| annotation-generated | 11 | translated | 42 | native-extension | 18 |
| refused | 13 | annotation | 11 | annotation | 12 |
| no-form | 26 | none | 23 | out-of-scope | 10 |

Each in-scope row has a `judge` and a `use_evaluates` cell, and `coverage.py` prints three numbers [measured]:

- TLA+ side: **49 of 81**. The construct is written in the model and `tla_today` is `generated`. A TLC-judged row written as an annotation counts as written, and `annotation-generated` counts as generated.
- USE checker side: **53 of 67** rows with `judge` `use` or `both`. USE's own checker evaluates the construct.
- Complete: **49 of 81**, 60%. Both sides a row needs hold.

32 rows miss the TLA+ side and 14 miss the USE side. `coverage.py` lists both groups. The two scores of I2 print last, marked superseded: 46.5 of 81 reaching TLA+ and 60.5 of 81 that USE can write. The 0.5 for an annotation penalised rows such as fairness and `[]`, which only TLC can judge.

Complete rows by category: expression 22 of 36, PlusCal 9 of 17, model checking 6 of 10, structure 4 of 7, temporal 4 of 5, action 3 of 5, state 1 of 1.

The I2 table, superseded:

| Category | Reaches TLA+ | USE can write |
|---|---|---|
| expression | 22.0 of 36 | 32.0 of 36 |
| PlusCal | 9.0 of 17 | 11.5 of 17 |
| model checking | 4.5 of 10 | 6.0 of 10 |
| structure | 5.0 of 7 | 5.0 of 7 |
| action | 3.0 of 5 | 3.0 of 5 |
| temporal | 2.0 of 5 | 2.0 of 5 |
| state | 1.0 of 1 | 1.0 of 1 |

The runs lowered the I2 score by 14 points, all in expressions and PlusCal. `coverage.py` no longer lists those 15 rows. `probe_check.py` still checks each probe.

## Who judges what

The ModelValidator validates its own responsibility and is not part of this measure. The question is what TLA+ asks USE's checker to make conform and what only TLC can judge.

- `use` (62 rows): a property of one state or one step that USE evaluates when it runs the model. These are OCL values and operators, invariants, `Init`, assignments, `if`, `while`, and what a step does (`await` blocks a step, `either` and `with` choose one, `assert`, `assume` on constants).
- `tlc` (14 rows): only exhaustive exploration or infinite behaviours judge it. These are `Permutations and SYMMETRY`, `real-time bounds`, `<<A>>_v`, `ENABLED`, `always []`, `eventually <>`, `leads-to ~>`, `WF and SF`, `PROPERTY`, `CONSTRAINT`, `ACTION_CONSTRAINT`, `CHECK_DEADLOCK`, `VIEW` and `PlusCal fair process`. `<<A>>_v` and `ENABLED` appear here because TLA+ uses them only inside fairness and temporal formulas.
- `both` (5 rows): USE runs one behaviour and must agree with TLC, which explores all. These are `INSTANCE ... WITH`, `INIT and NEXT or SPECIFICATION`, `PlusCal algorithm`, `PlusCal label` and `PlusCal process`.

`use_evaluates` is `n/a` for the 14 `tlc` rows. For the others it is `yes` when the USE grammar or evaluator carries the construct, with the file and line in `use_eval_evidence`, or the phase note for the `label` statement. It is `no` for 14 rows: `CONSTANT declaration`, `ASSUME on constants`, `INSTANCE ... WITH`, `SUBSET (powerset)`, `function construction`, `function set [S -> T]`, `function literals :> and @@`, `TLC Print and Assert`, `PlusCal either/or`, `PlusCal with`, `PlusCal await/when`, `PlusCal goto`, `PlusCal process` and `PlusCal assert`. Each needs a change in the USE grammar or evaluator, not only in the translator. `judge_note` gives the reason when the class is not obvious.

- Refused, though I1 scored them `native` or `translated`: `CHOOSE x \in S` over a set, `UNION`, Cartesian product, records, record sets, natural arithmetic (`^` yields Real), `Len`/`Append`/`Head`/`Tail`/`\o` (`Tail` and `\o` fail), `SubSeq`, Bags (a Bag literal fails), `SortSeq`, procedure calls and macros (any operation call statement fails).
- `PlusCal await/when` was `annotation` and is `no-form`, because a `pre` guards entry only.
- `CHECK_DEADLOCK` was `translated` and is `no-form`, because `tlaops` writes `FALSE` and has no key.
- `PROPERTY` was `translated` and is `annotation-generated`, because only `@tla(property)` produces it.

The 10 out-of-scope rows are unbounded quantifiers, reals, `IsFiniteSet`, `\cdot`, `\EE` and `\AA`, `-+->`, `LAMBDA`, higher-order operator parameters, `LOCAL` and PlusCal `print`. TLC checks none of the first six [inferred for `\cdot` and `-+->`]. The other four change no behavior that TLC checks.

Four probe constraints limit what one model can show. `symmetry` and `bound` are refused together with temporal properties. `refines` needs a `calls` line. A labelled operation needs `calls="N"`, or `tlaops` refuses the whole model. A labelled callee fails to compile in the segment model (`probes/calls.use`).

## Citations checked

I2 read every `native` and `translated` citation of I1 against the files. These were wrong and are corrected in `tla-inventory.tsv`.

- `Len, Append, Head, Tail, \o`: `Translator.java:725` is string length. The sequence size is at `:831`.
- `Cardinality`: `Translator.java:725` should be `:831`.
- `INVARIANT`: `Ops.java:46` should be `Ops.java:448`.
- `PROPERTY`: `Ops.java:450` is only `Refines`. The property operators are at `:449` and `:450`.
- `integer range a..b`: `StandardOperationsNumber.java:580` is `div`. The range is `OCLBase.gpart:519`.
- `primed variable`: `Ops.java:290` should be `Ops.java:640` and `:674`.
- `Bags`: `Translator.java:269` should be `:270`.
- `PlusCal fair process`: `Ops.java:203` should be `:206`.

Three citations are loose but kept: `Ops.java:313` (a javadoc line), `Ops.java:186` and `Split.java:31`. The check was a reading, so `probe.sh` does not repeat it.

## Constructs refused or with no form, by modeling value

The order is a judgment [inferred]. It ranks how often a TLA+ spec needs the construct and whether a workaround exists. USE can write rows 5 to 8 and the translator refuses them. USE cannot write the others.

1. **Function construction `[x \in S |-> e]`** (no-form). A function over objects is an attribute. A function over values, such as `pc[self]` or `msgs[p]`, has no type in USE.
2. **PlusCal `either`/`or`** (no-form). A step today is a function of the state, so USE cannot write a choice between actions.
3. **PlusCal `with x \in S`** (no-form). SOIL `for` is deterministic, and the translator refuses it on a set.
4. **PlusCal `await`/`when`** (no-form). A `pre` guards entry only, so a process cannot block mid-body.
5. **Records and record sets** (refused: Tuple type). Records are the usual TLA+ message and state shape.
6. **`CHOOSE x \in S` over a set** (refused: `any` on an unordered collection).
7. **`Tail`, `SubSeq` and `\o`** (refused: `subSequence` and `union` on a sequence). `Append` and `Head` work.
8. **Procedure calls and macros** (refused: an operation call statement).
9. **Function set `[S -> T]`** (no-form). `\E f \in [S -> T]` has no form.
10. **`ENABLED`** (no-form). The precondition of an operation decides it, but no OCL expression asks it.

Lower value: `SUBSET`, `UNION`, Cartesian product, `SortSeq`, Bags, `^`, `:>` and `@@`, PlusCal `assert` and `goto`, `ASSUME`, `<<A>>_v` outside `WF`, `ACTION_CONSTRAINT`, `VIEW`, `CHECK_DEADLOCK` (fixed to `FALSE`), real-time bounds (an attribute `now` and an invariant express them) and TLC `Print` and `Assert`.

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
