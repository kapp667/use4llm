# U3 Settings steps: unit spec

Goal: the production TLA+ plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. U3 is the first unit that generates TLA+. It lowers the settings steps of the U3 models, emits the module and its cfg with the safety checks, and runs TLC on it. Its 12 handover claims become live, and every construct it does not lower stays an explicit refusal.

Labels: **measured** (run for this spec, transcripts in `evidence/use-transcript.txt` and `evidence/tlc-transcript.txt`), **read** (file and line), **inferred**.

## 0. Facts that bind the design

| # | Fact | Label |
| --- | --- | --- |
| F1 | USE: `undef = undef` is `true`, `undef = 1` is `false`, `undef + 1`, `undef > 0` and `not (undef > 0)` are undefined | measured |
| F2 | USE: `true or undef` is `true`, `false or undef` is undefined, `false and undef` is `false` (Kleene logic) | measured |
| F3 | USE: `Set{1,2}->includes(undef)` is `false`. `Set{1,2}->forAll(k \| k <= undef)` is `false`: an undefined body counts as not true | measured |
| F4 | USE: `if` with an undefined condition runs the `else` branch | measured |
| F5 | USE: an undefined precondition refuses the call. An undefined `assert` fails the call with `Assertion ... is undefined` and undoes it. A class invariant that is undefined is reported `FAILED` by `check` | measured |
| F6 | USE: an empty body `begin end` runs and changes nothing | measured |
| F7 | TLC on the generated form of `probe-constants.use` (`N = 3`, `K = {1, 2}`, deadlock check off): `No error has been found`, 5 distinct states, reachable `n` of the live object `{0, 1, 2, 3}` | measured |
| F8 | The same spec with deadlock checking on reports `Deadlock reached` at `n = 3`. So do the models of b-29, b-33 and b-34, whose last state enables no step (inferred from their preconditions and pools). The handover judges all run with `CHECK_DEADLOCK FALSE` (read: `judges/b/u2/Judge.cfg`, `u3a/JudgeHolds.cfg`) | measured, inferred |
| F9 | `N = 4`: `Invariant Listed is violated`, last state `n = 3`. `N = 0, K = {}`: `Assumption line 13, col 21 to line 13, col 67 of module CPAssume is false`. TLC names the line, not the assumption | measured |
| F10 | A failing `Assert` prints `The first argument of Assert evaluated to FALSE; the second argument was: "<text>"`, exit 14. A violated invariant exits 12 | measured |
| F11 | `TlcRunner` has no parse of an assumption failure or an `Assert` failure yet | read: `tlc/TlcRunner.java`, no match for `ssum` |
| F12 | `Ir.Model` holds only `useName` and `constants(name)`. `Lowering` refuses every class and constant. `TlaGenerator`, `CoreTestPort`, `CheckPlan`, `CheckedModel` and `Prelude` are stubs | read: `api/Ir.java`, `read/Lowering.java`, `core/*.java` |
| F13 | `ModelSettings.checkDeadlock` is a `boolean` that defaults to `true` | read: `read/SettingsDraft.java:79` |
| F14 | The `mutation` column of the 12 U3 rows of `coverage.tsv` is `-`, and `closed-units.txt` holds `U1` only | read |
| F15 | Normalized-token clone runs: generated sample vs `u2/Judge.tla` 12, vs `s6/Judge.tla` 12, steps sample vs `u3a/JudgeHolds.tla` 14; a judge against itself 78. `JudgeHolds.tla` keeps its algorithm in a `(* --algorithm` comment, so a comment-stripping tokenizer sees 16 tokens | measured: `evidence/clone.py` |

## 1. Lots

Each lot is testable when the lots before it are merged in the unit branch. The files are disjoint except where a row says so.

