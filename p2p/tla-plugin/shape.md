# Production shape of the TLA+ plugin

This document fixes the shape of the plugin that generates a TLA+ spec from a transformed USE model. It settles the data types, the components and their contracts, the boundaries, the entry point, the check seam, the coverage of the 74 handover claims, and two open questions. It holds no code. The last section, "Synthesis", says how this shape was chosen from three candidates.

The plugin lives in `TlaPlugin/` of kapp667/use4llm-plugins. It is a USE plugin jar with a `useplugin.xml`, built against the use-core and use-gui jars of the fork's `TLA+` branch, on Java 21.

Every claim below is labelled. "Read" means a file of the handover or the USE checkout says it. "Inferred" means this document concludes it and no run backs it.

## The rule every component follows

A component returns a result or a refusal. It never prints, never logs a warning, and never returns a partial result. One component, `Reporter`, writes to the console. A refusal is a value, not an exception. An exception inside the plugin means a plugin bug and reaches the user as an internal error.

USE's shell sets the exit code of a `-q` run to 2 when any error was logged (read: `Shell.java`, the exit code block, and `Log.isErrorReported()`). `Reporter` writes every refusal through `Log.error`, so a refused generation fails the `-q` run that asked for it. Without `-q`, USE exits 0 after an error (inventory 3.17), so a script reads the error lines, as the check seam does.

## Pipeline

The command runs one pipeline. Each arrow is a pure function, except the first and the last three.

```
Session (USE) --SessionReader--> Source
Source --SettingsParser--> Settings
Source + Settings --Lowering--> Ir.Model
Ir.Model + Settings --ModelAnalysis--> CheckedModel
CheckedModel + Settings --CheckPlanner--> Program
Program --Emitter--> GeneratedSpec
GeneratedSpec --SpecWriter--> files on disk     (on a refusal or an InternalError: SpecWriter.clear)
GeneratedSpec + files --TlcRunner--> TlcVerdict (only with -check)
any Outcome --Reporter--> console and USE's error flag
```

Each stage collects every refusal it finds instead of stopping at the first one. The pipeline stops at the first stage that refuses, because the next stage's input does not exist. Rules whose errors must print together therefore sit in one stage. Claim b-62 expects an error on a process step and on each of the three invariants that read that process's `ENABLED`, and `Lowering` raises all four (see `Lowering`).

`SpecWriter` writes only when every stage before it returned `Ok`. A refused generation writes no file (claim b-7 checks that no `.tla` or `.cfg` file exists afterwards), and it deletes the spec of an earlier run (see `SpecWriter`).

## Data types

The types live in package `org.tzi.use.tla`. Records and sealed interfaces carry every value. Only the package `org.tzi.use.tla.read`, which holds `SessionReader`, `Source`, `SettingsParser` and `Lowering`, imports `org.tzi.use.uml`. A build test reads the imports of every main source file and fails on any other file that imports it. No type that leaves the read package holds a USE object.

### Outcome and refusal

```
sealed interface Outcome<T> permits Ok, Refused
record Ok<T>(T value)
record Refused<T>(NonEmptyList<Refusal> refusals)
record Refusal(RefusalCode code, Site site, String message)
record Site(String element, Optional<SourcePos> pos) // element: "Buf::blockwait", "Lock::SomeoneCanMove"
record SourcePos(int line, int column)               // the plugin's own, copied from USE in the read package
enum RefusalCode { ... }                            // one constant per row of inventory section 2 and per refused claim
```

`RefusalCode` is the index that tests use. A test asserts the code and the named element, then reads the message from the command's own output (inventory 4.10). Each code has one message template, kept next to the enum constant, so the message cannot drift between two places that raise it.

`InternalError` is the one exception type. It means "the plugin broke its own contract". The entry point catches it, reports it through `Log.error`, writes no file, calls `SpecWriter.clear`, and fails the run.

### Branded names

| Type | Holds | Made by |
| --- | --- | --- |
| `ClassRef` | a USE class name, checked to exist in the model | `SettingsParser`, `Lowering` |
| `OpRef` | a class and an operation name, checked to exist | `SettingsParser`, `Lowering` |
| `AttrRef` | a class and an attribute name | `Lowering` |
| `LabelRef` | an operation and a label name | `Lowering` |
| `TlaIdent` | a TLA+ identifier that is not a reserved word and does not clash | `Naming` only |
| `ModuleName` | a module name that is not a standard module's name | `Naming` only |
| `PoolSize` | an integer of at least 1 | `SettingsParser` |
| `FiniteDomain` | a non-empty finite set of values of one basic type | `SettingsParser` |

Two `String`s that mean different things never meet in one signature. `TlaIdent` has a package-private constructor, so only `Naming` creates one. That rules out a clash between a local, a program counter and an attribute (refusal 2.5) at the one place that assigns names.

### Source

```
record Source(MModel model, ConstantValues constants)
sealed interface ConstantValues permits NoConstants, Valued
record Valued(Map<String, Value> values)   // one entry per constant of the model, checked complete
```

`Source` is the only type that holds a USE object, and it never leaves the read package.

### Settings

`SettingsParser` turns the `@tla(...)` annotations into typed settings. An annotation value is a string until this parser reads it. A setting is a request. `CheckPlanner` decides whether the requests fit together.

```
record Settings(ModelSettings model, Map<ClassRef, ClassSettings> classes,
		Map<OpRef, OpRole> ops, Map<String, InvariantSettings> invariants,
		List<TemporalProperty> properties)

record ModelSettings(Optional<OpRef> init, InvariantScope invariants,
		Map<BasicType, FiniteDomain> domains, Map<BasicType, FiniteDomain> bounds,
		Optional<StateReduction> reduction)

record ClassSettings(PoolSize objects, boolean envCreates, boolean symmetry)

sealed interface OpRole permits Query, SettingsStep, ConcurrentCalls, ProcessBody, Helper
record Query()                                          // an OCL-defined operation with a result
record SettingsStep(Fairness fair, boolean angle, Map<String, FiniteDomain> params)
record ConcurrentCalls(int records, boolean reuse, Fairness fair, Map<String, FiniteDomain> params)
record ProcessBody(Fairness fair)                       // from MOperation.isProcess() and processFairness()
record Helper()                                         // called from a body, never a step of its own

enum Fairness { NONE, WEAK, STRONG }
enum At { EVERY_STATE, QUIESCENT }
record InvariantSettings(At at)

sealed interface TemporalProperty permits Always, Eventually, LeadsTo, InfinitelyOften
sealed interface StateReduction permits View, ActionConstraint, StateConstraint
```

An operation has exactly one `OpRole`. An operation marked `process` in USE and `step="call"` in an annotation has two roles, so the parser refuses it. The old shape of two flags that must agree cannot be written.

`ProcessBody` comes from USE's own `MOperation.isProcess()` and `processFairness()`, never from an annotation (read: `MOperation.java`). The process declaration is part of the transformed USE language, so the plugin reads it from the parsed model.

The handover fixes the annotation keys but not every meaning. `domain_T`, `bound_T`, `calls="N reuse"`, `param_x` and `at="quiescent"` appear in the handover models with no written meaning in the handover (read). The spec writer of the scaffold unit writes each key's meaning from `prototypes/use-to-tla/TLA-PROTOCOL.md`, as a table in the unit spec. This shape fixes the types only.

