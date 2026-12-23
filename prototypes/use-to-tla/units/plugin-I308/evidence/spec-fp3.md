# Lazy values, generated names, written values and kinds of collection in the TLA+ plugin

Goal: the plugin is never wrong in silence. The first fix made undefined values and preconditions count. After it, a blind check of 751 model runs still found verdicts that differ from USE with no error, and ordinary models that stop with a TLC parse error. This change closes the four causes of those findings. All measurements are on `58d59842` ("before") and on `58d59842` plus `fix-fp3.diff` ("after").

## 1. Behavior today

`hidden/live3.sh USE_HOME TLC_JAR SCRATCH` runs one small model per form through USE's `check` or `step`, and through `tla -check`. It holds each model and its commands. `hidden/live3-head.out` is its output before the change and `hidden/live3-fix.out` its output after.

| Cause | Wrong with no error today | Stops today with `TLC_OUTPUT_UNKNOWN` or a wrong code |
| --- | --- | --- |
| 1. A value that TLC never evaluates | `1-unread`, `1-unread-pass`, `1-overwritten`, `1-init`, `1-map-pair`, `1-formula` | `1-map-order`, `1-sorted` |
| 2. Names chosen one by one | `2-label-done`, `2-label-done-ends`, `2-label-await` | the thirteen other cases whose name starts with `2-` |
| 3. Values in the wrong syntax | none | all five cases |
| 4. Equality across kinds of collection | `4-bag-sequence`, `4-map-sequence`, `4-empty`, `4-mixed`, `4-element` | none |

`1-formula` and `1-map-pair` are not in the findings. The search of section 5 and the reading of section 2.1 found them.

## 2. Behavior required

### 2.1 Every value that USE evaluates is evaluated

Rule: when USE evaluates an expression at some point, the generated text reads its value at that point if the expression can stop the run. A text can stop the run when it contains an `Assert` or calls an operator that does. Reading `x` means requiring `x = x` before the rest.

TLC evaluates a `LET` definition, an operator argument and the right side of `/\`, `\/` and `=>` only when it needs them. The table gives the places where this can hide a stop.

| Place | What the text does | Judge |
| --- | --- | --- |
| Assignment to a local, in a step or in the init body | reads the value, then runs the rest | USE refuses the call |
| Argument of a query call, of `including`, `includes`, `excludes`, `count` and `append` | reads each argument that can stop once, then applies the operator | USE's result is `N/A` |
| `Map{k1 \|-> v1, k2 \|-> v2}` | reads `k1`, `v1`, `k2`, `v2` in this order, and stops after the first pair with an undefined part. Both parts of a pair are read | `Map{1 \|-> self.u, self.f(7) \|-> 1}` is undefined in USE, and `Map{self.u \|-> self.f(7)}` is `N/A` |
| `sortedBy` | reads the key of each element before it sorts | USE's result is `N/A` |
| `and`, `or`, `implies` with `oclIsEnabled()` | reads a right operand that can stop unless the left one decides the result. An undefined left operand does not decide | USE's result is `N/A` |
| Attribute assignment, call record, frame of a procedure, `new`, link | no change: the next value of a variable is always evaluated | the generated steps search of section 5 |
| Condition of `if` and `while`, `await`, domain of `with`, precondition | no change: TLC reads them to choose the successor | the same |
| Refinement map, temporal property | no change: a refused query there stops the run today | the blind check, three properties |
| Two-valued `and`, `or`, `implies` outside `oclIsEnabled()` formulas | no change: `UAnd`, `UOr` and `UNot` read the operands in USE's order | the verdicts of section 5 |

### 2.2 One rule for every generated name

Rule: `Emitter` asks one place for every name that it writes. That place keeps the set of names already written and the names of the model. A wanted name that is free is used as it is. A wanted name that is taken gets a number and `_` in front, such as `1_P_run_next`. No USE name starts with a digit, so a numbered name cannot equal a name of the model, and the numbers make generated names unique among themselves.

- The rule covers actions, step operators, `pc`, stack and frame variables, query operators, properties, `Terminating`, `Abs`, iterator variables, `let` and `with` variables, formals, and the numbered `LET` definitions.
- The set of names in scope is shared by every text that can end up in one definition. An argument whose text is copied into a precondition therefore keeps names of its own.
- An iterator with no name in the model (`$e`, `$elem`) gets a name made from it with a digit in place of `$`.
- A field of a tuple that is a TLA+ keyword, or that is no TLA+ field name, gets a digit and `f` in front, on both the literal and the read.
- A constant that has the name of a word in the prelude is declared after the prelude. Every other constant stays where it is.

Program counters follow the same rule with one addition: labels of the model are served first. A label `Done` keeps the value `"Done"`, and the end of the body becomes `"1_Done"`. `Ir.LabelRef` says whether a label comes from the model or from the plugin, and two labels are equal only when both the text and that origin agree. Traces therefore show the labels as the user wrote them.

`NAME_CLASH` stays for two elements of the model that give one identifier. A name that the plugin makes no longer causes it.

A name of the model that no TLA+ module can declare is refused with `NAME_RESERVED` and its element: a name with `$`, a name of underscores and digits only, a name that starts with `WF_` or `SF_`, and the name of an operator of the prelude.

### 2.3 One way to write a value, and one for the configuration file

- In the module, one function writes a string literal. It escapes `\`, `"`, line feed and carriage return. A tab stays as it is.
- A constant goes into the configuration file only when TLC's grammar for that file can hold its value: an integer from 0 to 2147483647, a Boolean, a string of printable ASCII characters without `\` and `"`, or a set of such values.
- Any other constant is defined in the module, right after the prelude, with the module's own way to write the value. It is then absent from `CONSTANTS` and from the configuration file.