| Lot | Builds | Files | Claims | Its check |
| --- | --- | --- | --- | --- |
| A, lowering | `Ir` types, new `RefusalCode`s with their self-model rows, `SettingsParser` change of `checkDeadlock`, `StateLowering`, `ExprLowering` with `StdOps` rows of U3, `BodyLowering` | `api/**`, `read/**`, `TlaPlugin/model/**`, the generated files that U2's drift check names | L1 to L14, R1 to R33, b-15, b-16 (refusal half) | JUnit through `ReadTestPort` and the reflection test over `MModel`; `gate.sh` with the drift check |
| B, core | `ModelAnalysis` (U3 rules: `Naming`), `Naming`, `CheckPlanner` with `Safety`, `Emitter`, `Prelude`, `TlaGenerator`, `CoreTestPort` | `core/**` | C1 to C10, E1 to E16 | JUnit through `CoreTestPort`; every emitted module passes SANY from the pinned jar |
| C, run and claims | `TlcRunner` parses of F9 and F10, the 12 live claims with their mutations, `closed-units.txt`, the b-12 copy, the clone check, `verify-tla-plugin-steps`, `verify-tla-plugin` and `verify-tla-plugin-model` upkeep | `tlc/**`, `shell/**` (only if b-15's no-file check needs it), `src/test/**/harness/**`, `src/test/resources/**`, `.claude/skills/verify-tla-plugin-steps/` | the 12 handover claims, T1 to T6, K1 to K3, the live check, the formal check | `gate.sh` ends `claims live=14 pending=62 failed=0 surviving-mutants=0` |

## 2. Data shapes

### 2.1 The intermediate model, U3 subset

The shape's `Ir` lands in part. A variant that no U3 claim needs is not added: a later unit adds it with its claim.

```
record Ir.Model(String useName, List<Constant> constants, List<Assume> assumes,
		StateShape state, Optional<InitCall> init, List<Action> actions, List<Invariant> invariants)
record Constant(String name, TypeTag type, Expr value)            // value: a literal made from the session's Value
record Assume(String name, Expr body)
record StateShape(List<Pool> pools, List<AttrVar> attrs, List<AssocVar> assocs)
record Pool(ClassRef cls, PoolSize size)                          // model values <Class>_1 .. <Class>_size
record AttrVar(AttrRef attr, TypeTag type, Optional<Expr> init)   // init: a closed expression (no self, no attribute)
record AssocVar(String name, End first, End second)              // a set of <<first, second>> tuples
record End(String role, ClassRef cls, Multiplicity mult)
record Multiplicity(int lower, OptionalInt upper)                 // upper empty means *
record InitCall(OpRef op, Body body)                              // creates the first object of op's class, then runs body with it as self
sealed interface Action permits CreateStep, CallStep
record CreateStep(ClassRef cls)                                   // @tla(step="new")
record CallStep(OpRef op, List<Expr> pres, Body body)             // @tla(step="call"); pres in declaration order
record Invariant(String name, ClassRef context, Formula body)     // U3: Formula is Holds(Expr) only; At.EVERY_STATE only
record Body(List<Step> steps)                                      // U3: exactly one Step
record Step(LabelRef label, Optional<Expr> await, List<Stmt> stmts) // U3: label = the operation's name, await empty
sealed interface TypeTag permits IntT, BoolT, StrT, ObjT, SetT, SeqT   // U3 subset; BagT, MapT, TupleT later
```

Statements, U3 subset of the sealed `Stmt`:

| Variant | Fields | From USE class | Claim |
| --- | --- | --- | --- |
| `AssignAttr` | `Expr receiver, AttrRef attr, Expr value` | `MAttributeAssignmentStatement` | b-12 |
| `AssignLocal` | `LocalRef v, Expr value` | `MVariableAssignmentStatement` | b-33 |
| `If` | `Expr cond, List<Stmt> then, List<Stmt> otherwise` | `MConditionalExecutionStatement` | b-13 |
| `Assert` | `Expr cond, String message` | `MAssertStatement` | b-34, b-36 |
| `Skip` | none | `MEmptyStatement` | b-14 |
| `Create` | `LocalRef target, ClassRef cls` | `MNewObjectStatement`, and the `MVariableAssignmentStatement` whose value is one (`d := new D`) | b-33 |
| `LinkInsert` | `String assoc, Expr first, Expr second` | `MLinkInsertionStatement` | b-33 |

`MSequenceStatement` is flattened into the list it stands in. `MVariableDeclarationStatement` (`declare`) declares a local whose value is `Undef` until assigned. Every other `MStatement` class reaches the `default` branch.

Expressions, U3 subset of the sealed `Expr`:

| Variant | From | Claim |
| --- | --- | --- |
| `IntLit`, `BoolLit`, `StrLit` | `ExpConstInteger`, `ExpConstBoolean`, `ExpConstString` | b-3, b-12 |
| `UndefLit` | `ExpUndefined` | formal check |
| `SetLit`, `SeqLit` | `ExpSetLiteral`, `ExpSequenceLiteral` of literals | b-3, b-12 (`st`, `q` of the copy) |
| `VarRead` | `ExpVariable` (`self`, a local, an iterator variable) | all |
| `AttrRead` | `ExpAttrOp` | all |
| `ConstRef` | `ExpConstant` | b-3 to b-5 (#190) |
| `Arith(op, a, b)` | `ExpStdOp` `+`, `-`, `*` on two Integers | b-3, b-34 |
| `Compare(op, a, b)` | `ExpStdOp` `=`, `<>`, `<`, `<=`, `>`, `>=` | b-3 to b-5, b-29, b-34, b-36 |
| `BoolOp(op, args)` | `ExpStdOp` `and`, `or`, `not` | b-3, b-4, b-33 |
| `IsUndef(e)` | `ExpStdOp` `isUndefined` | b-33 |
| `SetOp(IN, x, s)` | `ExpStdOp` `includes(Set(Int), Int)` | b-3, b-4 |
| `Quant(FORALL, v, s, body)` | `ExpForAll` over `Set(Int)` | b-3 to b-5 |

`StdOps` gains exactly these rows, each with its claim, and nothing else. `IsUndef` is a variant of its own: the shape's list has none, and `Compare(EQ, e, UndefLit)` would make the emitter's equality depend on an operand kind.

### 2.2 The allow-list of `StateLowering`

One table in the code, one test per refusal code. The reflection test lists the public accessors of `MModel` that return a `Collection` or a `Map` and fails on one that has no row.

| Row | `MModel` accessor | Accepted in U3 | Refused, code (element named) |
| --- | --- | --- | --- |
| A1 | `getImportedModels()` | empty | `IMPORTED_MODEL` (the model) |
| A2 | `dataTypes()` | empty | `DATA_TYPE` (the type) |
| A3 | `getSignals()` | empty | `SIGNAL` (the signal) |
| A4 | `enumTypes()` | empty | `ENUM_TYPE` (the enum) |
| A5 | `classes()`, `generalizationGraph()` | no generalization, not abstract, no state machine | `GENERALIZATION`, `ABSTRACT_CLASS`, `STATE_MACHINE` (the class) |
| A6 | attributes of each class | not derived; type `Integer`, `Boolean`, `String`, a class, `Set` or `Sequence` of `Integer`; `init:` closed | `DERIVED_ATTRIBUTE`, `REAL_TYPE`, `ENUM_TYPE`, `UNKNOWN_TYPE`, `INIT_READS_STATE` (`C::a`) |
| A7 | `associations()` | binary, plain, ends with multiplicity, no qualifier, not ordered, no aggregation, not derived, no end constraint | `ASSOCIATION_CLASS`, `NARY_ASSOCIATION`, `QUALIFIER`, `ORDERED_END`, `AGGREGATION`, `DERIVED_END`, `END_CONSTRAINT` (the association) |
| A8 | operations of each class | a query with an OCL body is accepted and not lowered in U3 unless called; a SOIL body with role `SettingsStep`, `Helper` or the `init` operation, with preconditions | `POSTCONDITION` (`C::op`); a role of an open unit (`ConcurrentCalls`, `ProcessBody`): `UNKNOWN_MODEL_ELEMENT` (`C::op`) |
| A9 | `classInvariants()` | active, not negated, not existential, loaded at run time or not (A12) | `INACTIVE_INVARIANT`, `NEGATED_INVARIANT`, `EXISTENTIAL_INVARIANT` (`C::inv`) |
| A10 | `constants()` | type has a `TypeTag`; value from `Valued` | `REAL_TYPE`, `ENUM_TYPE`, `UNKNOWN_TYPE` (the constant) |
| A11 | `assumptions()` | body lowers through `ExprLowering` | the body's own code |
| A12 | `classInvariants()` entries added by USE's `constraints -load` | lowered as any other invariant: USE's `check` checks them, so the spec checks them (issue 239, item 15) | as A9 |
| A13 | `refinement()` | `null` | non-null: `UNKNOWN_MODEL_ELEMENT` (U9) |

New codes: `IMPORTED_MODEL`, `DATA_TYPE`, `SIGNAL`, `ENUM_TYPE`, `GENERALIZATION`, `ABSTRACT_CLASS`, `STATE_MACHINE`, `DERIVED_ATTRIBUTE`, `UNKNOWN_TYPE`, `INIT_READS_STATE`, the 7 association codes, `POSTCONDITION`, the 3 invariant codes, `UNKNOWN_STATEMENT`, `UNKNOWN_EXPRESSION`, `UNKNOWN_OPERATION`, `FOR_LOOP`, `NESTED_BLOCK`, `NAME_CLASH`, `NAME_RESERVED`. Each gets one `Refusal` row in `tla-plugin.use` with its template.

`BodyLowering` refusals (element `C::op`):

| Statement | Code |
| --- | --- |
| `MWriteLineStatement`, `MReadLineStatement` and any other output or input statement | `OUTPUT_STATEMENT` |
| `MWhileStatement` with no label | `UNLABELLED_WHILE` (`UNLABELLED_WHILE_AWAIT` when it holds an `await`, already a code) |
| `MIterationStatement` (`for`) | `FOR_LOOP` |
| `MBlockStatement` (a `begin ... end` inside a body, or a `declare` block nested in a branch) | `NESTED_BLOCK` |
| any other class (labels, `goto`, `await`, calls, `destroy`, `delete`, `either`, `with`) | `UNKNOWN_STATEMENT`, naming the class |

With a code in the disabled set, the statement takes the `default` branch, except `OUTPUT_STATEMENT`, which lowers to `Skip`: that is b-15's broken variant.

### 2.3 Naming map

| IR element | TLA+ identifier | Example |
| --- | --- | --- |
| model | module `<useName>`; refused `MODULE_NAME_RESERVED` | `ConstProbe` |
| pool object `i` of class `C` | constant model value `C_<i>` | `Counter_1` |
| pool order | `C_Pool == <<C_1, ..., C_k>>` | |
| live objects of `C` | variable `C` | `Counter` |
| attribute `a` of `C` | variable `C_a`, a function on the pool | `Counter_n` |
| association `A` | variable `A` | `CD` |
| constant, assume, invariant | its USE name | `N`, `Positive`, `Listed` |
| creation step, call step | `C_new`, `C_<op>` | `Counter_tick` |
| intermediate value of `x` in a body | `x_<k>`, `k` counting from 1 | `Counter_n_1` |
| local `v` | `v_<k>` | `d_1` |
| multiplicity check of end `r` of `A` | `<A>_<r>_mult` | `CD_ds_mult` |

Reserved for every model: `Init`, `Next`, `Spec`, `vars`, `Undef`, `FirstFree`, `UOr`, `UAnd`, `UNot`, every TLA+ keyword, and each `C_Pool`. Two elements that map to one identifier: `NAME_CLASH` naming both. A USE name equal to a reserved one: `NAME_RESERVED`. `Naming` never renames.

### 2.4 Shape of the emitted module and cfg

```
---- MODULE <useName> ----
\* generated by the USE TLA+ plugin; model <useName>; digest <sha256>
EXTENDS Integers, Sequences, FiniteSets, TLC
CONSTANTS Undef, <pool values in class order>, <constants in declaration order>
<C>_Pool == <<C_1, ..., C_k>>                  one per class
<Prelude operators>
ASSUME <name> == (<body>) = TRUE                one per assume, in order
VARIABLES <C per class>, <C_a per attribute>, <A per association>
vars == <<the same, same order>>
Init == ...
<one operator per action, in model order: creation steps, then call steps>
Next == <action> \/ ... \/ <action>
Spec == Init /\ [][Next]_vars
<one operator per invariant, then one per multiplicity check>
====
```

```
CONSTANTS
  Undef = Undef
  <C_i> = <C_i>                     model values
  <name> = <value>                  one per constant, from the session
SPECIFICATION Spec
INVARIANT <name>                    one line per invariant and multiplicity check
CHECK_DEADLOCK <TRUE|FALSE>         always written
```

Every compound subexpression is in parentheses. No bulleted `/\` or `\/` list. The module of `probe-constants.use` in this form is `evidence/ConstProbe.tla`.

### 2.5 Plan and prelude types

```
record CheckPlan(Exploration exploration)       // U3: fairness map lands in U4
record Safety(List<InvariantRef> invariants, boolean checkDeadlock)   // constraint, action constraint, symmetry: U13
enum Prelude { STANDARD }                        // Undef, FirstFree, UOr, UAnd, UNot
```

`ModelSettings.checkDeadlock` becomes `Optional<Boolean>`: empty when the key is absent. `CheckPlanner` resolves it: the value given, or, when absent, `false` for a model whose actions are all `CreateStep` and `CallStep`, and `true` for any other model. A model of settings steps is driven by its environment, which may stop calling in any state, so a state where no call is enabled is a correct end, as in USE (F8). A model with processes or concurrent calls keeps the check on (trap 3.7). Decision D-1 below.

## 3. The TLA+ each construct lowers to

`⟦e⟧` is the emitted expression. `T(e)` is `((⟦e⟧) = TRUE)`, the truth test of every Boolean context: a precondition, an `if`, an `assert`, an invariant, an assume (F4, F5).

### 3.1 Expressions, with the undefined rule

`U(e)` is "e can be `Undef`": true for `AttrRead`, `VarRead` of a local, `UndefLit`, and any compound expression with an operand that can be. Literals, `self` and `ConstRef` cannot (`CONSTANTS_UNSET` guarantees a value). `G(a, b)` is `(⟦a⟧ = Undef) \/ (⟦b⟧ = Undef)` over the operands that can be `Undef`.

| IR | TLA+ | Source |
| --- | --- | --- |
| `IntLit 3`, `BoolLit`, `StrLit 'a'` | `3`, `TRUE`/`FALSE`, `"a"` | |
| `UndefLit` | `Undef` | inventory 1.4 |
| `SetLit`, `SeqLit` | `{1, 2}`, `<<1, 2>>` | |
| `AttrRead(r, C::a)` | `C_a[⟦r⟧]` | |
| `Arith(+, a, b)` | `(IF G(a, b) THEN Undef ELSE (⟦a⟧ + ⟦b⟧))`; no `IF` when neither can be `Undef` | F1 |
| `Compare(=, a, b)`, `Compare(<>, a, b)` | `(⟦a⟧ = ⟦b⟧)`, `(⟦a⟧ # ⟦b⟧)` | F1 |
| `Compare(<, a, b)` and the other orders | `(IF G(a, b) THEN Undef ELSE (⟦a⟧ < ⟦b⟧))` | F1 |
| `BoolOp(or, a, b)`, `and`, `not` | `UOr(⟦a⟧, ⟦b⟧)`, `UAnd(...)`, `UNot(⟦a⟧)` | F2 |
| `IsUndef(e)` | `(⟦e⟧ = Undef)` | |
| `SetOp(IN, x, s)` | `(⟦x⟧ \in ⟦s⟧)` | F3 |
| `Quant(FORALL, k, s, b)` | `(\A k \in ⟦s⟧ : T(b))` | F3 |

Prelude:

```
FirstFree(pool, alive) == pool[CHOOSE i \in 1..Len(pool) : (pool[i] \notin alive) /\ (\A j \in 1..(i - 1) : pool[j] \in alive)]
UOr(a, b)  == IF (a = TRUE) \/ (b = TRUE) THEN TRUE ELSE IF (a = FALSE) /\ (b = FALSE) THEN FALSE ELSE Undef
UAnd(a, b) == IF (a = FALSE) \/ (b = FALSE) THEN FALSE ELSE IF (a = TRUE) /\ (b = TRUE) THEN TRUE ELSE Undef
UNot(a)    == IF a = Undef THEN Undef ELSE ~a
```

### 3.2 Statements

A body is emitted in continuation form: each statement binds new names with `LET` and passes the rest of the body on. An `If` takes the rest of the body into both branches, so no variable is written twice in one step.

| IR, then the rest `R` | TLA+ |
| --- | --- |
| `AssignAttr(r, C::a, e)` | `LET C_a_k == [C_a_{k-1} EXCEPT ![⟦r⟧] = ⟦e⟧] IN ⟦R⟧`. `EXCEPT` is safe: the function's domain is the whole pool |
| `AssignLocal(v, e)` | `LET v_k == ⟦e⟧ IN ⟦R⟧` |
| `If(c, t, f)` | `IF T(c) THEN ⟦t ++ R⟧ ELSE ⟦f ++ R⟧` |
| `Assert(c, m)` | `(Assert(T(c), "<C::op>: assertion '<m or the condition text>' failed") /\ ⟦R⟧)` |
| `Skip` | `⟦R⟧` |
| `Create(v, D)` | `(Assert((D_{k-1} # {D_Pool[i] : i \in 1..Len(D_Pool)}), "<C::op>: the pool of D (objects=<k>) is full") /\ (LET v_k == FirstFree(D_Pool, D_{k-1}) IN LET D_k == (D_{k-1} \cup {v_k}) IN LET D_a_k == [D_a_{k-1} EXCEPT ![v_k] = <init of a, or Undef>] IN ⟦R⟧))` |
| `LinkInsert(A, x, y)` | `LET A_k == (A_{k-1} \cup {<<⟦x⟧, ⟦y⟧>>}) IN ⟦R⟧` |
| end of body | `(v' = v_last)` for each variable written on this path, then `(UNCHANGED <<every other state variable>>)`, joined by `/\` |

A full pool in a body is an `Assert` failure, never a disabled step: USE would create the object, so the spec says it cannot (inventory 4.1). `UNCHANGED` lists every state variable that the path does not write, never an empty tuple. Each path through the `If` tree writes its own primes, so each path has its own `UNCHANGED`.

### 3.3 Actions, `Init` and checks

| IR | TLA+ |
| --- | --- |
| `CreateStep(C)` | `C_new == (({C_Pool[i] : i \in 1..Len(C_Pool)} \ C) # {}) /\ (LET o == FirstFree(C_Pool, C) IN ((C' = (C \cup {o})) /\ (C_a' = [C_a EXCEPT ![o] = <init or Undef>]) /\ ... /\ (UNCHANGED <<...>>)))`. A full pool disables it: `objects` bounds the environment |
| `CallStep(C::op, pres, body)` | `C_op == \E self \in C : (T(pre_1) /\ ... /\ T(pre_n) /\ ⟦body⟧)`. A precondition of a settings step is a guard (inventory 1.5) |
| `Init`, no `InitCall` | `(C = {}) /\ (C_a = [o \in <pool set> |-> Undef]) /\ ... /\ (A = {})` for every variable |
| `Init` with `InitCall(D::op, body)` | the body emitted from the empty state, after `Create(self, D)`, with each final value written `v = v_last` (unprimed). `Create` picks the first free pool value, so `Init` holds one state (b-33) |
| `Invariant(name, C, Holds(e))` | `name == \A self \in C : T(e)` |
| an end with upper bound `u` or lower bound `l > 0` | `A_r_mult == \A x \in <other class> : (Cardinality({y \in <class of r> : <<x, y>> \in A}) <= u)`, and `>= l` likewise. One per bounded end |
| `Constant(N, IntT, 3)` | `CONSTANTS N` in the module, `N = 3` in the cfg |
| `Assume(name, e)` | `ASSUME name == T(e)` |

## 4. Claims

Each claim names its input, the call and the expected result. A refusal claim asserts the code and the element, then reads the message from the command's output (inventory 4.10). "Copy" is the b-12 copy of section 4.4.

### 4.1 Lot A: lowering, through `ReadTestPort.read`

| # | Input | Expected |
| --- | --- | --- |
| L1 | `probe-constants.use`, `Valued{N=3, K=Set{1,2}}` | `Ok`. `constants = [N: IntT = 3, K: SetT(IntT) = {1,2}]`, `assumes = [Positive, InRange]`, one pool `Counter` of size 1, `AttrVar(Counter::n, IntT, IntLit 0)`, actions `[CreateStep(Counter), CallStep(Counter::tick, [n < N], [AssignAttr])]`, invariant `Listed` |
| L2 | b-5: `probe-constants.use`, `Valued{N=0, K=Set{}}` (no USE `constants` command, issue 239 item 6) | `Ok`; constant `N` holds `IntLit 0` |
| L3 | copy, `op_if_else` | `CallStep` whose body is `[If(AttrRead b, [AssignAttr n 1], [AssignAttr n 2])]` |
| L4 | copy, `op_empty_statement` | body `[AssignAttr(self, n, AttrRead(self, n))]` |
| L5 | a step `begin end` | body `[Skip]` |
| L6 | `u3a-assert-holds.use` | body `[AssignAttr, Assert(n < 4, 'n stays below the limit')]` |
| L7 | `u3a-undef.use` | `AttrVar(Counter::m, IntT, empty)`; body `[Assert(m > 0, <condition text>)]` |
| L8 | `e3-init.use` | `InitCall(World::setup, [Create(p, Person), AssignAttr(p, name, 'Ada'), Create(a, Account), AssignAttr(a, balance, 7), LinkInsert(Holds, p, a)])`; `Holds` ends `holder 0..1`, `account *` |
| L9 | `probe-clock.use` | invariant `deadline`, `CallStep(Clock::tick, [now < 3], ...)` |
| L10 | an operation with two preconditions | `pres` holds both, in declaration order |
| L11 | the full `probe-soil.use` | `Refused`, holding at least: `ENUM_TYPE` (`Color`), `UNKNOWN_TYPE` (`C::os`), `OUTPUT_STATEMENT` (`C::op_print`), `UNLABELLED_WHILE` (`C::op_while_unlabelled`), `FOR_LOOP` (`C::op_for_seq`, `C::op_for_set`), `UNKNOWN_STATEMENT` for each call, destroy and delete operation, `UNKNOWN_MODEL_ELEMENT` for `op_while_labelled` and `op_label_only` (`ConcurrentCalls`, U5) |
| L12 | an invariant loaded with `constraints -load` after the model | it is in `invariants` (A12) |
| L13 | `checkDeadlock` absent; `"true"`; `"false"` | `Optional.empty()`; `Optional.of(true)`; `Optional.of(false)` |
| L14 | the reflection test over `MModel` | every public accessor that returns a `Collection` or a `Map` has a row of 2.2 |

Refusals, one test each, through `ReadTestPort`; element in parentheses:

| # | Input | Code |
| --- | --- | --- |
| R1 to R4 | a model that imports one, has a data type, a signal, an enum | `IMPORTED_MODEL`, `DATA_TYPE`, `SIGNAL`, `ENUM_TYPE` |
| R5 to R7 | a subclass, an abstract class, a class with a state machine | `GENERALIZATION`, `ABSTRACT_CLASS`, `STATE_MACHINE` |
| R8 to R11 | a derived attribute, a `Real`, an `OrderedSet(Integer)` attribute, an `Integer` attribute with `init: self.m + 1` | `DERIVED_ATTRIBUTE`, `REAL_TYPE`, `UNKNOWN_TYPE`, `INIT_READS_STATE` |
| R12 | an attribute with `init: 0` next to one with `init: self.n` | only the second is refused |
| R13 to R19 | an association class, a ternary association, a qualifier, an `ordered` end, a composition, a derived end, a `subsets` end | the 7 association codes |
| R20 | an operation with a postcondition | `POSTCONDITION` |
| R21 to R23 | an inactive, a negated, an existential invariant | the 3 invariant codes |
| R24 | a `Real` constant | `REAL_TYPE` |
| R25 | b-15: `op_print` (`WriteLine`) | `OUTPUT_STATEMENT` (`C::op_print`) |
| R26 | b-16: `op_while_unlabelled` | `UNLABELLED_WHILE` (`C::op_while_unlabelled`) |
| R27 | `for x in self.q do ... end` | `FOR_LOOP` |
| R28 | `if c then begin self.n := 1 end end` | `NESTED_BLOCK` |
| R29 | `destroy d` | `UNKNOWN_STATEMENT` naming `MObjectDestructionStatement` |
| R30 | `self.n := self.query_one()` | `UNKNOWN_EXPRESSION` naming the class |
| R31 | `self.st->size()` in a step | `UNKNOWN_OPERATION` naming `size(Set(Int))` |
| R32 | `OUTPUT_STATEMENT` disabled, `op_print` | `op_print` lowers to body `[Skip]` |
| R33 | a model with a `refines` clause | `UNKNOWN_MODEL_ELEMENT` (U9) |

### 4.2 Lot B: core, through `CoreTestPort`

| # | Input | Expected |
| --- | --- | --- |
| C1 | `plan` of L1 | `Safety([Listed], checkDeadlock=false)` |
| C2 | `plan` of a lowered model with `checkDeadlock="true"` | `Safety(..., true)` |
| C3 | `plan` of `e3-init.use` | invariants `[notNegative, Holds_holder_mult]`, in that order |
| C4 | an IR with attribute `Init` | `NAME_RESERVED` (`C::Init`) |
| C5 | an IR with class `A_b` and class `A` with attribute `b` | `NAME_CLASH`, naming both |
| C6 | an attribute named `pc` | no refusal (no process in U3) |
| C7 | a model named `Integers` | `MODULE_NAME_RESERVED` |
| C8 | `plan` of a model with `property`, `view`, `actionConstraint`, `symmetry`, `bound_T`, `fair` or `at="quiescent"` | `UNKNOWN_MODEL_ELEMENT`, naming the setting (U4, U13) |
| C9 | `emit(plan(x))` equals `generate(x)` | for L1, L3, L6, L8 |
| C10 | `withModel(p, ir)` | the program holds `ir`, and its `Names` and plan are kept |

Emitted text, each module also parsed by SANY with exit 0:

| # | Input | Expected text in the module or cfg |
| --- | --- | --- |
| E1 | L1 | `CONSTANTS Undef, Counter_1, N, K`; cfg `N = 3`, `K = {1, 2}`, `Counter_1 = Counter_1`, `Undef = Undef`, `CHECK_DEADLOCK FALSE` |
| E2 | L1 | `ASSUME Positive == ` and `ASSUME InRange == ` |
| E3 | L1 | `Counter_tick == \E self \in Counter : ` with the precondition as `(... = TRUE)` |
| E4 | L1 | `(UNCHANGED <<Counter>>)` in `Counter_tick` |
| E5 | copy | every call step's `UNCHANGED` holds every state variable it does not write: for `op_assign`, `C`, `C_b`, `C_str`, `C_q`, `C_st`, `D`, `CD` |
| E6 | L3 | `IF ((C_b[self]) = TRUE) THEN` with `C_n' = ` in both branches |
| E7 | L6 | `Assert(` with the text `Counter::tick: assertion 'n stays below the limit' failed` |
| E8 | L8 | `Init` with `Holds = {<<Person_1, Account_1>>}` and no `\E` |
| E9 | C3 | `Holds_holder_mult` in the module and `INVARIANT Holds_holder_mult` in the cfg |
| E10 | any | `EXTENDS Integers, Sequences, FiniteSets, TLC`; the prelude operators once |
| E11 | any | no line starts with `/\` or `\/` after indentation |
| E12 | any | the first line after `MODULE` names the USE model and the digest |
| E13 | `Arith(+, IntLit 1, IntLit 2)` | `(1 + 2)`, no `IF` |
| E14 | `Compare(=, AttrRead, IntLit)` | `(C_n[self] = 1)`, no `Undef` guard |
| E15 | `BoolOp(or, ...)` | `UOr(` |
| E16 | a body with `Create` of a pool of size 2 | `Assert(` naming `the pool of D (objects=2) is full` |

### 4.3 Lot C: TLC, the 12 handover claims and the checks

The 12 rows of `coverage.tsv` keep their predicate and get a mutation class. `closed-units.txt` gains `U2` and `U3`. The gate ends `claims live=14 pending=62 failed=0 surviving-mutants=0`.

| Claim | Input | Predicate (coverage.tsv) | Expected | Mutation (`harness.mutations`) |
| --- | --- | --- | --- | --- |
| b-3 | `probe-constants.use`, `N=3`, `K={1,2}` | `ReachableValuesEqual(n)` | `NoError`; `{Counter_n[o] : o \in Counter}` over the states is `{0,1,2,3}`, as the judge `u2/Judge.cfg` | `ProgramChange`: constant `N` holds 2 |
| b-4 | `N=4`, `K={1,2}` | `VerdictEquals` | `InvariantViolated("Listed")`, last state `n = 3`, as `JudgeListedFails.cfg` | `ProgramChange`: `ConstRef K` in `Listed` becomes `SetLit {}` |
| b-5 | `N=0`, `K={}` through `ReadTestPort` | `VerdictEquals` | `AssumptionFalse("Positive")`, as `JudgePositive.cfg` | `ProgramChange`: `assumes` emptied |
| b-12 | copy, `op_assign` | `ValuesPerStateEqual(successors of the step)` | for each reachable state, TLC's successors by `C_op_assign` equal USE's state after `op_assign` | `ProgramChange`: append `AssignAttr(self, b, BoolOp(not, b))` to the body (TLC reaches states USE never shows) |
| b-13 | copy, `op_if_else` | as b-12 | as b-12 | `ProgramChange`: swap `then` and `otherwise` |
| b-14 | copy, `op_empty_statement` | as b-12 | as b-12 | `ProgramChange`: the value becomes `IntLit 0` |
| b-15 | full `probe-soil.use` | `Refused(OUTPUT_STATEMENT, op_print)` | the refusal, and no `.tla` or `.cfg` file in the output folder (issue 239, item 3) | `DisableRule(OUTPUT_STATEMENT)` |
| b-16 | full `probe-soil.use` | `Refused(UNLABELLED_WHILE, op_while_unlabelled)` | the refusal, no spec file | `DisableRule(UNLABELLED_WHILE)` |
| b-29 | `probe-clock.use`, then `deadline` bound 2 | `VerdictEquals` | bound 3: `NoError`, as `s6/Judge.cfg`; bound 2: `InvariantViolated("deadline")` | `ProgramChange`: the precondition list emptied (the clock ticks past the bound) |
| b-33 | `e3-init.use` | `InitialStateEqual` | one initial state, equal to USE's state after `!create w : World` and `!w.setup()` | `ProgramChange`: `init` emptied and a `CreateStep` per class added (more than one initial state) |
| b-34 | `u3a-assert-holds.use` | `VerdictEquals` | `NoError`, as `u3a/JudgeHolds.cfg` | `ProgramChange`: the `Assert` moved into a new invariant `n < 4` evaluated before the increment, i.e. `n + 1 < 4` (fails at `n = 3`) |
| b-36 | `u3a-undef.use` | `VerdictEquals` | USE fails `!c.probe()`; TLC `EvaluationError` whose message holds `Counter::probe: assertion` | `ProgramChange`: the `Assert` condition `c` becomes `BoolOp(or, c, IsUndef(c))`, so an undefined condition reads as true and TLC reports no error |

Run-level claims:

| # | Input | Expected |
| --- | --- | --- |
| T1 | TLC message `Assumption line L, col c to ... of module M is false` | `AssumptionFalse(name)`, where `name` is the identifier after `ASSUME` on line `L` of the main module (F9) |
| T2 | TLC message `The first argument of Assert evaluated to FALSE; the second argument was: "<text>"` | `EvaluationError(<text>, trace)` (F10) |
| T3 | `tla -check out` on a b-15 model | `Reporter` prints the refusal through `Log.error`; the folder has no file of the model |
| T4 | b-36 in the USE shell, `-q` | exit 2 |
| T5 | b-3 run twice | the same distinct-state count (5) |
| T6 | the main module of every live claim | SANY parses it with no warning |

Clone check (issue 244, item 1), in the harness, on every live claim with a judge (b-3, b-4, b-5, b-29, b-34):

| # | Input | Expected |
| --- | --- | --- |
| K1 | generated module vs its judge | pass: longest common run of normalized tokens below `min(30, half the judge's tokens)` (measured runs today: 12 to 14, F15) |
| K2 | a judge against itself, and a generated module whose operators are pasted into a judge | fail, naming the two files and the run length |
| K3 | a judge whose algorithm sits in `(* --algorithm ... *)` | the PlusCal text is tokenized, not stripped as a comment (F15) |

Tokens: TLA+ lexemes with `\*` and `(* *)` comments removed, except a comment that opens with `--algorithm` or `--fair algorithm`. An identifier that is not a keyword becomes `ID`, a number `NUM`. The script that measured F15 is `evidence/clone.py`. The harness writes its own in Java.

### 4.4 The b-12 copy

`TlaPlugin/src/test/resources/models/probe-soil-steps.use`: `probe-soil.use` with only `op_assign`, `op_if_else`, `op_empty_statement`, class `C` with `step="new"`, class `D` and association `CD`. It drops `col`, the `Color` enum and `os`. Oracle gap, logged in the unit's decision row (issue 239, items 4 and 12): b-12's "every other attribute and link keeps its value" is checked on `n`, `b`, `str`, `q`, `st`, the objects of `D` and the links of `CD`, not on an enum or an `OrderedSet`.

## 5. Live and formal checks

### 5.1 Live check

```
open probe-constants.use
constants N = 3, K = Set{1, 2}
tla -check out
```

Pass: `NoError`, and the reachable values of `n` on the live object are `{0, 1, 2, 3}` (F7). With deadlock checking absent from the model, the cfg has `CHECK_DEADLOCK FALSE` (D-1).

### 5.2 `verify-tla-plugin-steps` (created with pstack `create-formal-verification-skill`)

| Part | Contract |
| --- | --- |
| Promise | For every settings-step body in scope and every state in scope, the set of USE states after the call equals TLC's successor set of the step. A failed call is the empty set on both sides, or USE's assert failure matched by TLC's `Assert` error |
| Model | one class `C`, `objects="1"`, attributes `n : Integer` and `b : Boolean`, no `init:`, class `D` `objects="1"` and association `CD` `C[*] D[0..1]` for creation and link insertion |
| States | `n` in `{0, 1, 2, Undef}`, `b` in `{TRUE, FALSE, Undef}`, `D` empty or full, `CD` empty or holding its one link: every combination USE can reach by `!set` and `!create` |
| Bodies | every body of depth 2 or less over `self.n := e`, `self.b := f`, `if f then S else S end`, `skip` (empty branch), `assert f`, `d := new D`, `insert (self, d) into CD`, with `e` in `{0, 2, self.n + 1, self.n}` and `f` in `{self.b, not self.b, self.n < 2, self.n.isUndefined()}`, and a precondition absent or `self.n < 2` |
| Judge | USE's state after the call, read through the shell (`!c.op()`, then the object and its links), against TLC's successors from a one-state `Init` with the dump on |
| Scope stated | the case count is printed, and 0 cases is a failure |
| Undefined input and failing step | each body runs from states with `n = Undef` and `b = Undef`; the `assert` bodies fail from some state (inventory 4.1) |
| Broken variant | an emitter that drops `UNCHANGED`: TLC stops with `Successor state is not completely specified` or gives more successors. The skill must report a failure |
| Records | coverage record of the covered files (`read/BodyLowering`, `read/ExprLowering`, `core/Emitter`, `core/Prelude`), and the sync commit |

## 6. The self-model

| Change to `tla-plugin.use` | Generated file that changes |
| --- | --- |
| One `Refusal` object per new code of 2.2 and 4.2, with its template; `Refusal` `objects` grows from 38 to the new count | the refusal list that U2's drift check compares with `RefusalCode` |
| No new component, port or method: U3 fills existing ports | none |
| `Run.generateOk` keeps its precondition. U3 adds no stage | none |

The self-model's own spec is not generated in U3 (plan, "Decisions", the self-model row: U11).

## 7. Decisions

| # | Decision | Class | Options | Proof | Reversal |
| --- | --- | --- | --- | --- | --- |
| D-1 | An absent `checkDeadlock` means `false` for a model of settings steps only, `true` otherwise | D2 | Keep `true` (b-3, b-4, b-29, b-33, b-34 report `Deadlock`, F8). Copy each claim model with `checkDeadlock="false"` (5 oracle gaps; the live check fails). A guarded terminating step (equivalent, more text) | b-3, b-29, b-33, b-34 pass with the unchanged handover models | a settings-step model whose stuck state USE reports as an error |
| D-2 | A failing `assert` is TLC's `Assert` error, not a disabled step | D2 | A guard `T(c)` (b-36 would pass silently with deadlock off, which is its broken variant) | b-36 and the formal check | a claim that needs the step disabled |
| D-3 | `Create` takes the first free pool value; a full pool is an `Assert` failure in a body and a disabled `C_new` step | D2 | `\E` over free values (b-33 gets 2 initial states) | b-33 `InitialStateEqual` | a claim whose model needs the object identity to vary |
| D-4 | `IsUndef` is an `Expr` variant | D1 | `Compare(EQ, e, UndefLit)` | E14, b-33 | none |
| D-5 | Invariants loaded at run time are lowered, not refused | D2 | Refuse them | L12 | a loaded invariant that `check` skips |

## 8. Open questions

1. b-34's broken variant ("the assert turned into an invariant on every state") has no exact IR form, because an invariant cannot read the value inside the step. The mutation above checks `n + 1 < 4` in every state, which fails at `n = 3`. Recommendation: keep it and log the narrowing.
2. b-12's broken variant (no `UNCHANGED`) is not a `Program` change. The claim's mutation adds a write instead, and the formal skill keeps the exact variant. Recommendation: no `EmitterChange` mutation type until a second claim needs one.
3. Whether `RefusalCode.java` itself is generated from the self-model was not checked. Recommendation: lot A runs U2's generator and lets the drift check decide.

## 9. Gaps found and not fixed

- `TlcRunner` maps no assumption failure and no `Assert` failure today (F11); lot C adds both.
- The handover judges all run with `CHECK_DEADLOCK FALSE` (F8), so no U3 claim checks a deadlock. b-23 (U4) is the first.
- A precondition of a body-called operation (inventory 1.5, obligation) needs calls, which U3 refuses; no U3 claim covers it.
- `JudgeHolds.tla` has no translated TLA+ section, so TLC runs it only after the PlusCal translator; the harness must translate it or keep a translated copy.

## 10. Decisions on the open questions

1. Accepted. b-34's mutation checks `n + 1 < 4` in every state. The narrowing from the handover's broken variant is logged.
2. Accepted. No `EmitterChange` mutation type in U3. The exact b-12 variant, an emitter without `UNCHANGED`, lives in `verify-tla-plugin-steps`.
3. Accepted. `RefusalCode.java` is generated from the self-model since U2. Lot A adds each new refusal code to `TlaPlugin/model/tla-plugin.use`, runs the generator and commits the generated files; the drift step decides.
4. Decisions D-1 to D-5 of section 7 stand.

- D-6 (class D2): the core refuses `view` and `actionConstraint` (C8); the read returns Ok. P11 updated to match. P11 and C8 could not both hold.