### The intermediate model

`Ir` is the domain model of the plugin. It states what the spec means, in terms that map one to one onto TLA+, and it holds no USE object and no text.

```
record Ir.Model(String useName, List<Constant> constants, List<Assume> assumes,
		StateShape state, Body init, List<Action> actions,
		List<Process> processes, List<Procedure> procedures,
		List<Operator> queries, List<Invariant> invariants,
		Optional<RefinementMap> refinement)

record StateShape(List<Pool> pools, List<AttrVar> attrs, List<AssocVar> assocs)
```

The encoding follows inventory 1.4. A class is a pool of model values. An attribute is a function from the pool to values. An association is a set of tuples. OCL's undefined value is one model value, `Undef`.

Expressions form one sealed type. Each variant names a TLA+ meaning, not a USE class:

```
sealed interface Expr permits
	IntLit, BoolLit, StrLit, UndefLit, VarRead, AttrRead, NavRead, Let, IfThenElse,
	SetLit, SeqLit, BagLit, RecordLit, MapLit, SetMap, SetFilter, Quant, Card,
	Arith, IntDiv, IntMod, Pow, Range, SetOp, SeqOp, Flatten, AnyOf, Powerset,
	FunctionSet, MapGet, MapPut, MapKeys, SortBy, QueryCall, ConstRef, Compare, BoolOp
```

`IntDiv` and `IntMod` are separate variants, so the emitter cannot write `\div` or `%` for them by mistake (see the open question on integer division). `AnyOf` carries the three-way meaning of inventory 1.18. `Powerset` and `FunctionSet` carry their size guards.

`ENABLED` is not an `Expr`. It lives in a second type that only an invariant holds:

```
sealed interface Formula permits Holds, Not, And, Or, Implies, ForAllObj, ExistsObj, EnabledOf
record Holds(Expr e)
record EnabledOf(Expr receiver, ProcessRef process)
record Invariant(String name, At at, Formula body)
```

An action body takes `Expr`, so `oclIsEnabled()` in a step cannot be represented (refusal 2.20, claim b-62). The `u7-lock.use` invariants put `w.oclIsEnabled()` under `exists` and `and` (read), which `Formula` covers.

Statements form a second sealed type. A body is a list of steps, and the type of a step guarantees where an `await` can stand:

```
record Body(List<Step> steps)                        // a settings step, a procedure, the init operation
record Step(LabelRef label, Optional<Expr> await, List<Stmt> stmts)   // the await opens the step or is absent
record ProcessStep(LabelRef label, Optional<Expr> await, List<ProcessStmt> stmts)   // a Process holds a List<ProcessStep>
sealed interface ProcessStmt permits Stmt, Either, With
sealed interface Stmt extends ProcessStmt permits
	AssignAttr, AssignLocal, If, Goto, Assert, Skip, Create, Destroy,
	LinkInsert, LinkDelete, InlineCall, ProcCall, Fail
```

An `await` that does not open its step has no field to sit in. Inventory 1.8 and refusal 2.6 become a property of the type, and the lowering raises the refusal when it cannot place an `await`. A labelled `while` lowers into steps and a `Goto`, so `Stmt` has no `While`. An unlabelled `while` therefore cannot reach the IR (claims b-16 and b-39).

`Either` and `With` are `ProcessStmt`s and not `Stmt`s, so they can stand only at the top of a process step. A `Body` cannot hold them, and neither can an `If` branch, which is a `List<Stmt>` (inventory 2.16 to 2.18). `Stmt` has no `for` loop and no nested block, because no claim proves either. `BodyLowering` refuses them (see `Lowering`).

`CheckedModel` wraps an `Ir.Model` and a `Names` table. Its constructor is package-private, and `ModelAnalysis` is the only production caller. `CheckPlanner` takes `CheckedModel`, so an IR that skipped the whole-model rules cannot be planned or emitted.

### Program and exploration

`Program` is everything the emitter writes from. It is the typed value that the check seam mutates.

```
record Program(CheckedModel model, CheckPlan plan, Prelude prelude)
record CheckPlan(Map<ActionRef, Fairness> fairness, Exploration exploration)

sealed interface Exploration permits Safety, Liveness, Viewed
record Safety(List<InvariantRef> invariants, boolean checkDeadlock,
		Optional<StateConstraint> constraint, Optional<ActionConstraint> actionConstraint,
		Optional<Symmetry> symmetry)
record Liveness(List<InvariantRef> invariants, NonEmptyList<PropertyCheck> properties,
		boolean checkDeadlock)                      // no constraint, no action constraint, no symmetry
record Viewed(View view)                            // no invariant, no property, no deadlock check

sealed interface PropertyCheck permits Temporal, Refines
record Temporal(TemporalProperty property)
record Refines()                                    // PROPERTY Refines over Ir.Model.refinement
```

The rules of the TLC configuration are the shape of `Exploration`. `Viewed` has no field for an invariant, a multiplicity check or deadlock checking, so a `VIEW` next to any of them cannot be written (inventory 1.24, 2.23 and 2.24). The multiplicity checks are `InvariantRef`s, and `StateLowering` refuses every postcondition. `Liveness` has no field for `CONSTRAINT`, `ACTION_CONSTRAINT` or `SYMMETRY`, each of which makes a liveness result unsound (trap 3.10, tlc.md rules 4, 8, 9 and 10). That second rule is new: the handover lists it as a trap and no claim checks it. It costs no proved claim, because b-25 and b-26 check no property, and b-27 and b-28 check invariants (read).

The refinement check is a property too. `Ir.Model.refinement` holds the map, which the emitter writes as `Abs == INSTANCE ... WITH`. `PROPERTY Refines` comes only from a `Refines` in the plan, and only `Liveness` can hold one. The judge's `Refines == Abs!Spec` is temporal (read: `judges/b/u9c/LockedRight.tla`, line 5), so a reduction next to it is the unsound case of trap 3.10.

`Prelude` holds the fixed operators. It is a map from a `PreludeOp` enum to the operator's definition, and production code always uses `Prelude.STANDARD`. Each operator has one meaning, and each guard has one error text, kept next to its enum constant:

| Operator | Meaning | Claims |
| --- | --- | --- |
| `Undef` | One model value, declared as a constant and set in the cfg. No other value equals it (inventory 1.4). | a-7, a-19 |
| `UseDiv(a, b)`, `UseMod(a, b)` | Division that truncates toward zero, and `Undef` for `b = 0`. See "Integer division". | a-4 |
| `MapGet(m, k)` | `IF k \in DOMAIN m THEN m[k] ELSE Undef`. | a-16 |
| `AnyOf(S, P)` | `Undef` with no match, the match with exactly one, and an `Assert` with several (1.18). | a-14 |
| `PowersetGuard(S)` | `SUBSET S`, or an `Assert` whose text names `powerset` and the limit 16 when `S` has more than 16 elements (1.22). | a-12, a-13 |
| `FunctionsGuard(S, T)` | `Undef` when `S` or `T` holds `Undef`. Otherwise `[S -> T]`, or an `Assert` whose text names `functions` and the limit 65536 when `S` is not empty and the count passes 65536 (1.21). The guard multiplies one factor at a time and stops past the limit, so it never computes `2^32`, which overflows (trap 3.9). | a-18, a-20 |