### 2.4 Equality follows the static types

USE never finds values of two kinds equal. The kinds are Set, Bag, Sequence, OrderedSet, Map, tuple with a given set of part names, each basic type and each enumeration. The spec writes a Bag, a Map and a Sequence as functions, so TLC can find them equal. The static types decide as follows.

| Static types of `a = b` | Generated text |
| --- | --- |
| Same kind, and element types that agree at every depth | TLA+ equality, as today |
| An object or `null` against anything | TLA+ equality, as today: TLC finds a model value unequal to every other value |
| `OclAny` against a basic type | TLA+ equality, as today: TLC stops with an error when it compares two basic kinds |
| Two known and different kinds, such as `Bag(Integer)` and `Sequence(Integer)` | true only when both are undefined, as in USE |
| Anything else, such as `OclAny` against `OclAny` or a collection, the abstract `Collection` type, or `Set(String)` against `Set(Integer)` | refused with `UNKNOWN_OPERATION` |

The element types of a collection must agree in the same way wherever its elements are compared:

- An operation that compares elements (`includes`, `excludes`, `count`, `including`, `get`, `put`, `union`, `intersection`, `includesAll`, `-`, `asSet`, `flatten`, `product`) is refused with `UNKNOWN_OPERATION` when the two element types do not agree.
- A `Set` or `Bag` literal, or the keys of a `Map` literal, with elements of two kinds is refused with `UNKNOWN_EXPRESSION`. `Set{Bag{1}, Sequence{1}}` is such a literal.

A refusal removes the invariant or the operation from the slice, and the run ends with `PARTIAL_PASS` or `ONLY_INITIAL_STATES`, never with `pass`.

### 2.5 The growth of nested calls

The text of an operand that can stop is written once and shared. For `self.f(self.f(...))` where `f` has a precondition, the invariant has these lengths in characters:

| Nested calls | Before | After |
| --- | --- | --- |
| 2 | 383 | 343 |
| 4 | 1,391 | 631 |
| 8 | 72,047 | 1,238 |
| 14 | not measured | 2,149 |

This item and `sortedBy` are both in the change. Each costs a few lines in functions that section 2.1 changes anyway.

### 2.6 Claims

Each claim is a test that runs USE and `tla -check` on one model through the real shell. The judge is USE's `check` after the listed commands, or the state that USE reaches. The models and commands are in `hidden/live3.sh` under the name of the case, except for N15 to N17 and the length in E10. Every console line and every field below comes from a run of the tried change. `exit_status` is 0 for `pass`, 3 for `partial_pass`, 4 for `refused`, 11 for `deadlock`, 12 for `invariant_violated`, 13 for `property_violated` and 14 for `evaluation_error`. "Pass" means no `Error:` line and `"outcome":"pass"`.

