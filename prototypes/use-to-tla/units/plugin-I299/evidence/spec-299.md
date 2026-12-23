# Spec: issue #299, the generated spec grows exponentially with the nesting of an expression

The TLA+ plugin must be usable in a project's CI on a complete USE model, and never wrong in silence. A long ordinary expression must translate to a spec that grows with the expression, and its value must stay the one that USE computes.

Every number below was measured on `d17fd91d` ("base") and on `fix-299.diff` applied to it ("fix"), unless the line says otherwise. Sizes are the bytes of the generated `.tla`.

## 1. Behavior today

`Emitter.guarded` prints an operand that can be undefined once in the `Undef` test and once in the value. The operand text holds the same pattern, so each level multiplies the text.

Growth of a generated family: one expression nested 2, 4, 6 and 8 times. `x3` means that each level triples the added text.

| Family | Base, k = 2 / 4 / 6 / 8 | Growth per level | Fix, k = 4 / 8 / 20 |
| --- | --- | --- | --- |
| `self.n + 1 + 1`, right nested `+`, unary `-` | 2683 / 3355 / 6043 / 16795 | x2 | 2769 / 2973 / 3615 |
| `div` | 2846 / 3578 / 6506 / 18218 | x2 | 2937 / 3161 / 3863 |
| comparison in an `if` condition | 3465 / 18665 / 261865 / 4153065 | x4 | 3061 / 3575 / 5135 |
| `union`, `including`, `-`, `select`, `collect`, `append` | 2839 / 4111 / 9199 (`union`, to k = 6) | x2 | 2969 / 3373 / 4615 |
| `subSequence` over a nested sequence | 2819 / 3623 / 6839 (to k = 6) | x2 | 2910 / 3158 / 3932 |
| `subSequence` with a nested index | 4231 / 29751 / 438071 / 6971191 | x4 | 3403 / 4129 / 6325 |
| `sortedBy` | 3304 / 13144 / 170584 (to k = 6) | x4 | 3121 / 3481 / 4611 |
| `first()` | 2692 / 3400 / 6232 / 17560 | x2 | 2787 / 3023 / 3764 |
| `last()` | 2835 / 5715 / 31635 / 264915 | x3 | 2799 / 3047 / 3835 |
| `any` on a sequence | 2956 / 4720 / 11776 / 40000 | x2 | 2963 / 3375 / 4654 |
| `Sequence{e..3}` | 2826 / 3936 / 8376 / 26136 | x2 | 2866 / 3118 / 3904 |
| `put` on a map, nested `put` value | 2990 / 4670 / 11390 / 38270 | x2 | 3178 / 3754 / 5512 |
| invariant | 3223 / 5767 / 15943 / 56647 | x2 | 2775 / 2979 / 3627 |
| precondition, assigned value | 2805 / 4077 / 9165 / 29517 | x2 | 2730 / 2934 / 3579 |
| `n := n + 1` repeated in the `init` operation | 4846 / 26806 / 224446 / 2003206 | x3 | 3094 / 3752 / 5738 |
| `z := z + z` on a local of the `init` operation | 2598 / 3078 / 4998 / 12678 | x2 | 2633 / 2749 / 3133 |
| `z := z + z` on a local of a call record | 8515 / 84743 / 1303371 (to k = 6) | x4 | 4188 / 4758 / 6555 |

These print each operand once and grow linearly on the base: `and`, `or`, `xor`, `implies`, `not`, `=`, `<>`, `isUndefined`, nested `exists`, `let`, tuple fields, navigation, the range of a set, a chain of assignments in a step.

These print an operand twice at one level only, so they do not compound: the guard `# Undef` of an assignment's receiver, of a link's ends, of a `with` range and of a procedure call's receiver, and the domain of a step parameter.

On the base, a sum of 10 terms takes 3.4 s, and one of 20 terms gives a 43 MB spec that TLC does not finish in 300 s.

## 2. Behavior required

Judges: USE's own evaluator (`check`, or a query in the shell) and TLC. Model files are in `models/`. The command is `tla -check -tlc TLC_JAR out` under `-q`. New tests go in a new class `org.tzi.use.tla.harness.NestedExprClaimsTest`, target `//plugins/TlaPlugin:it_NestedExprClaimsTest`, unless the line names another place. `coverage.tsv` gets no row, so the gate line of H12 stays as it is.