Every other operand that is `Undef` gives `Undef` through `ExprLowering`'s undefined rule, not through the prelude. `TlcRunner` turns each guard's `Assert` text into `EvaluationError`, which names the limit.

### Generated spec and verdict

```
record GeneratedSpec(Module main, Optional<Module> atomic, String cfg)   // atomic: present exactly when the plan holds Refines
record Module(ModuleName name, String tla)

sealed interface TlcVerdict permits
	NoError(long distinct, long generated, Optional<StateGraph> graph),
	InvariantViolated(String name, List<State> trace),
	PropertyViolated(String name, List<State> trace),
	Deadlock(List<State> trace),
	AssumptionFalse(String name),
	EvaluationError(String message, List<State> trace)
```

`StateGraph(Map<StateId, State> states, Set<StateId> initial, Set<Edge> edges)` is the parsed state dump, present when the run options ask for it. A `State` maps each `TlaIdent` of `Names` to a value. The claims that compare state sets, values per state or successors per state read it, which covers a-10, a-14, a-15, a-18, b-3, b-12 to b-14, b-19, b-38, b-43 to b-45, b-50 to b-52, b-55 and b-60.

`TlcRunner` never returns `NoError` with 0 distinct states. It returns a refusal `VACUOUS_RUN` instead (refusal 2.27, trap 3.8).

## Components and contracts

Each contract names the one owner of a piece of state. No caller reaches past a component's interface.

### TlaCommand

- Input: the shell line after `tla` and the `IPluginShellCmd` that USE passes.
- Output: nothing returned. It calls the pipeline and hands the outcome to `Reporter`.
- Refuses: an unknown flag or a missing output directory, with `TLA_USAGE` and the usage line.
- Never: reads a file named after the model, reads `.use` text, or catches a refusal to continue.
- Owns: nothing. It is the thin shell of boundary-discipline.

### SessionReader

- Input: the USE `Session`.
- Output: `Outcome<Source>`.
- Refuses: no model loaded (`NO_MODEL`). A model with constants whose values the session does not hold (`CONSTANTS_UNSET`, claim b-7: "the model's constants have no values").
- Never: compiles text. The model is `session.system().model()`, and the constant values come from `MSystem.constantValue` (read: `MSystem.java`).
- Owns: the one read of USE state per command.

### SettingsParser

- Input: `Source`.
- Output: `Outcome<Settings>`.
- Refuses: an unknown key, a value that does not parse, a name that does not resolve in the model, two roles on one operation, a role on the wrong kind of operation, fairness on a `step="new"` creation (2.25), and a settings step with a `Map` parameter (2.21).
- Never: reads a statement or an expression body.
- Owns: the typed `Settings`.

### Lowering

`Lowering` has three parts with one contract: `StateLowering` for pools and attributes, `ExprLowering` for OCL expressions, and `BodyLowering` for SOIL bodies and their steps. It lowers bodies before invariants.

- Input: `Source` and `Settings`.
- Output: `Outcome<Ir.Model>`.
- Refuses: every construct the proved scope leaves out that a local look can see. That is a `Real` type anywhere (2.26, claim a-21), a bare `pow` on Integers (a-22), `sortedBy` with a String key (a-23), a `Map` comprehension (2.21), an output statement (b-15), an unlabelled `while` (b-16), an unlabelled `while` that holds an `await` (2.7, b-39), a `for` loop (`FOR_LOOP`, trap 3.20), a nested block (`NESTED_BLOCK`), which becomes `AWAIT_IN_NESTED_BLOCK` when the block holds an `await` (2.8, b-46), an `await` that does not open a process step (2.6, b-47), `either` or `with` outside a process step (2.16, 2.17, b-41), a label or `goto` inside an `either` branch or a `with` body (2.18), `with` over a non-Set, and `oclIsEnabled()` outside an invariant's `Formula` (2.20). It also refuses each invariant whose `EnabledOf` names a process with a step it refused (2.20, b-62). The third form of 2.20, `oclIsEnabled()` on a class with subclasses, cannot reach `ExprLowering`, because `StateLowering` refuses every generalization. It refuses every model feature outside the allow-list below.
- Never: uses `MStatementVisitor` or a default method of `ExpressionVisitor`. It dispatches with a Java `switch` over the concrete class and refuses the `default` branch with `UNKNOWN_STATEMENT` or `UNKNOWN_EXPRESSION`, naming the class. It never lowers an `ExpStdOp` by its class alone.
- Owns: the `Ir.Model`.

`ExpStdOp` is one final class for every standard operation, and it carries the operation in `opname()` (read: `uml/ocl/expr/ExpStdOp.java`). `ExprLowering` therefore dispatches it a second time, through a table `StdOps` from `OpKey(String opname, List<TypeTag> operandTypes)` to the `Expr` it lowers to. A key that is not in the table, such as `<` on two Strings, is refused with `UNKNOWN_OPERATION`, naming the operation and its operand types. Unit 2 fills the table from the constructs of a-1 to a-23, and an entry comes in only with a claim that proves it.

`StateLowering` accepts only the model features that a handover claim proves. It asks each element for every property in this table and refuses any other value, by name and with one test per code. None of the refused features appears in a handover model (read: a grep over `handover/models/`), except the `Color` enum of `probe-soil.use`, which no claim reads. A refused feature would give a wrong spec with no error, such as `Super.allInstances()` without the subclass objects, or a derived attribute that the spec never assigns.

| Element | Accepted form | Proved by | Refused, by code |
| --- | --- | --- | --- |
| Class | No generalization, not abstract, no protocol state machine | every model | `GENERALIZATION`, `ABSTRACT_CLASS`, `STATE_MACHINE` |
| Attribute | Not derived. Its type is `Integer`, `Boolean`, `String`, a class, or a `Set`, `Bag`, `Sequence`, `Map` or `Tuple` of accepted types | a-5, a-6, a-8, a-10, a-11, a-15 | `DERIVED_ATTRIBUTE`, `REAL_TYPE`, `ENUM_TYPE`, `UNKNOWN_TYPE` |
| Association | Binary, not an association class, and each end has a multiplicity, no qualifier, no `ordered`, no aggregation or composition, is not derived, and has no `union`, `subsets` or `redefines` | b-33 | `ASSOCIATION_CLASS`, `NARY_ASSOCIATION`, `QUALIFIER`, `ORDERED_END`, `AGGREGATION`, `DERIVED_END`, `END_CONSTRAINT` |
| Operation | A query with an OCL body, or a SOIL body, with or without a precondition | a-1, b-2 | `POSTCONDITION` |
| Invariant | A class invariant that is not existential | a-1 | `EXISTENTIAL_INVARIANT` |

The ban on `MStatementVisitor` comes from the fork's source. Its default methods skip `MAssertStatement`, `MAwaitStatement` and `MGotoStatement` with no error. `MEitherStatement.processWithVisitor` and `MWithStatement.processWithVisitor` have empty bodies, so a visitor never sees `either` or `with` (read: `use-core/src/main/java/org/tzi/use/uml/sys/soil/`, kapp667/use4llm issue 53). `MStatement` is not sealed, so the `default` branch is where a statement class added to USE later becomes an explicit refusal.