New class `UnreadValueTest`, target `//plugins/TlaPlugin:it_UnreadValueTest`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| E1 | `1-unread` | refuses the call, `x` stays 0 | `Error: tla: EVALUATION_ERROR C::f: precondition small failed` |
| E2 | `1-unread-pass` | refuses the call | same as E1 |
| E3 | `1-overwritten` | refuses the call | same as E1 |
| E4 | `1-init` | refuses the init call | same as E1 |
| E5 | `1-unread-defined` (works today) | OK | pass |
| E6 | `1-map-pair` | N/A | same as E1 |
| E7 | `1-map-order` | OK | pass |
| E8 | `1-sorted` | N/A | same as E1 |
| E9 | `1-formula` | N/A | `Error: tla: EVALUATION_ERROR P::g: precondition small failed` |
| E10 | `1-nested` (works today) | OK | pass, and the text of `Lt` with 8 nested calls is less than 3 times its text with 4 |

New class `GeneratedNamesTest`, target `//plugins/TlaPlugin:it_GeneratedNamesTest`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| N1 | `2-label-done` | OK, `step` waits at `Done` | `Error: tla: DEADLOCK after 1 steps` |
| N2 | `2-label-done-ends` | OK | pass |
| N3 | `2-label-await` | the call waits with `x` = 1 | `Error: tla: DEADLOCK after 2 steps` |
| N4 | `2-label-idle` | OK | pass |
| N5 | `2-label-next-pc` | OK | pass |
| N6 | `2-label-local` | OK | pass |
| N7 | `2-label-twice` | FAILED | `Error: tla: INVARIANT_VIOLATED Lt after 3 steps` |
| N8 | `2-label-twice-pass` | OK | pass |
| N9 | `2-argument` | FAILED | `Error: tla: INVARIANT_VIOLATED Lt after 2 steps` |
| N10 | `2-shadow-let`, `2-shadow-quantifier`, `2-shadow-with` | OK | pass, for each |
| N11 | `2-implicit` | OK | pass |
| N12 | `2-constant-a` | OK | pass |
| N13 | `2-tuple-field` | OK | pass |
| N14 | `2-attribute-frame` | OK | pass |
| N15 | an attribute `$v` | OK | `Error: tla: NAME_RESERVED C::$v: C::$v has the reserved name C_$v is not supported.` |
| N16 | an invariant `WF_a` | OK | `Error: tla: NAME_RESERVED C::WF_a: C::WF_a has the reserved name WF_a is not supported.` |
| N17 | the resource `u9c-wrong.use` with its class `Counter` renamed `Abs` and its class `Inc` renamed `Refines` | as `u9c-wrong.use` | `Error: tla: PROPERTY_VIOLATED Refines after 1 steps`, the line that `u9c-wrong.use` gives today |

New class `ValueSyntaxTest`, target `//plugins/TlaPlugin:it_ValueSyntaxTest`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| S1 | `3-newline` | FAILED before the step, OK after | `Error: tla: INVARIANT_VIOLATED Lt after 0 steps` |
| S2 | `3-newline-size` | OK | pass |
| S3 | `3-constant-string` | OK | pass |
| S4 | `3-constant-negative` | FAILED | `Error: tla: INVARIANT_VIOLATED Lt after 0 steps` |
| S5 | `3-constant-set` | OK | pass |

New class `CollectionKindTest`, target `//plugins/TlaPlugin:it_CollectionKindTest`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| K1 | `4-bag-sequence` | FAILED | `Error: tla: INVARIANT_VIOLATED Lt after 0 steps` |
| K2 | `4-map-sequence` | FAILED | same as K1 |
| K3 | `4-empty` | OK | pass |
| K4 | `4-undefined` (works today) | OK | pass |
| K5 | `4-mixed` | FAILED | `tla: slice removed=C::Lt(UNKNOWN_EXPRESSION) omitted=none`, then `Error: tla: PARTIAL_PASS the run did not cover C::Lt` |
| K6 | `4-element` | FAILED | `tla: slice removed=C::Lt(UNKNOWN_OPERATION) omitted=none`, then the `Error:` line of K5 |
| K7 | `4-same` (works today) | OK | pass |

Two formal judges complete the claims. `fuzz3.py` compares every invariant of a generated model with USE's `check`, before and after one call. `fuzz3_steps.py` compares the set of states that TLC reaches with the set that USE reaches through every schedule of `step` or of one call. Each exits 1 on a difference.

The gate line of `ClaimHarnessTest` does not change: `claims live=72 pending=4 failed=0 surviving-mutants=0`.

### 2.7 Broken variants

Each variant is one edit of the changed code. Each was built and run, and the live cases of the claims in the last column fail on it.