| Claim | Input | Expected | Broken variant that must fail |
| --- | --- | --- | --- |
| C1, size | An invariant `self.n + self.n + ... = T * self.n` with T terms, and a second one that joins 10 comparisons of T/10 terms with `and`. T = 10, 20, 40, 200. The shell's default heap | Exit 0, `distinct_states=3`. Measured sizes 3611, 5018, 7838, 30999 (60399 at 400). Assert `size(T) <= 3000 + 160 * T`, and that size(200) - size(40) is at most 6 times size(40) - size(10) | `share` returns its text: 45127 bytes at T = 10 |
| C2, depth | The same model at T = 200 | Exit 0. TLC parses and evaluates it | `in` does not record its bindings, so LETs nest: TLC's parser fails, `TLC_OUTPUT_UNKNOWN`. Without `-Xss64m` in `TlcRunner`: TLC message 1005, stack overflow |
| C3, value | `models/deep.use`: 25 invariants. An attribute that is never set, and a division by 0, at each of the depths 1 to 6 of a 7-term sum are undefined. The rest covers a 41-term sum, an undefined operand absorbed by `or`, tested by `isUndefined`, or used as a condition, and nested `first`, `last`, `sortedBy`, `subSequence`, set difference and `size` | USE's `check` finds all 25 true at n = 0, 1 and 2. The plugin exits 0 with `distinct_states=3` and all 25 names in `invariants=` | `guarded` tests only the operands that are atoms: TLC fails on `Undef + 1` |
| C4, contexts | `models/contexts.use`: a 41-term sum in the `init` operation, a precondition, an `if` condition, an assigned value, `await`, a `with` range, a local of a process, under `\A`, `\E` and two nested `\E`, in a set filter, a set image, a sort key and `any`, next to `ENABLED`, in a step with weak fairness, and in an always, an eventually and a leads-to property | Exit 0, `distinct_states=9`, `actions=C_inc,P_run,Terminating`, 8 invariants, 3 properties. The base gives the same 9 states on the same model with 4 terms, in 1196797 bytes. The fix gives 47745 bytes with 41 terms | The bindings of a process local move out to the action: TLC evaluates them again at each use and does not finish in 300 s. Bound the test at 60 s |
| C5, names | `models/capture.use` with `constants v2 = 3`: an invariant `v1`, a constant `v2`, a class `v` with an attribute `_1` (its TLA+ name is `v__1`), a parameter `v3`, a local `v4`, an iterator named `v1`, a `let` named `v2` | Exit 0, `distinct_states=5`, on the base too | The name is `v1` instead of `1v`: TLC's parser fails. The name is always `0v`: the same |
| C6, sort of a sort | `Sequence{3, 1, 2}->sortedBy(x \| x)->sortedBy(y \| -y)->first() = 3` | Exit 0. On the base, TLC's parser fails, because the inner `k__` falls in the scope of the outer one | `share` returns its text |
| C7, start state | An `init` operation with `c.n := c.n + 1` 4, 8 and 20 times | 3094, 3752, 5738 bytes at most, and one initial state with the value USE computes | `bind` inlines every closed value: 8526 bytes at 4 and 106446 at 8 |
| C8, unchanged text | An invariant `self.n > 0`, a precondition `self.n < 2` and a step `self.n := self.n + 1` | The text is the base's, byte for byte: `(IF ((C_n[self]) = Undef) THEN Undef ELSE (C_n[self] > 0))`. Place: `EmitterTest`, target `it_EmitterTest` | `atomic` is always false (not run) |
| C9, wrong sum | C1's model with `T + 1` instead of `T` | USE's `check` fails, and the plugin exits 12 | A verdict that maps exit 12 to 0 (not run) |

`hidden/live.sh` drives C1 (40 terms), C3 (one undefined operand under 10 more terms) and C9. It prints `FAIL translate-and-check` on the base and `PASS live` on the fix.

## 3. Where the change goes

Root cause: `Emitter.guarded` (line 1228) takes the finished text of the body and prints `ex(x, st)` again for each test. `exU11`, `ex` (`AnyOf`, `Quant`) and `IfThen` repeat the pattern by hand. `FIRST`, `LAST`, `SEQ_TO_SET`, `Range`, `SortBy` and `FirstMatch` print an operand twice or more in the body itself. `bind` and `AssignLocal` write a value inline in the start state, and `AssignLocal` does so in a call record, so the next read copies it.

Files: `core/Emitter.java`, and one flag in `tlc/TlcRunner.java`. No port signature changes.

## 4. Smallest change

An operand that is printed more than once is bound once, in a `LET` around the guard, when its text is not an atom. An atom is a name, a number, or a name with indexes that are names, in parentheses or not. The text of an atom stays as it is today.

`self.n + 0 + 0` becomes `(LET 1v == (IF ((C_n[self]) = Undef) THEN Undef ELSE (C_n[self] + 0)) IN (IF ((1v) = Undef) THEN Undef ELSE (1v + 0)))`.

Rules:

1. Name. A bound name is a number followed by `v`, such as `1v`. TLA+ accepts a name that starts with a digit when it has a letter. A USE identifier never starts with a digit, and every other name of the module starts with a USE identifier or a fixed letter, so no clash is possible. The number grows through one definition, so two bindings never share a name in one scope. No refusal and no table of taken names is needed.
2. Flat. When the operand's text is itself a `LET`, its bindings move in front of the new one: `LET 1v == a 2v == b IN c`. TLC's parser fails at 120 nested `LET`s and accepts 200 in one.
3. Scope. A binding moves only from an operand to the guard around it. The two are in one scope, so a binding never leaves a quantifier, a set constructor, a function constructor or a LAMBDA.
4. Statements. A binding never moves out to a statement. TLC evaluates a `LET` inside an expression once, and evaluates a `LET` around an action again at each use.
5. Start state. A closed value stays inline unless it prints the inline text of a state variable a second time. A closed local stays inline when it is an atom.
6. Stack. `TlcRunner` starts TLC with `-Xss64m`. With the default stack, 200 terms overflow TLC's stack.

