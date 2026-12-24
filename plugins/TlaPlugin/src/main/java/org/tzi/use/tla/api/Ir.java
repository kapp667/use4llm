package org.tzi.use.tla.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The plugin-owned snapshot of the model: what the spec means, with no USE object and no text.
 * This is the U3 subset. A construct that no claim of the settings steps needs has no variant yet; the lowering
 * refuses it with a named code instead.
 */
public final class Ir {
	private Ir() {
	}

	/** The model's name and every element that the generated module is made of. */
	public record Model(String useName, List<Constant> constants, List<Assume> assumes, StateShape state,
			Optional<InitCall> init, List<Action> actions, List<Invariant> invariants, List<Query> queries,
			Optional<Refinement> refinement) {
		public Model {
			constants = List.copyOf(constants);
			assumes = List.copyOf(assumes);
			actions = List.copyOf(actions);
			invariants = List.copyOf(invariants);
			queries = List.copyOf(queries);
		}
	}

	/** The map of refines atomic, one line per mapped attribute. An attribute with no line maps to itself. */
	public record Refinement(List<Mapped> maps) {
		public Refinement {
			maps = List.copyOf(maps);
		}
	}

	/** One map line: the abstract value of the attribute, an expression over self, the object that holds it. */
	public record Mapped(AttrRef attr, Expr value) {
	}

	/**
	 * A query operation of a class: its OCL body over self and its parameters. A temporal property names it, or an
	 * expression calls it. The generated operator also takes the state variables that the body reads. pres: the
	 * preconditions; USE evaluates no expression whose query has one that is not true.
	 */
	public record Query(OpRef op, List<String> params, List<Assert> pres, Expr body) {
		public Query {
			params = List.copyOf(params);
			pres = List.copyOf(pres);
		}

		/** A query with no precondition. */
		public Query(OpRef op, List<String> params, Expr body) {
			this(op, params, List.of(), body);
		}
	}

	/** A model constant, named as in USE, with its type and the value that the session holds. */
	public record Constant(String name, TypeTag type, Expr value) {
	}

	/** An assume of the model. */
	public record Assume(String name, Expr body) {
	}

	/** The pools, the attributes and the associations: the variables of the spec. */
	public record StateShape(List<Pool> pools, List<AttrVar> attrs, List<AssocVar> assocs) {
		public StateShape {
			pools = List.copyOf(pools);
			attrs = List.copyOf(attrs);
			assocs = List.copyOf(assocs);
		}
	}

	/** The model values of a class: the class name and the size of its pool. */
	public record Pool(ClassRef cls, PoolSize size) {
	}

	/** An attribute of a class. */
	public record AttrRef(ClassRef cls, String name) implements ElementRef {
		@Override
		public ElementKind kind() {
			return ElementKind.ATTRIBUTE;
		}

		@Override
		public String toString() {
			return cls.name() + "::" + name;
		}
	}

	/** An attribute variable. Its init is a closed expression; empty means undefined. */
	public record AttrVar(AttrRef attr, TypeTag type, Optional<Expr> init) {
	}

	/** One end of an association. */
	public record End(String role, ClassRef cls, Multiplicity mult) {
	}

	/** The bounds of an end. An empty upper bound means unbounded. */
	public record Multiplicity(int lower, OptionalInt upper) {
	}

	/** A binary association: a set of pairs. */
	public record AssocVar(String name, End first, End second) {
	}

	/** The operation that builds the initial state: it creates the first object of its class and runs its body. */
	public record InitCall(OpRef op, Body body) {
	}

	/** A step of the environment. */
	public sealed interface Action permits CreateStep, CallStep, CallRecords, Processes {
	}

	/** The environment creates an object of the class. */
	public record CreateStep(ClassRef cls) implements Action {
	}