| Cause | Variant | Claims that fail |
| --- | --- | --- |
| 1 | the value of a local is not read | E1 to E4 |
| 1 | the parts of a map pair are read as other operands are, so an undefined key hides its value | E6 |
| 1 | the sort keys are not read first | E8 |
| 1 | a right operand is not read when the left one is undefined | E9 |
| 2 | a name that is taken is given again | N1 to N8, N10, N14 |
| 2 | the `pc` value of a label is its text | N1 to N4 |
| 2 | a label of the model does not carry its origin | N1 to N4 |
| 2 | a copy of the state has its own set of names | N9 |
| 3 | a line break in a string stays as it is | S1, S2 |
| 3 | every integer goes into the configuration file | S4, S5 |
| 3 | every string goes into the configuration file | S3 |
| 4 | an equality ignores the kinds | K1, K2, K3, K6 |
| 4 | every two element types agree | K5 |

## 3. Where the change goes

| Root cause at `58d59842` | File and line |
| --- | --- |
| A local becomes a `LET` whose value is not read | `core/Emitter.java:1038`, `run` |
| `force` writes the operand twice, once to read it and once to use it | `core/Emitter.java:1224`, `force` |
| All keys of a map literal are read before its values | `core/Emitter.java:1371` |
| `SortByKeys` receives keys that were not read | `core/Emitter.java:1366` |
| `formula` and `falsity` leave out the right operand when the left one is undefined | `core/Emitter.java:1097` and `:1111` |
| Names are built from text at each place. A clash is found by an exception after the fact, and only for some names | `core/Emitter.java:36`, `Clash`, and `core/CheckPlanner.java:89`, `emitChecked` |
| The end, the idle value and the labels of `await` are plain labels, equal to a label of the model with the same text | `read/BodyLowering.java:92` and `:196` |
| A copy of the state for a branch or a precondition gets its own copy of the counters of names, so two texts of one definition take the same number | `core/Emitter.java:70`, `St.copy` |
| The string literal escapes two characters only | `core/Emitter.java:1092`, `quote` |
| Every constant goes into the configuration file | `core/Emitter.java:425` |
| `=` ignores the static types | `read/ExprLowering.java:357` |

The kinds of section 2.4 go into a new class, `read/Kinds.java`. `Ir.LabelRef` gains its origin. No port signature, refusal code or self-model element changes.

## 4. Smallest change

1. Read the value of a local, of a map pair, of a sort key and of a right operand where section 2.1 says so. One function shares an operand and reads it once, and replaces `force`.
2. Give `Emitter` one set of names and one function that returns a free one. Send every name through it. Delete `Clash` and `emitChecked`.
3. Give `LabelRef` its origin, and one map from label to `pc` value that serves the labels of the model first.
4. Escape two more characters in `quote`. Decide per constant whether the configuration file can hold it, and define the others in the module.
5. Compare the static types before an equality or an operation that compares elements is lowered.

The `Kinds` class compiles to one class file and `Clash` disappears. `build/baseline/entries/TlaPlugin.jar.txt` changes by two lines:

- add `org/tzi/use/tla/read/Kinds.class` after `org/tzi/use/tla/read/ExprLowering.class`
- remove `org/tzi/use/tla/core/Emitter$Clash.class`

## 5. Results on the tried change

- `hidden/live3.sh`: exit 0, `PASS live`, 38 cases. On `58d59842`: exit 1, `34 of 38 cases differ`. The four that agree are the cases that work today.
- The hidden check of the first fix, `live.sh`, still ends with `PASS live` on its 24 cases.
- `bazel test --config=ci` on `//plugins/TlaPlugin:unit`, `//plugins/TlaPlugin:gate_test` and `//use-assembly:release_entries_test`: exit 0, 3 of 3 pass.
- `bazel test --config=ci //plugins/TlaPlugin:it`: exit 0, 59 of 59 pass.
- The thirteen broken variants of section 2.7 were built and run. Each fails the live cases of its claims.

`fuzz3.py`, four batches in a row, each with new seeds, 80 invariants per model. No silent mismatch, no false alarm and no state difference. After the first batch the generator was corrected, because one of its models did not compile in USE.

