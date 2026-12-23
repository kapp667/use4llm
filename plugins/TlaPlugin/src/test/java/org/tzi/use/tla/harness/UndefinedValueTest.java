package org.tzi.use.tla.harness;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Judged;

/**
 * A value that USE can give as undefined is never treated as defined in the generated spec. Each claim runs USE's own check
 * on the state that its commands build, then {@code tla -check} on the same model, and compares the two verdicts.
 */
class UndefinedValueTest {
	private static final String[] TWO_OBJECTS = {"!new C('p')", "!new C('q')", "!p.x := 0", "!q.x := 0", "check"};
	private static final String[] ONE_OBJECT = {"!new C('c')", "!c.setup()", "check"};
	private static final String[] ONE_PROCESS = {"!new P('p')", "check"};

	/** Two objects of C that a step moves from x = 0 to x = 2, with attributes that no operation sets. */
	private static Judged stepping(String invariant) {
		return Judged.of("""
				@tla(init="C::setup", invariants="every-state")
				model M
				@tla(objects="2")
				class C
				attributes
				  x : Integer init: 0
				  b : Boolean
				  o : C
				  s : Set(Integer)
				  u : Integer
				operations
				  setup()
				  begin
				    declare d : C;
				    d := new C
				  end
				  @tla(step="call")
				  bump()
				  begin
				    self.x := self.x + 1
				  end
				    pre small: self.x < 2
				  uno() : Integer = 1
				end
				constraints
				context C inv Lt: %s
				""".formatted(invariant), TWO_OBJECTS);
	}

	/** One object of C, and a process of P whose attribute u stays unset. */
	private static Judged process(String invariant) {
		return Judged.of("""
				@tla(init="C::setup", invariants="every-state")
				model M
				@tla(objects="1")
				class C
				attributes
				  x : Integer init: 0
				operations
				  setup()
				  begin
				    declare q : P;
				    q := new P
				  end
				end
				@tla(objects="1")
				class P
				attributes
				  u : Integer
				operations
				  process run()
				  begin
				    label A: self.u := self.u; label B: self.u := self.u
				  end
				end
				constraints
				%s
				""".formatted(invariant), ONE_PROCESS);
	}

	/** One object of C that the init operation sets to x = 0. */
	private static Judged single(String attributes, String body, String invariant, String... state) {
		return Judged.of("""
				@tla(init="C::setup", invariants="every-state")
				model M
				@tla(objects="1")
				class C
				attributes
				  x : Integer init: 0
				%s
				operations
				  setup()
				  begin
				    self.x := 0
				  end
				  @tla(step="call")
				  bump()
				  begin
				    %s
				  end
				    pre p: self.x < 2
				end
				constraints
				context C inv Lt: %s
				""".formatted(attributes, body, invariant), state);
	}

	@Test
	void V1_anIteratorOverACollectionWithAnUndefinedElementIsUndefined() {
		stepping("Set{self.b}->forAll(e | not (if e then 1 else 2 endif).isUndefined())").assertViolatedAsInUse(0);
	}

	@Test
	void V2_aQueryOnAnUndefinedReceiverIsUndefined() {
		stepping("self.o.uno() = 1").assertViolatedAsInUse(0);
	}

	@Test
	void V3_anUnsetFieldOfATupleIsUndefined() {
		single("  b : Boolean", "self.x := self.x + 1", "(if Tuple{p = self.b, q = 1}.p then 1 else 2 endif) = 2", ONE_OBJECT)
				.assertViolatedAsInUse(0);
	}

	@Test
	void V4_aFormulaWithOclIsEnabledOverAnUndefinedPartIsNotTrueWhenNegated() {
		process("context a, b : P inv Lt: not (b.u > 0 and a.oclIsEnabled())").assertViolatedAsInUse(0);
	}

	@Test
	void V5_anImplicationWithOclIsEnabledAndAnUndefinedPartIsNotTrue() {
		process("context P inv Lt: (self.u > 0 and self.oclIsEnabled()) implies false").assertViolatedAsInUse(0);
	}

	@Test
	void V6_aMapLiteralWithAnUndefinedValueIsUndefined() {
		stepping("not Map{1 |-> self.u}.isUndefined()").assertViolatedAsInUse(0);
	}

	@Test
	void V7_aMapPutOfAnUndefinedValueIsUndefined() {
		stepping("not Map{1 |-> 2}->put(1, self.u).isUndefined()").assertViolatedAsInUse(0);
	}

	@Test
	void V8_excludesOfAnUndefinedSetIsFalse() {
		stepping("self.s->excludes(1).isUndefined()").assertViolatedAsInUse(0);
	}

	@Test
	void V9_forAllOverAnUndefinedRangeIsUndefined() {
		stepping("(if self.s->forAll(e | true) then 1 else 2 endif) = 2").assertViolatedAsInUse(0);
	}

	@Test
	void V10_collectOfSetsHasTheUndefinedElementsOfTheSets() {
		stepping("Set{1}->collect(e | Set{self.u})->asSet()->forAll(y | not y.isUndefined())").assertViolatedAsInUse(0);
	}

	@Test
	void V11_countOfAnUndefinedSetIsZero() {
		stepping("self.s->count(1) = 0").assertPassAsInUse();
	}

	@Test
	void V12_theVariableOfWithOverAnUndefinedElementIsUndefined() {
		Judged.of("""
				@tla(init="C::setup", invariants="every-state")
				model M
				@tla(objects="1")
				class C
				attributes
				  x : Integer init: 0
				operations
				  setup()
				  begin
				    declare q : P;
				    q := new P
				  end
				end
				@tla(objects="1")
				class P
				attributes
				  b : Boolean
				  ok : Boolean
				operations
				  process run()
				  begin
				    label A: with v in Set{self.b} do self.ok := if v then true else false endif end
				  end
				end
				constraints
				context P inv Lt: self.ok.isUndefined()
				""", "!new P('p')", "step p 1", "check").assertPassAsInUse();
	}

	@Test
	void V13_aDivisionByZeroInAQuantifierBodyIsUndefinedAndNotAnError() {
		single("", "self.x := self.x + 1", "Set{0, 1}->forAll(e | (1 div e) + 1 > 5 or e = e)", ONE_OBJECT).assertPassAsInUse();
	}

	@Test
	void V14_anAttributeNamedWithAnUnderscoreDoesNotClashWithAContextVariable() {
		Judged.of("""
				@tla(init="c::setup", invariants="every-state")
				model M
				@tla(objects="1")
				class c
				attributes
				  _a : Integer init: 0
				  x : Integer init: 0
				operations
				  setup()
				  begin
				    self._a := self._a
				  end
				  @tla(step="call")
				  bump()
				  begin
				    self.x := self.x + 1
				  end
				    pre small: self.x < 1
				end
				constraints
				context a : c inv Lt: a._a = 0
				""", "!new c('k')", "!k.setup()", "!k.bump()", "check").assertPassAsInUse();
	}

	/** Not an undefined value: USE keeps the backslash of 'a\\tb' apart from the tab of 'a\tb', and so must the spec. */
	@Test
	void V15_aBackslashInAStringIsNotReadAsAnEscape() {
		single("  s : String init: 'a\\\\tb'\n  u : String init: 'a\\tb'", "self.x := self.x + 1", "self.s = self.u", ONE_OBJECT)
				.assertViolatedAsInUse(0);
	}
}