### Encodings compared

Probe: one operand that prints a line each time TLC evaluates it, under d nested guards, in nine contexts: an invariant, under `\A` and `\E`, in set and function constructors, in the value of an action, over a primed variable, in a guard, in `ENABLED`, in `WF_vars`, and in a temporal property with `[]`, `<>` and `[][A]_v`.

| | Today's text | `LET`, flat | Library operator, `UAdd(a, b)` |
| --- | --- | --- | --- |
| Text | doubles per level | linear, about 75 bytes per level | linear, about 10 bytes per level |
| Evaluations of the operand per state, all nine contexts | 2^d times the operator's count (512 against 2 at d = 8 in an invariant) | constant in d | constant in d, the same count as `LET` |
| TLC result | same | same, valid in all nine | same, valid in all nine |
| TLC time | 0.6 to 1.1 s at d = 8 | the time of d = 1 | the time of d = 1 |
| Deepest nesting with TLC's default stack | about 10 | 200, not 400. Nested `LET`: 80, not 120 | 200, not 400 |
| Covers a body with a bound variable (`select`, `sortedBy`, `exists`, `any`) | yes | yes | only with a LAMBDA, which needs a name again |
| Journeys whose expected files change | none | 8 of 22 with a spec | up to 22 (inferred), because every spec prints the library |

A `LET` lifted to the top of the definition is not valid: an operand under `\E x` can read `x`.

`LET` wins on the committed cost and on coverage. The operator's text is shorter and is a later option.

### Texts that change

- `verify-tla-plugin`, `expected-files.txt` (hashes only, no transcript changes) of 8 journeys: `check-stops-before-tlc`, `choice-lowered`, `expr-core-checked`, `map-checked`, `procedure-lowered`, `process-lowered`, `refines-violated`, `self-model-refused`. To regenerate one, run `scripts/drive.sh USE_HOME PLUGIN_JAR journeys/NAME WORK TLC_JAR` and copy `WORK/NAME/files.txt` to `expected-files.txt`. The other 23 journeys pass.
- `verify-tla-plugin-expr/make-broken-jar.sh`, variant `quant-undefined`: its `sed` looks for a line that changed. New command: `sed 's/return in(lets, undef(q.s(), st) ? "(IF (" + set + ") = Undef THEN Undef ELSE " + quant + ")" : quant);/return in(lets, quant);/'`. The 44 other variants of the `make-broken-jar.sh` scripts still build.
- `TlaCommandThrowableTest`, C2: it needs a heap error in the core stage and gets one from 24 terms, which now translate. New trigger, checked: a step whose body is `if self.n > I then self.b := true end` for I = 0 to 23, with `-Xmx256m`. It gives `INTERNAL_ERROR core: java.lang.OutOfMemoryError: Java heap space` and exit 2. It relies on the first line of section 5, so it moves again when that is fixed.
- The sync commits of the `verify-tla-plugin*` skills, because `Emitter.java` is a covered file.

### Runs on the tried diff

| Command | Result |
| --- | --- |
| `bazel test --config=ci //plugins/TlaPlugin:unit //plugins/TlaPlugin:gate_test //plugins/TlaPlugin:it` | Exit 3: 52 of 57 pass. `it_TlaCommandThrowableTest` fails at C2, as listed above. `it_ChoiceJudgesTest`, `it_ProcedureRefusalsTest`, `it_SelfModelGeneratorTest` and `it_VerdictFileTest` timed out while other work filled the machine |
| The same four tests, one at a time | 4 of 4 pass, in 14 to 88 s |
| `bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-expr` | Exit 0, passed in 175 s |
| `drive.sh` on the 31 journeys | 23 pass, 8 differ in `expected-files.txt` only |

The other `verify-tla-plugin-*` skills did not run on the diff.


## 5. Found, not fixed

- Statements in sequence after an `if`, or after an `either`, are printed in each branch, so k `if`s in a row give 2^k copies: 3092, 6112, 18204 and 66584 bytes at 2, 4, 6 and 8. 20 of them exhaust a 512 MB heap. The fix is a named continuation, not a binding of operands.
- TLC evaluates a `LET` around an action again at each use. `self.n := self.n + 1` 16 times in one step takes 15.5 s on the base and 20.1 s on the fix, and 18 times takes more than 40 s on both.
- `sortedBy` inside the key of a `sortedBy`: both bind `k__`, and TLC's parser fails. The run stops with `TLC_OUTPUT_UNKNOWN`.
- Two nested iterators with one name, `exists(x | ... exists(x | ...))`: the same failure.
- `any` prints the source text of its expression in its message, so nested `any` grows with the square of the depth.
- `tla -check` reports a TLC parse failure or stack overflow as `TLC_OUTPUT_UNKNOWN`, with no hint of the cause.