| Seeds | Depth, statements | Models | Verdicts compared | Not OK in USE | TLC stopped | of these, OK in USE | Refused invariants |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1000 to 1014 | 3, 3 | 14 | 1,851 | 1,377 | 9 | 3 | 6 |
| 1100 to 1114 | 3, 4 | 15 | 2,129 | 1,576 | 15 | 5 | 12 |
| 1200 to 1214 | 4, 3 | 15 | 1,798 | 1,314 | 21 | 6 | 24 |
| 1300 to 1314 | 3, 3 | 15 | 1,701 | 1,227 | 14 | 4 | 15 |

`fuzz3_steps.py`, four batches in a row with new seeds, no difference in the states or in the ends of the runs:

| Seeds | Models compared | States | Ends |
| --- | --- | --- | --- |
| 1000 to 1030 | 30 | 128 | 35 |
| 1100 to 1130 | 29 | 136 | 36 |
| 1200 to 1230 | 29 | 177 | 38 |
| 1300 to 1330 | 31 | 170 | 47 |

The last three batches of each tool stopped with an error on these forms that USE accepts:

| Cause | Verdicts | Calls |
| --- | --- | --- |
| `flatten()`, or `collect` with a collection as its body, over an undefined element | 7 | 0 |
| `sortedBy` with an undefined key or element | 5 | 3 |
| An object of a class with a one-letter name in a set with a tuple | 2 | 0 |
| `includes` of an undefined value in a `powerset()` | 1 | 0 |
| A call that ends the body of a procedure, refused with `UNKNOWN_STATEMENT` | 0 | 1 |

### Existing tests whose expected output changes

No Java test changes: the 59 targets of `:it` pass with no edit.

Six journeys of the skill `verify-tla-plugin` record the sha256 of the generated module and configuration file: `check-stops-before-tlc`, `choice-lowered`, `enabled-invariant-violated`, `expr-core-checked`, `labelled-body-lowered` and `self-model-refused`. Their transcripts, exit statuses and verdict files stay the same. The hashes change because a second iterator or a second branch now has a number, such as `1_it__x` or `Lock_n_2` in place of a repeated `it__x` or `Lock_n_1`. The other 30 journeys pass. The six `expected-files.txt` need new hashes.

Three broken variants of two skills patch a source line that no longer exists, and need the new line:

| Skill script | Variant | New line |
| --- | --- | --- |
| `verify-tla-plugin-labels/make-broken-jar.sh:22` | its only one | the jump to the label takes the `LabelRef` itself |
| `verify-tla-plugin-process/make-broken-jar.sh:32` | `terminating` | the action name is the variable `terminating` |
| `verify-tla-plugin-process/make-broken-jar.sh:36` | `return-done` | the variable is `pcVar(c.rec())` |

### What passes today and is refused after

- A model where a refused query is assigned to a local that is not read. USE refuses the call, so the pass was wrong.
- An equality or a collection operation whose static types do not decide the kinds: two elements of type `OclAny`, elements of an abstract `Collection` type, `Set(String)` against `Set(Integer)`, and literals with elements of two kinds. The pass was right on some of these models. The spec cannot tell the right ones from the wrong ones, because a Bag, a Map and a Sequence share one encoding. A tag on every value would tell them apart. It would change every operator and make every run slower, for expressions that compare unrelated types.
- An element or a constant with the name of a prelude operator that the module does not use, such as a constant `MapGet`. One fixed list of 15 names is easier to state than a list that depends on the model. The message names the element.

No other model that passes today was found refused.

## 6. Found, not fixed

- A class with a one-letter name, such as `C`, makes `C_1` a typed model value of TLC. A set that holds both an object and a value of another type then stops with `TLC_OUTPUT_UNKNOWN`.
- `flatten()`, or `collect` with a collection as its body, over an undefined element stops with `TLC_OUTPUT_UNKNOWN` where USE gives a value.
- `sortedBy` with an undefined key or element, and `includes` of an undefined value in a `powerset()`, stop with `TLC_OUTPUT_UNKNOWN` where USE gives a value.
- The text of a formula with `oclIsEnabled()` doubles at each nested `and`, `or` or `implies` whose operand can stop the run.
- USE reports an internal error, "unbound variable", when a later step of a process reads a declared local that has no value.
- In a statement, USE warns about a refused query with no parameter and goes on. The plugin stops with `EVALUATION_ERROR`.
- An `await` whose condition is undefined is an error in USE and a disabled step in the spec. This is the documented decision.
- A call that ends the body of a procedure is refused with `UNKNOWN_STATEMENT`.