	/** The environment calls the operation on an object. The preconditions are in declaration order. */
	public record CallStep(OpRef op, List<Expr> pres, Body body, Map<String, Expr> params) implements Action {
		public CallStep {
			pres = List.copyOf(pres);
			params = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(params));
		}
	}

	/**
	 * Call records that run the operation step by step. A record starts from idle by binding self and running the
	 * first step; each later step runs from its label. The preconditions are checked when a record starts.
	 */
	public record CallRecords(OpRef op, int records, List<Expr> pres, Map<String, Expr> params, Body body) implements Action {
		public CallRecords {
			pres = List.copyOf(pres);
			params = Map.copyOf(params);
		}
	}

	/**
	 * The process operation of a class: every object of the class in the initial state runs the body once, step by
	 * step. The first step's label is each process's first program counter. Each step ends each path with a Goto.
	 */
	public record Processes(OpRef op, Body body, List<Procedure> procedures) implements Action {
		public Processes {
			procedures = List.copyOf(procedures);
		}

		public Processes(OpRef op, Body body) {
			this(op, body, List.of());
		}
	}

	/**
	 * An operation that a process calls as a PlusCal procedure: its parameters in order and its steps, cut as a
	 * process body. A Goto to Done returns to the caller. pres: the preconditions, which USE checks at the call.
	 */
	public record Procedure(OpRef op, List<String> params, List<Expr> pres, Body body) {
		public Procedure {
			params = List.copyOf(params);
			pres = List.copyOf(pres);
		}

		/** A procedure with no precondition. */
		public Procedure(OpRef op, List<String> params, Body body) {
			this(op, params, List.of(), body);
		}
	}

	/**
	 * A call, in a process step, of an operation whose body holds a label: a PlusCal procedure call. The lowering
	 * puts the Goto to the return point right after it, so the call ends its step.
	 */
	public record ProcCall(OpRef callee, Expr receiver, List<Expr> args) implements Stmt {
		public ProcCall {
			args = List.copyOf(args);
		}
	}

	/**
	 * An invariant of a class. vars: the context variables, each over every object of the class; self when the invariant
	 * names none. quiescent: the invariant is checked only where every call record is idle or done.
	 */
	public record Invariant(String name, ClassRef context, List<LocalRef> vars, Formula body, boolean quiescent) {
		public Invariant {
			vars = List.copyOf(vars);
		}

		/** An invariant that names no context variable: self. */
		public Invariant(String name, ClassRef context, Formula body, boolean quiescent) {
			this(name, context, List.of(new LocalRef("self")), body, quiescent);
		}
	}

	/** What an invariant says. Only a formula holds ENABLED, so an action body, which takes an Expr, cannot. */
	public sealed interface Formula permits Holds, Not, And, Or, Implies, ForAllObj, ExistsObj, EnabledOf {
	}

	/** The expression is true. */
	public record Holds(Expr expr) implements Formula {
	}

	public record Not(Formula f) implements Formula {
	}

	public record And(Formula a, Formula b) implements Formula {
	}

	public record Or(Formula a, Formula b) implements Formula {
	}

	public record Implies(Formula a, Formula b) implements Formula {
	}

	/** body holds for every object v of the class. */
	public record ForAllObj(LocalRef v, ClassRef cls, Formula body) implements Formula {
	}

	/** body holds for some object v of the class. */
	public record ExistsObj(LocalRef v, ClassRef cls, Formula body) implements Formula {
	}

	/** TLA+'s ENABLED of the receiver's process action: USE's receiver.oclIsEnabled(). */
	public record EnabledOf(Expr receiver, OpRef process) implements Formula {
	}

	/**
	 * The body of an operation: its steps, the first one run when the call starts. locals: the variables that it
	 * declares, each undefined until a statement assigns it.
	 */
	public record Body(List<Step> steps, List<LocalRef> locals) {
		public Body {
			steps = List.copyOf(steps);
			locals = List.copyOf(locals);
		}

		/** A body that declares no variable. */
		public Body(List<Step> steps) {
			this(steps, List.of());
		}

		/** The procedure calls of the body, at any depth of its steps. */
		public List<ProcCall> calls() {
			List<ProcCall> out = new java.util.ArrayList<>();
			steps.forEach(s -> calls(s.stmts(), out));
			return out;
		}

		private static void calls(List<Stmt> stmts, List<ProcCall> out) {
			for (Stmt s : stmts) {
				switch (s) {
					case ProcCall c -> out.add(c);
					case If i -> {
						calls(i.then(), out);
						calls(i.otherwise(), out);
					}
					case Either e -> e.branches().forEach(b -> calls(b.stmts().stream().filter(Stmt.class::isInstance).map(Stmt.class::cast).toList(), out));
					case With w -> calls(w.stmts().stream().filter(Stmt.class::isInstance).map(Stmt.class::cast).toList(), out);
					default -> {
					}
				}
			}
		}
	}

	/** The label of a step. user: the model writes it; a label that the lowering makes never equals one that the model writes. */
	public record LabelRef(String name, boolean user) {
		/** The label at which a call record, a process or a procedure ends. */
		public static final LabelRef DONE = new LabelRef("Done");
		/** The label of a call record that runs no call. */
		public static final LabelRef IDLE = new LabelRef("Idle");

		/** A label that the lowering makes. */
		public LabelRef(String name) {
			this(name, false);
		}
	}

	/** An atomic step: an optional await, then statements. */
	public record Step(LabelRef label, Optional<Expr> await, List<Stmt> stmts) {
		public Step {
			stmts = List.copyOf(stmts);
		}
	}

	/** The step ends here and the call record goes on at the label. The label Done ends the call. */
	public record Goto(LabelRef target) implements Stmt {
	}

	/** A local variable of a body. */
	public record LocalRef(String name) {
	}

	/** The types that a state variable or a constant can have. */
	public sealed interface TypeTag permits IntT, BoolT, StrT, ObjT, SetT, SeqT, MapT, TupleT {
	}

	/** Integer. */
	public record IntT() implements TypeTag {
	}

	/** Boolean. */
	public record BoolT() implements TypeTag {
	}

	/** String. */
	public record StrT() implements TypeTag {
	}

	/** An object of a class. */
	public record ObjT(ClassRef cls) implements TypeTag {
	}

	/** Set of the element type. */
	public record SetT(TypeTag elem) implements TypeTag {
	}

	/** Sequence of the element type. */
	public record SeqT(TypeTag elem) implements TypeTag {
	}

	/** Map from the key type to the value type: a TLA+ function. */
	public record MapT(TypeTag key, TypeTag value) implements TypeTag {
	}

	/** Tuple with named parts, in declaration order: a TLA+ record. */
	public record TupleT(List<Field<TypeTag>> parts) implements TypeTag {
		public TupleT {
			parts = List.copyOf(parts);
		}
	}

	/** A named part of a tuple type or of a tuple literal. */
	public record Field<T>(String name, T value) {
	}

	/** A statement of a body. */
	public sealed interface Stmt permits AssignAttr, AssignLocal, If, Assert, Skip, Create, LinkInsert, Goto, Either, With, ProcCall {
	}

	/** receiver.attr := value. */
	public record AssignAttr(Expr receiver, AttrRef attr, Expr value) implements Stmt {
	}

	/** v := value. */
	public record AssignLocal(LocalRef v, Expr value) implements Stmt {
	}

	/** if cond then ... else ... end. */
	public record If(Expr cond, List<Stmt> then, List<Stmt> otherwise) implements Stmt {
		public If {
			then = List.copyOf(then);
			otherwise = List.copyOf(otherwise);
		}
	}

	/** assert cond, with the message that TLC prints when it fails. */
	public record Assert(Expr cond, String message) implements Stmt {
	}

	/**
	 * either b1 | b2 | ... end: one branch whose await holds runs. It stands only in a process step; each branch
	 * ends with the rest of its step.
	 */
	public record Either(List<Branch> branches) implements Stmt {
		public Either {
			branches = List.copyOf(branches);
		}
	}

	/** A branch of either: the await that opens it, or none, then its statements. */
	public record Branch(Optional<Expr> await, List<Stmt> stmts) {
		public Branch {
			stmts = List.copyOf(stmts);
		}
	}

	/**
	 * with v in range do ... end: the body runs with v bound to one element of the Set range. An empty range
	 * disables the step. It stands only in a process step; the body ends with the rest of its step.
	 */
	public record With(LocalRef v, Expr range, Optional<Expr> await, List<Stmt> stmts) implements Stmt {
		public With {
			stmts = List.copyOf(stmts);
		}
	}

	/** No change. */
	public record Skip() implements Stmt {
	}

	/** target := new cls. */
	public record Create(LocalRef target, ClassRef cls) implements Stmt {
	}

	/** insert (first, second) into assoc. */
	public record LinkInsert(String assoc, Expr first, Expr second) implements Stmt {
	}

	/** An expression. */
	public sealed interface Expr permits IntLit, BoolLit, StrLit, UndefLit, SetLit, SeqLit, VarRead, AttrRead, ConstRef,
			Arith, Compare, BoolOp, IsUndef, SetOp, Quant, AnyOf, IfThen, Let, Unary, Binary, Range, Filter, SetMap, FirstMatch,
			QueryCall, AllOf, SubSeq, SortBy, RecordLit, FieldRead, MapLit, MapPut {
	}

	/** An Integer literal. */
	public record IntLit(long value) implements Expr {
	}

	/** A Boolean literal. */
	public record BoolLit(boolean value) implements Expr {
	}

	/** A String literal. */
	public record StrLit(String value) implements Expr {
	}

	/** The undefined value. */
	public record UndefLit() implements Expr {
	}

	/** A set of literals. */
	public record SetLit(List<Expr> elements) implements Expr {
		public SetLit {
			elements = List.copyOf(elements);
		}
	}

	/** A sequence of literals. */
	public record SeqLit(List<Expr> elements) implements Expr {
		public SeqLit {
			elements = List.copyOf(elements);
		}
	}

	/** self, a local or an iterator variable. */
	public record VarRead(String name) implements Expr {
	}

	/** receiver.attr. */
	public record AttrRead(Expr receiver, AttrRef attr) implements Expr {
	}

	/** A model constant. */
	public record ConstRef(String name) implements Expr {
	}

	/** The arithmetic operators of Integer. */
	public enum ArithOp {
		ADD, SUB, MUL, DIV, MOD
	}

	/** a op b on two Integers. DIV and MOD truncate toward zero and are undefined for b = 0, as USE's div and mod. */
	public record Arith(ArithOp op, Expr a, Expr b) implements Expr {
	}

	/** The comparison operators. */
	public enum CompareOp {
		EQ, NE, LT, LE, GT, GE
	}

	/** a op b. */
	public record Compare(CompareOp op, Expr a, Expr b) implements Expr {
	}

	/** The Boolean operators. */
	public enum BoolKind {
		AND, OR, NOT, IMPLIES, XOR
	}

	/** op over its arguments, in Kleene logic. */
	public record BoolOp(BoolKind op, List<Expr> args) implements Expr {
		public BoolOp {
			args = List.copyOf(args);
		}
	}

	/** e.isUndefined(). */
	public record IsUndef(Expr e) implements Expr {
	}

	/** The set operators. */
	public enum SetKind {
		IN, MINUS, INCLUDING
	}

	/** IN: x in s. MINUS: s - x. INCLUDING: s->including(x). */
	public record SetOp(SetKind op, Expr x, Expr s) implements Expr {
	}

	/** The quantifiers. */
	public enum QuantKind {
		FORALL, EXISTS
	}

	/** forall or exists v in s: body. */
	public record Quant(QuantKind kind, LocalRef v, Expr s, Expr body) implements Expr {
	}

	/**
	 * s->any(v | body) on a Set, or on the distinct elements of a Bag: undefined with no match, the match with one,
	 * and an explicit TLC error naming where with several. Undefined when s is.
	 */
	public record AnyOf(LocalRef v, Expr s, Expr body, String where) implements Expr {
	}

	/** if cond then a else b endif: undefined when cond is. */
	public record IfThen(Expr cond, Expr then, Expr otherwise) implements Expr {
	}

	/** let v = value in body. */
	public record Let(LocalRef v, Expr value, Expr body) implements Expr {
	}

	/** The one-operand operations: size of a Set, of a Sequence or of a String, emptiness, and first and last. */
	public enum UnaryOp {
		CARD, LEN, SET_EMPTY, SET_NOT_EMPTY, SEQ_EMPTY, SEQ_NOT_EMPTY, FIRST, LAST,
		/** Bag{...}: the bag of the elements of a Sequence, a function from element to count. */
		BAG_OF,
		/** A Set as a Bag: each element once. */
		SET_TO_BAG,
		/** The elements of a Sequence as a Set. */
		SEQ_TO_SET,
		BAG_SIZE, MAP_KEYS,
		/** powerset() through PowersetGuard. */
		POWERSET,
		/** flatten() of a Set of Sets, of Sequences and of Bags: the union of the elements. */
		FLATTEN_SETS, FLATTEN_SEQS, FLATTEN_BAGS
	}

	/** op(e): undefined when e is. FIRST and LAST are also undefined on the empty Sequence. */
	public record Unary(UnaryOp op, Expr e) implements Expr {
	}

	/** The two-operand operations of collections and Strings. */
	public enum BinaryOp {
		UNION, INTERSECTION, INCLUDES_ALL, EXCLUDES, COUNT, APPEND, CONCAT,
		BAG_UNION, BAG_COUNT,
		/** product(): the set of records [first |-> x, second |-> y]. */
		PRODUCT,
		/** functions() through FunctionsGuard: undefined when a set holds Undef. */
		FUNCTIONS,
		/** floor(pow(a, b)) and round(pow(a, b)) on Integers, through UsePow. */
		POW,
		/** get through MapGet: undefined on a missing key. */
		MAP_GET
	}

	/** a->op(b), or a.concat(b): undefined when a is, and when b is for UNION, INTERSECTION, INCLUDES_ALL and CONCAT. */
	public record Binary(BinaryOp op, Expr a, Expr b) implements Expr {
	}

	/** Set{lo..hi} or Sequence{lo..hi}: empty when hi < lo, and the one element Undef when a bound is undefined. */
	public record Range(Expr lo, Expr hi, boolean seq) implements Expr {
	}

	/** s->select(v | body), or s->reject(v | body): the elements whose body is true, or is not true. */
	public record Filter(LocalRef v, Expr s, Expr body, boolean reject, boolean seq) implements Expr {
	}

	/** s->collect(v | body)->asSet() on a Set: the set of the body's values. */
	public record SetMap(LocalRef v, Expr s, Expr body) implements Expr {
	}

	/** s->any(v | body) on a Sequence: the first element whose body is true, undefined with none. */
	public record FirstMatch(LocalRef v, Expr s, Expr body) implements Expr {
	}

	/** receiver.op(args) for a query operation. */
	public record QueryCall(OpRef op, Expr receiver, List<Expr> args) implements Expr {
		public QueryCall {
			args = List.copyOf(args);
		}
	}

	/** C.allInstances(): the objects of the class that exist. */
	public record AllOf(ClassRef cls) implements Expr {
	}

	/** s->subSequence(lo, hi) through UseSubSeq: undefined unless 1 <= lo <= hi <= size. */
	public record SubSeq(Expr s, Expr lo, Expr hi) implements Expr {
	}

	/** s->sortedBy(v | key) on a Sequence with an Integer key: stable on equal keys. */
	public record SortBy(LocalRef v, Expr s, Expr key) implements Expr {
	}

	/** Tuple{a = e, ...}: a TLA+ record. */
	public record RecordLit(List<Field<Expr>> parts) implements Expr {
		public RecordLit {
			parts = List.copyOf(parts);
		}
	}

	/** t.name on a tuple. */
	public record FieldRead(Expr t, String name) implements Expr {
	}

	/** Map{k1 |-> v1, ...}: a repeated key keeps its last value. */
	public record MapLit(List<Expr> keys, List<Expr> values) implements Expr {
		public MapLit {
			keys = List.copyOf(keys);
			values = List.copyOf(values);
		}
	}

	/** m->put(k, v): m with k mapped to v, every other key kept. */
	public record MapPut(Expr m, Expr k, Expr v) implements Expr {
	}
}