Both halves of b-62 come from `Lowering` because it is the last stage that still runs when the step is refused. `Lowering` keeps the set of process operations whose body it refused, and the invariant pass reads that set.

### ModelAnalysis

- Input: `Ir.Model` and `Settings`.
- Output: `Outcome<CheckedModel>`.
- Refuses: every rule that needs the whole model or the call graph. That is a creation of a process instance reachable from any settings step, any process operation or the `init` operation (2.1, 2.2, b-53), a process class with no `init` operation (2.3, b-54), a contract on a process operation (2.4), a name clash (2.5, raised by `Naming`), recursion, a procedure with a result type and a tail call that ends a procedure (2.9, b-57, b-58), a call that can bind to several operations (2.10), a break of PlusCal labelling rule 18 or 19 on any branch (2.11), and the refinement limits (2.12 to 2.15, b-11).
- Never: changes the IR. It returns the same model inside `CheckedModel` or a list of refusals.
- Owns: the call graph.

The call graph follows every chain, and it starts from each settings step, each process body and the `init` operation, with no name skipped (inventory 1.10 and 4.3). A refusal names the operation that holds the construct, not the step that reached it (plugins#202). A test reaches each refused construct through a chain of calls, through the `init` operation, and through a helper operation.

### Naming

`ModelAnalysis` calls `Naming` once, after its other rules pass.

- Input: the `Ir.Model`, with its `useName` and the name of every class, attribute, operation, local, label and constant.
- Output: `Outcome<Names>`. `Names` maps every IR element to one `TlaIdent`. It holds the `ModuleName` of the main module and, when the model has a refinement map, of the atomic module.
- Refuses: two elements that map to one identifier (`NAME_CLASH`, 2.5), naming both. A name that is a TLA+ reserved word, or a name the emitter writes for this model, such as `Init`, `Next`, `Spec`, `vars`, a prelude operator, or `pc` and `stack` when the model has a process or a procedure (`NAME_RESERVED`). The set comes from the `Ir.Model`, so the attribute `pc` of `map.use` (a-15) and `funset.use` (a-18) stays legal. A model whose module name is that of a standard module, such as `Integers`, `Naturals`, `Sequences`, `FiniteSets` or `TLC` (`MODULE_NAME_RESERVED`).
- Never: renames an element to dodge a clash, and never makes a `TlaIdent` or a `ModuleName` anywhere else.
- Owns: `Names`, which `CheckedModel` carries to the emitter and the harness.

### CheckPlanner

- Input: `CheckedModel` and `Settings`.
- Output: `Outcome<Program>`, with `Prelude.STANDARD`.
- Refuses: a requested reduction that `Exploration` cannot hold, which covers 2.23, 2.24 and a reduction next to a temporal property or a refinement map (`REDUCTION_WITH_PROPERTY`, trap 3.10). A `View` on a model with an invariant or an association (`VIEW_WITH_CHECK`, 2.23), naming the check. Every association adds a multiplicity check, so a view cannot hide one. Each case has its own test.
- Never: drops a check. Every invariant, every multiplicity check and, when `Ir.Model.refinement` is present, a `Refines` is in the plan, or the plan is refused.
- Owns: the choice of what TLC checks.

It turns deadlock checking on by default (trap 3.7), so a `View` needs deadlock checking turned off in the annotations. A model with processes gets the stuttering step that is enabled when every process is done (1.11), which the `Emitter` writes from the plan.

### Emitter

- Input: `Program`.
- Output: `GeneratedSpec`. It is a total function and never refuses.
- Never: decides scope. A case it cannot write means an earlier stage broke its contract, so it throws `InternalError`.
- Owns: the text.

The emitter writes TLA+ directly, with the state encoding that PlusCal would give: a `pc` function per process set, a `stack` per process for procedures, and one frame variable per procedure local (inventory 1.12). It fully parenthesizes every compound subexpression and never writes a bulleted `/\` or `\/` list. That rules out the precedence trap of tla.md rule 10 and the bullet trap of rule 13 (trap 3.15) in one place.

It writes `EXTENDS Integers, Sequences, FiniteSets, TLC` in every module (trap 3.14). It writes `Map` literals and `put` as `:>` and `@@`, never `EXCEPT` (1.20). It writes `any` as the three-way `AnyOf` (1.18), and the size guards of `powerset()` and `functions()` with USE's limit message (1.21, 1.22, plugins#223). It writes the `Prelude` operators into each module. `Prelude.STANDARD` has its own TLC tests. It is plugin code, not a spec maintained by hand. The first line of every generated file is a header comment that names the plugin, the USE model and the spec's digest, which `SpecWriter` and `TlcRunner` read.

### SpecWriter

- Input: `GeneratedSpec` and an output directory, or, for `clear`, the USE model's name and the output directory.
- Output: `Outcome<Paths>`.
- Refuses: an output directory that cannot be written (`OUTPUT_UNWRITABLE`), and a file it would write that exists without the generated header (`OUTPUT_NOT_GENERATED`).
- Never: overwrites or deletes a file without the generated header.
- Owns: the files in the output directory.

The header names the plugin, the USE model and a digest of the whole `GeneratedSpec`. `SpecWriter` first deletes every file whose header names the same USE model, then writes each module and the cfg to a temporary name in the output directory and renames it. Each rename is atomic, and the set is not. A crash between two renames can leave files with two digests, and `TlcRunner` refuses such a set (`OUTPUT_MIXED`).

On a refusal or an `InternalError`, `TlaCommand` calls `SpecWriter.clear`, which deletes every file whose header names the USE model, the atomic module included. `clear` needs no `ModuleName`, so it works when the run stopped before `Naming`. `Reporter` prints one line for each deleted file. A stale spec next to a refusal would let the user run TLC on a model that no longer exists.

### TlcRunner

- Input: the written paths, the pinned jar path, and a run option set (one worker, an optional state dump).
- Output: `Outcome<TlcVerdict>`, with a `StateGraph` when the options ask for the dump.
- Refuses: a missing jar or a jar whose sha256 differs from the pinned one (1.25, `TLC_JAR_MISMATCH`), a run past its timeout, a TLC message that is not in its table of known messages (`TLC_OUTPUT_UNKNOWN`), a TLC warning (`TLC_WARNING`), files with two digests (`OUTPUT_MIXED`), and a run with 0 distinct states (`VACUOUS_RUN`). A SANY error on a generated spec is a plugin bug, so it raises `InternalError` with SANY's text.
- Never: reads a verdict from the exit code alone, passes `-deadlock` on its own initiative, or skips a line of TLC's output.
- Owns: the TLC process and its working folder.

It always runs with `-workers 1`, so the trace and the state count are stable (trap 3.13). It runs TLC with `-tool`, so each message carries TLC's message code, and it classifies every message by that code. A message it does not know is a refusal, never a line to skip, so a warning before "No error has been found" cannot end as `NoError`. TLC writes `states/` and the dump into a fresh working folder that the runner creates with `-metadir` and deletes after the run. The flags are from memory, and the scaffold unit checks them on the pinned jar.

### Reporter

- Input: any `Outcome`.
- Output: lines on USE's console. Each refusal, each `InternalError` and each `TlcVerdict` other than `NoError` goes through `Log.error`, which sets USE's error flag. A `-q` run therefore exits 2 on `InvariantViolated`, `PropertyViolated`, `Deadlock`, `AssumptionFalse` and `EvaluationError`, and exits 0 only on a written spec or `NoError` (trap 3.17).
- Never: prints a refusal as a warning, and never prints a success line next to a refusal.
- Owns: the console.

## Boundaries

There are three boundaries. All parsing and all refusals happen at them or inside the pure stages, and no stage re-validates what an earlier stage typed.

1. **USE to plugin.** The read package is this boundary. `SessionReader` reads the compiled `MModel` and the session's constant values. `SettingsParser` parses annotation strings. `Lowering` turns USE metamodel objects into `Ir`. No USE type crosses it, and the build test on imports keeps it that way.
2. **Plugin to disk.** `SpecWriter` owns the only writes and the only deletions in the output directory. `TlcRunner` owns its own working folder and nothing else.
3. **Plugin to TLC.** `TlcRunner` starts the pinned jar and parses its output into `TlcVerdict`.

A refusal reaches the user by one path: a stage returns `Refused`, the pipeline stops before `SpecWriter` writes, `SpecWriter.clear` removes the earlier spec, and `Reporter` writes each refusal through `Log.error`. A refusal never ends as a warning above a written spec.

USE prints an evaluation exception in an `init` or `derive` expression as nothing and stores undefined (trap 3.19, fork#29). The plugin cannot see that, because it reads the model and not the state. It is a USE bug that the fork fixes through use-mode's three roles.

## The source of truth for the model

The plugin reads `session.system().model()`, the model that USE compiled, and nothing else. It never opens the `.use` file, never looks for a file named after the model, and never compiles an intermediate model of its own. This closes class 4.8 and plugins#201, #207 and #191 by construction. A `refines atomic` map over two lines is one `Expression` in `MModel.refinement()`, so its layout cannot leak.

`MModel.refinement()` returns `null` when the model declares no refinement, and an empty map for `refines atomic` with no `map` line (read: `MModel.java`). `SessionReader` turns `null` into `Optional.empty()` at the boundary, so no later stage tests for `null`.

The initial state comes from the `init` operation that `@tla(init="C::op")` names. `BodyLowering` lowers it into `Ir.Model.init`, and the emitter writes it as `Init` from the empty state. The same lowering serves a settings step that calls the `init` operation, so there is one translation of that body.

## Entry point

One shell command, `tla`, with two forms:

```
tla <outDir>                write <Model>.tla and <Model>.cfg into <outDir>
tla -check <outDir>         write both, run TLC on them, and print the verdict
```

`-tlc <jar>` overrides the jar path. The default is `tla2tools.jar` next to the plugin jar. The runner checks the jar's sha256 on every run.

The command translates model constants (plugins#190). It has no GUI action. A GUI action would be a second entry point with no exit code, and nothing in the claims needs one. A GUI action can call the same pipeline later with no change to it.

The public Java API is one class, `TlaGenerator`, with two methods:

```
Outcome<GeneratedSpec> generate(Source source)
Outcome<TlcVerdict>    check(GeneratedSpec spec, Path outDir, TlcRunOptions options)
```

- `generate` runs `SettingsParser` through `Emitter` and returns the first stage's `Refused`, or the spec. It never writes a file and never runs TLC.
- `check` calls `SpecWriter`, then `TlcRunner`, and returns the first `Refused`, or the verdict. It never calls `clear`. The caller does that on a refusal, as `TlaCommand` does.
- Neither method catches a refusal, prints, or holds state between calls.

`Source.of(MModel, ConstantValues)` in the read package builds the input and returns `Outcome<Source>`. It raises `CONSTANTS_UNSET` itself, and `SessionReader` calls it with the session's values, so the check has one place. `TlaGenerator` imports no USE type. A package-private overload, `generate(Source, Hooks hooks)`, applies a `Program` change between `CheckPlanner` and `Emitter` and passes a set of disabled refusal codes to the stages (see the check seam). The public method passes no change and no disabled code. `TlaCommand` and the check seam are the only callers.

## The check seam

The scaffold unit of step 6 builds a differential harness, `ClaimHarness`, in `TlaPlugin/src/test/`, in package `org.tzi.use.tla`. It runs each claim of `claims-a.tsv` and `claims-b.tsv` on the real tools.

1. **Parse the claims.** `ClaimParser` reads the two TSV files into `Claim` records. The `predicate` column becomes one variant of a sealed `ClaimPredicate`: `VerdictEquals`, `DistinctStatesEqual(n)`, `ReachableValuesEqual(projection)`, `InitialStateEqual`, `ValuesPerStateEqual(query)`, `TraceLengthEqual(n)` or `Refused(code, element)`. A predicate the parser cannot place fails the harness, so a new claim cannot pass by default.
2. **Run USE.** The harness runs the claim's scenario in the real USE build, `java -jar use-gui.jar -nogui -q`, with a timeout (trap 3.21). It fails on any error line in the output, not on the exit code alone (trap 3.17), and it counts an `N/A` invariant as a failure (trap 3.18).
3. **Run the plugin.** In the same USE run, the scenario's last command is `tla -check <dir>`. The plugin then reads the model that USE compiled, as the user's run does. A refused claim reads the refusal from the same console output (class 4.10).
4. **Run the judge.** The harness runs TLC on the claim's judge and cfg from `handover/judges/` with the pinned jar and one worker.
5. **Compare.** The predicate compares the plugin's `TlcVerdict` with the judge's verdict and with USE's output. Projections use `Names`, which the harness gets from `TlaGenerator`, so a test never guesses a generated identifier.
6. **Run the broken variant.** Each claim's `broken_variant` is a typed `Mutation` in the test source set, never a patch on generated text (U6 finding 3). The harness runs the same predicate on the mutant and fails when the predicate still holds (class 4.7).

```
sealed interface Mutation permits ProgramChange, DisableRule
record ProgramChange(UnaryOperator<Program> change)   // a proved claim, passed to the generate hook
record DisableRule(RefusalCode code)                  // a refused claim: the stage that owns the code skips that rule
```

A `ProgramChange` edits the IR, the plan or the prelude. For a-4 it makes `Range(3, 1)` non-empty. For a-16 it replaces `MapGet`'s prelude operator with a bare function application. For b-25 it replaces `Viewed` with a `Safety` that has no view. The hook runs after `CheckPlanner`, so a mutant skips the checks on purpose.

A `DisableRule` is the claim's broken variant, a generator that ignores the construct. The stage that owns the code accepts the construct and lowers it as the variant states, most often as `Skip`, and the pipeline runs on through `SpecWriter`. The predicate must then fail. For b-7 a spec file exists afterwards, and for b-15 and b-46 the run gives no refusal that names `op_print` or `Buf::blockwait` (inventory 4.7). A mutant that the stage cannot lower ends in another refusal code, and the predicate, which asserts the code, fails as well.

The coverage table of this document becomes `TlaPlugin/src/test/resources/coverage.tsv` in the scaffold unit, which is then its one copy. A harness test fails when the ids of that file differ from the ids of `claims-a.tsv` and `claims-b.tsv`, and when a claim row has no `Mutation`.

Claim b-5 sets `N = 0`, which USE's `constants` command refuses (read: claim b-5). The harness calls `TlaGenerator.generate` with those values as `ConstantValues`, then compares TLC's `AssumptionFalse(Positive)` with USE's refusal of the same values. This is the one claim that does not go through the shell command. Claims b-25 and b-26 run TLC with a `VIEW` and an `ACTION_CONSTRAINT`, but `s5-s5.use` carries no annotation for either (read). The scaffold spec writer adds the two annotation keys and a model copy that uses them.

Claims b-12 to b-14 share `models/b/probe-soil.use` with the refused b-15 and b-16. A refusal writes no spec, so the plugin refuses that whole model. The harness cases of b-12 to b-14 therefore run on a copy of the model without the refused operations, the `for` loops and the `Color` enum, which no claim reads. That copy is an oracle gap with the claim files. Issue 239 tracks it, and the unit that lands b-12 logs it in `p2p/tla-plugin/decisions.tsv` with the oracle, the file, the line and the ambition "nothing wrong in silence".

A claim with judge `use` compares the plugin's verdict with USE's check output only. A claim with judge `none: a check of TLC against itself` (b-27, b-28) compares two plugin runs.

## Coverage

Each claim maps to the component that answers it. A refused claim names the component that refuses it. "Prelude" is the `Prelude.STANDARD` that the emitter writes. Every proved claim also passes through `Emitter` and `TlcRunner`, which the table lists only where they carry the meaning.

| Claim | Status | Answered by | Note |
| --- | --- | --- | --- |
| a-1 | proved | ExprLowering | Nested if keeps the first arm whose guard holds |
| a-2 | proved | ExprLowering | |
| a-3 | proved | ExprLowering | `SetMap` |
| a-4 | proved | ExprLowering, Prelude | `IntDiv` and `IntMod` through `UseDiv` and `UseMod` |
| a-5 | proved | ExprLowering | |
| a-6 | proved | ExprLowering | `any` on a Sequence picks the first match |
| a-7 | proved | ExprLowering, Prelude | `Undef` |
| a-8 | proved | StateLowering, BodyLowering | Attributes as functions, `RECURSIVE` query operators |
| a-9 | proved | ExprLowering | |
| a-10 | proved | ExprLowering | |
| a-11 | proved | ExprLowering | |
| a-12 | proved | ExprLowering, Prelude | `Powerset` |
| a-13 | refused | Prelude, TlcRunner | Guard stops TLC above 16 elements, and the runner reports `EvaluationError` |
| a-14 | proved | ExprLowering, Prelude | `AnyOf` |
| a-15 | proved | ExprLowering | `MapLit`, `MapPut` as `:>` and `@@` |
| a-16 | proved | ExprLowering, Prelude | `MapGet` on a missing key is `Undef` |
| a-17 | refused | USE parser | USE refuses the model, so the plugin never runs |
| a-18 | proved | ExprLowering, Prelude | `FunctionSet` |
| a-19 | proved | ExprLowering, Prelude | Undefined element gives `Undef` |
| a-20 | refused | Prelude, TlcRunner | Guard stops TLC past 65536 maps |
| a-21 | refused | StateLowering, ExprLowering | `REAL_TYPE` |
| a-22 | refused | ExprLowering | `BARE_POW` |
| a-23 | refused | ExprLowering | `SORT_STRING_KEY` |
| b-1 | proved | Emitter | Module and `EXTENDS` |
| b-2 | proved | ExprLowering, Emitter | Query operations as operators |
| b-3 | proved | SessionReader, Emitter | `CONSTANTS` and their cfg values |
| b-4 | proved | CheckPlanner | `INVARIANT` |
| b-5 | proved | Emitter, TlcRunner | `ASSUME`, `AssumptionFalse` |
| b-7 | refused | SessionReader | `CONSTANTS_UNSET` |
| b-8 | proved | ModelAnalysis, Emitter, CheckPlanner | `INSTANCE ... WITH` and `PROPERTY Refines` |
| b-9 | proved | Emitter, CheckPlanner | Empty map |
| b-11 | refused | ModelAnalysis | `REFINES_NON_PROCESS_STEP` (2.13) |
| b-12 | proved | BodyLowering | Runs on a copy of `probe-soil.use` without the refused operations (issue 239) |
| b-13 | proved | BodyLowering | As b-12 |
| b-14 | proved | BodyLowering | As b-12 |
| b-15 | refused | BodyLowering | `OUTPUT_STATEMENT`. No spec is written, so it has no action for `op_print` |
| b-16 | refused | BodyLowering | `UNLABELLED_WHILE` |
| b-17 | proved | SettingsParser, CheckPlanner | `ProcessBody(NONE)` |
| b-18 | proved | SettingsParser, CheckPlanner | `ProcessBody(WEAK)` |
| b-19 | proved | BodyLowering, CheckPlanner | `ConcurrentCalls`, leads-to |
| b-20 | proved | BodyLowering | |
| b-21 | proved | CheckPlanner | `<<A>>_v` from `angle` |
| b-22 | proved | CheckPlanner | |
| b-23 | proved | CheckPlanner | Deadlock checking |
| b-24 | proved | CheckPlanner, Emitter | Terminating stutter (1.11) |
| b-25 | proved | CheckPlanner | `Viewed` |
| b-26 | proved | CheckPlanner | `Safety` with an action constraint |
| b-27 | proved | CheckPlanner | `Safety` with a state constraint from `bound_T` |
| b-28 | proved | CheckPlanner | `Safety` with symmetry |
| b-29 | proved | ExprLowering, CheckPlanner | Clock attribute and invariant |
| b-30 | proved | CheckPlanner | `Liveness`: always, eventually, leads-to |
| b-32 | proved | CheckPlanner | |
| b-33 | proved | BodyLowering, Emitter | `Init` from the `init` operation |
| b-34 | proved | BodyLowering | `Assert` |
| b-36 | proved | BodyLowering | Undefined assertion fails the call |
| b-38 | proved | BodyLowering | Jump to the opening label |
| b-39 | refused | BodyLowering | `UNLABELLED_WHILE_AWAIT` |
| b-41 | refused | BodyLowering | `CHOICE_OUTSIDE_PROCESS` |
| b-43 | proved | BodyLowering | `await` in a labelled `while` |
| b-44 | proved | BodyLowering | `await` in an `if` branch |
| b-45 | proved | BodyLowering | Holding `await` adds no step boundary (1.7) |
| b-46 | refused | BodyLowering | `AWAIT_IN_NESTED_BLOCK` |
| b-47 | refused | BodyLowering | `AWAIT_NOT_FIRST` |
| b-48 | proved | BodyLowering | |
| b-50 | proved | BodyLowering | |
| b-51 | proved | BodyLowering | |
| b-52 | proved | BodyLowering | |
| b-53 | refused | ModelAnalysis | `LATE_PROCESS_CREATION` |
| b-54 | refused | ModelAnalysis | `PROCESS_WITHOUT_INIT` |
| b-55 | proved | BodyLowering, ModelAnalysis | Procedures and their stacks |
| b-57 | refused | ModelAnalysis | `RECURSIVE_PROCEDURE` |
| b-58 | refused | ModelAnalysis | `PROCEDURE_RESULT` |
| b-60 | proved | ExprLowering, Emitter | `Formula.EnabledOf` |
| b-62 | refused | Lowering | `ENABLED_OUTSIDE_INVARIANT` on the step, `ENABLED_OF_REFUSED_STEP` on each of the 3 invariants |

The table has 23 rows from `claims-a.tsv` and 51 from `claims-b.tsv`, 74 in all. Recount with `awk -F'\t' 'FNR>1' claims-a.tsv claims-b.tsv | wc -l` in `p2p/tla-plugin/handover/`.

## Two open questions

### An await inside a nested block: refuse

**Recommendation.** The plugin refuses an `await` inside a nested `begin ... end` block, with `AWAIT_IN_NESTED_BLOCK`, naming the operation.

**Evidence.** Log row 86 of `prototypes/use-to-tla/tla-protocol-log.tsv` has the decision "translated await at any depth of one body". Its reason cell, in the same row, says "an await inside a nested block is refused" (read). The row's runs cover two forms only: a looping consumer whose `await` stands in a labelled `while` (13 states) and an `await` in an `if` branch (6 states). No judge covers a nested block. The verdict lists the form as refused, inventory row 2.8 lists it, and claim b-46 states the refusal. Decision 1.3 keeps every unproven construct an explicit refusal. So the row's decision cell is wider than its evidence, and the refusal is the reading the evidence supports.

A nested block can declare locals, as `u8-block.use` does with `declare u`. A step boundary inside the block would need that local to live across steps as a frame variable, which is an encoding no judge checks (inferred). A later unit can lift the refusal with a judge that crosses a block local over an `await`.

### Integer division: translate with USE's meaning

**Recommendation.** The plugin translates `div` and `mod` with two prelude operators that truncate toward zero, as USE does, and never writes `\div` or `%` for them.

```
UseDiv(a, b) == IF b = 0 THEN Undef
		ELSE LET q == (IF a >= 0 THEN a ELSE -a) \div (IF b > 0 THEN b ELSE -b)
		     IN IF (a >= 0) = (b > 0) THEN q ELSE -q
UseMod(a, b) == IF b = 0 THEN Undef ELSE a - b * UseDiv(a, b)
```

Both return `Undef` when either operand is `Undef`, through the emitter's usual undefined rule.

**Evidence.** USE computes `div` as Java's `i1 / i2` and `mod` as `i1 % i2` (read: `Op_integer_idiv` and `Op_integer_mod` in `StandardOperationsNumber.java`). Java truncates toward zero, so `-7 div 2 = -3` and `-7 mod 2 = -1`. A divisor of 0 throws `ArithmeticException`, which `ExpStdOp.eval` catches and turns into undefined (read). The spec gives the same `Undef`, so a zero divisor never stops TLC with an `Assert`. TLA+'s `\div` rounds toward negative infinity and `%` is in `0..b-1` (tla.md rule 11). Worked by hand: `UseDiv(-7, 2)` takes `q = 7 \div 2 = 3` and the signs differ, so it gives -3. `UseMod(-7, 2) = -7 - 2 * (-3) = -1`. `UseDiv(7, -2) = -3` and `UseMod(7, -2) = 1`, as Java gives (inferred, not run).

Claim a-4 checks only `7 div 2 = 3` and `7.mod(2) = 1` (read: `core.use`, invariant `arith`). No claim checks a negative operand. The unit that lands `IntDiv` and `IntMod` with claim a-4 therefore lands a new judged claim in the same PR. USE evaluates `a div b` and `a mod b` for every `a` in `-20..20` and every `b` in `-5..5`, 0 included, and TLC evaluates `UseDiv` and `UseMod` on the same pairs. The claim's `ProgramChange` replaces `UseDiv` and `UseMod` in the prelude with plain `\div` and `%`, and must fail at `(-7, 2)`.

Refusing `div` and `mod` would drop claim a-4, which is proved. A refusal of negative operands only is not possible, because the sign is known only when the spec runs.

**The 32-bit boundary.** USE's `Integer` is a Java `int`, and its arithmetic wraps with no error (kapp667/use4llm issue 54). `Integer.MIN_VALUE div -1` gives `Integer.MIN_VALUE` in Java (read, not measured). TLC's integers have the same 32-bit range, and TLC stops with an explicit error at the bound, such as "Overflow when computing 2^32" (inventory 3.9). The plugin adds no bound check of its own. `TlcRunner` parses TLC's overflow message into `EvaluationError`, and `Reporter` prints it through `Log.error`, so a run that reaches the bound never ends as `NoError`. Where USE wraps, USE and the spec disagree, but the spec's side is an explicit error and is not wrong in silence. The wrap is a USE bug, and the fork fixes it under issue 54.

## Unit list

Step 6 plans the units. This list fixes their boundaries so that each unit has a component and a claim set. The order puts the scaffold first.

1. **Scaffold.** `TlaCommand`, `Outcome` and `Refusal`, `SessionReader`, `SettingsParser`, `SpecWriter`, `TlcRunner`, `Reporter`, an empty `Lowering` that refuses everything with `UNKNOWN_*`, `ClaimHarness`, the build test on imports and the coverage test. Claims: b-7, and the gate command.
2. **Expressions.** `StateLowering`, `ExprLowering`, `Prelude`. Claims: a-1 to a-23, b-1, b-2, and the new `div` and `mod` claim.
3. **Settings steps and check plan.** `BodyLowering` for statements without labels, `CheckPlanner` and `Exploration`. Claims: b-3 to b-5, b-12 to b-15, b-21 to b-23, b-25 to b-30, b-32 to b-34, b-36. This unit logs the oracle gap of b-12 to b-14.
4. **Labelled bodies.** Step cutting, `await`, `goto`, concurrent calls. Claims: b-16, b-19, b-20, b-38, b-39, b-43 to b-46, b-48.
5. **Processes.** `ProcessBody`, the process call graph rules, `either` and `with`. Claims: b-17, b-18, b-24, b-41, b-47, b-50 to b-54.
6. **Procedures.** Claims: b-55, b-57, b-58.
7. **Refinement.** Claims: b-8, b-9, b-11.
8. **ENABLED.** Claims: b-60, b-62.

`either` and `with` have no proved claim in the claims files, and only b-41 refuses them (read). Inventory 6.5 marks their state counts free until plugins#213 closes. Unit 5 translates them only if it lands a claim with a judge on full states. Otherwise it refuses them everywhere.

## Rationale

### Alternatives considered

**Translate in one visitor from the metamodel to text.** One pass, with the fewest types. Rejected. It mixes scope decisions, analysis and printing. A refusal would sit next to the text it guards, and the call-graph rules of 2.1 and 2.10 would need a second pass anyway. It would also lean on `MStatementVisitor`, which drops `either`, `with`, `assert`, `await` and `goto` in silence.

**Emit PlusCal and run `pcal.trans`.** PlusCal would give the `pc` and stack encoding for free. Rejected. Inventory 1.5, 1.13 and 1.19 say that a failed step is undone and counts as disabled, which TLA+ writes as the guard of one action and PlusCal cannot undo. A holding `await` adds no boundary (1.7), and `either` is a union of results inside a sequence (1.17). The judges are compared by TLC verdicts and states, not by step text. The labelling rules 18 and 19 stay as refusals, because USE checks them at run time only (1.14).

**Write a partial spec that leaves a refused operation out.** It would let b-12 to b-14 run on the shared `probe-soil.use`. Rejected. A spec without one step is a warning followed by a result, and claim b-7 expects no file. The cost is the oracle gap of issue 239.

**Throw refusals as exceptions.** Rejected. The first refusal would hide the others, and claim b-62 expects four errors from one model. An exception also blurs "the plugin refuses this model" and "the plugin has a bug".

**Add a GUI action, or put the plugin in use-core.** Rejected. A GUI action has no exit code, and no claim needs it. The plugin needs no change to USE, and the brief places it in `TlaPlugin/`.

### Which principle changed which choice

- **redesign-from-first-principles.** The process declaration is read from `MOperation.isProcess()`, not from an annotation. Each graft was folded into the pipeline as if it had been there from the start: the b-62 rule moved into `Lowering` instead of a partial IR, and the mutation hook takes the `Program` that the emitter already reads.
- **foundational-thinking.** The `Ir` comes before any component. The emitter and the harness share one naming table, `Names`.
- **model-the-domain.** `OpRole` replaced a set of flags on an operation. `Step` with an optional opening `await` replaced a rule checked in several places. `Exploration` replaced three refusal checks in the planner.
- **type-system-discipline.** `Formula` keeps `ENABLED` out of action bodies. `CheckedModel` keeps an unanalysed IR from the planner. `TlaIdent` puts the clash check in `Naming`. `IntDiv` as its own variant keeps `\div` out of the output. `Viewed` cannot hold an invariant.
- **boundary-discipline.** The read package is the only importer of `org.tzi.use.uml`, and a build test enforces it. Annotation strings are parsed once, by `SettingsParser`. `null` from `MModel.refinement()` becomes `Optional` at the boundary. The `switch` with a refusing `default` makes an unknown USE class an explicit error.
- **minimize-reader-load.** One writer to the console, one writer to disk, and one package that reads USE. A reader who asks "where does this refusal come from?" finds one `RefusalCode` and one component. The emitter's full parenthesization removes the precedence rules a reader would otherwise check per expression.

## Synthesis

**Base.** Candidate 3. Its refusal boundary and its types are the strictest, and it is the only candidate whose USE source claims all checked out. Its `Lowering` dispatches with a `switch` and a refusing `default`, so `either` and `with` cannot vanish through the empty `processWithVisitor` bodies (issue 53). The cross-judge scored candidate 3 at 31, candidate 1 at 30 and candidate 2 at 28, and recommended candidate 3 as the base.

**Grafts.**

- From candidate 1: the oracle gap for b-12 to b-14 on the shared `probe-soil.use`, tracked by issue 239. See the check seam.
- From candidate 1: one stage for both halves of b-62. Candidate 3 split them between `ExprLowering` and `ModelAnalysis`, and `ModelAnalysis` never runs after `Lowering` refuses, so the three invariant errors never printed. `Lowering` now raises all four.
- From candidate 1: the `Exploration` sum type. It replaces candidate 3's `Reduction` and the planner's three refusal rules on the configuration. A lint can be skipped, and a type cannot.
- From candidate 1: `SpecWriter.clear`. Candidate 3 wrote no new file on a refusal but left the old one. This shape adds the header test, so the plugin never deletes a file it did not write.
- From candidate 2: a broken variant is a typed `Program -> Program` change through a package-private `generate` hook, never a patch on generated text. This shape adds `DisableRule` for refused claims, which a `Program` cannot express.
- From candidate 2: the build test that only the reader imports `org.tzi.use.uml`. Candidate 3's own text had two readers of `Source`, `SettingsParser` and `Lowering`. The reader is therefore the read package, and `TlaGenerator.generate` takes a `Source` instead of an `MModel`.
- From candidate 2: the test that the coverage ids equal the claim ids.

**Corrections from the judge.** a-17 maps to the USE parser, as candidate 3 already had. A zero divisor gives `Undef`, as candidate 3 already had. The 32-bit boundary now states what the plugin does, with issue 54 and inventory 3.9.

**Rejected.** Candidate 2's PlusCal back end, for the reasons in the rationale. Candidate 2's interim refusal of `div` on anything but non-negative literals, because it would refuse every `div` on an attribute, and the exhaustive claim lands with the operators. Candidate 1's `ProcessStepBlock` smart constructor, because candidate 3's `Step` type already holds the `await` rule. Candidate 1's `MStatementVisitor` walk, for the silent path above. Candidate 2's eight stages and second place to look for a refusal, against one owner per refusal here.

**Convergence.** All three candidates write no spec on a refusal, refuse an `await` in a nested block on the evidence of inventory 2.8, the verdict and claim b-46, and translate `div` and `mod` with operators that truncate toward zero. Two of three write TLA+ directly. All three keep one shell command as the entry point.

## Blind check, round 1

The blind check of commit 7ad7be2 is in `evidence/step5-blind-findings.md`. Each line names the finding, the section that changed and the change. M3, M4, M6, M7, M13, M14 and M16 stay open, and the lead tracks them.

- B1, "Lowering": `ExprLowering` dispatches `ExpStdOp` a second time through the `StdOps` table on the operation and its operand types, and refuses a missing key with `UNKNOWN_OPERATION`.
- B2, "Lowering": `StateLowering` accepts only the allow-list of proved model features and refuses each other feature by its own code, with one test per code.
- B3, "Lowering": the subclass form of 2.20 cannot reach `ExprLowering`, because `StateLowering` refuses every generalization.
- B4, "Program and exploration" and "CheckPlanner": `Refines` is a `PropertyCheck` that only `Liveness` holds, and the planner refuses a reduction next to a refinement map.
- B5, "Naming", "Entry point" and "Program and exploration": `Naming`, `TlaGenerator` and each `Prelude` operator now have a written contract.
- M1, "Outcome and refusal": `Refused` holds a `NonEmptyList<Refusal>`.
- M2, "Generated spec and verdict" and "TlcRunner": `NoError` carries a `StateGraph` that `TlcRunner` parses from the state dump.
- M5, "The check seam": `DisableRule` replaces `DropRefusal`, so the stage skips the rule, `SpecWriter` runs, and the predicate must fail.
- M8, "Generated spec and verdict" and "SpecWriter": `GeneratedSpec` holds the atomic module, and `SpecWriter` writes and clears every file whose header names the USE model.
- M9, "The intermediate model" and "Lowering": `Stmt` has no `for` and no block, and `BodyLowering` refuses both with `FOR_LOOP` and `NESTED_BLOCK`.
- M10, "Outcome and refusal", "Naming" and "SpecWriter": an `InternalError` calls `clear`, `Naming` makes `ModuleName` and refuses a standard module's name, and the atomicity claim now matches what renames give.
- M11, "TlcRunner" and "Boundaries": the runner classifies every TLC message by its code, refuses a warning or an unknown message, and owns its working folder.
- M12, "Reporter": every verdict other than `NoError` goes through `Log.error`, so a `-q` run exits 2 on it.
- M15, "The intermediate model": `Either` and `With` are `ProcessStmt`s, so an action or procedure body cannot hold them.
- M17, "CheckPlanner": a `View` next to an invariant or an association is refused with `VIEW_WITH_CHECK`, and the planner never drops a check.
