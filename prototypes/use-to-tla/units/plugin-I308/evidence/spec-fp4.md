# Assigned parameters, run-time types, reserved words and refused init operations in the TLA+ plugin

Goal: the plugin is never wrong in silence. It gives USE's verdict, or it refuses with an explicit message. Two earlier changes closed the known classes of silent errors. A later check of 2,663 runs in the real shell found four more. This change closes the cause of each. All measurements are on `371e77b4` ("before") and on `371e77b4` plus `fix-fp4.diff` ("after"). Every claim of the two earlier specs stays true.

## 1. Behavior today

`hidden/live4.sh USE_HOME TLC_JAR SCRATCH` runs one small model per form through USE's `check` and through `tla -check`. It holds each model and its commands. `hidden/live4-head.out` is its output before the change and `hidden/live4-fix.out` its output after. `on-base.md` shows that the main branch has the same four silent errors.

| Cause | Wrong with no error today | Stops today with `TLC_OUTPUT_UNKNOWN` or a wrong code |
| --- | --- | --- |
| 1. A parameter that the body assigns counts as defined | `1-if`, `1-if-ok`, `1-not` | none |
| 2. An equality reads the declared type, and USE reads the type that built the value | `2-if`, `2-let`, `2-sequence`, `2-nested`, `2-tuple`, `2-undefined`, `2-attribute`, `2-as-set`, `2-product`, `2-assigned-later`, `2-other-operation` | none |
| 3. The list of reserved words is written by hand and is not complete | `3-inv-CONSTRAINT`, `3-inv-INVARIANT`, `3-inv-PROPERTY`, `3-inv-POSTCONDITIONS`, `3-inv-_POSSIBLE` | `3-inv-SPECIFICATION`, `3-inv-INIT`, `3-inv-LAMBDA`, `3-inv-NEW`, `3-inv-WITNESS`, `3-model-THEOREM`, the three `3-const-` cases, `3-attribute` |
| 4. The init operation has no check for what USE refuses | `4-twice`, `4-twice-local`, `4-undefined` | `4-assign` |

`1-if-ok` is a false alarm: USE says OK and the plugin reports a violation. Every other silent case is a false pass.

These silent forms are not in the findings. The search of section 5 or the reading of USE's evaluator found them:

- `2-attribute`. Two attributes have one declared tuple type. Their values come from `Tuple{p = null, q = self.n}` and `Tuple{p = self.n, q = null}`. No `OclAny` occurs in the model.
- The invariant names `POSTCONDITIONS` and `_POSSIBLE`.

## 2. Behavior required

### 2.1 A value is defined only when no statement can make it undefined

Rule: a parameter of a `calls` operation counts as defined only when no statement of the body assigns it. The domain of such a parameter cannot hold an undefined value: `param_p="null true"` is refused with `SETTING_BAD_VALUE`, and a parameter with no domain with `UNKNOWN_MODEL_ELEMENT`.

The text of a model whose parameters are never assigned does not change.

These are all the places where the plugin decides "defined" without a look at the value. Line numbers are those of `core/Emitter.java` at `371e77b4`.

| Place | Why it is right, or what changes |
| --- | --- |
| Parameter of a call record, line 351 | **changes**, by the rule above |
| Parameter of a call record in its first step, line 364 | right: it is bound by the domain, and a later assignment in the same step replaces the entry (lines 991 to 999) |
| Local of a process, parameter or local of a procedure, lines 256 and 273 | right: always taken as possibly undefined |
| Parameter of a step, line 884 | right: the domain says whether it holds an undefined value, and assignments replace the entry |
| Parameter of a query or of a called procedure's precondition, line 1091 | right: the argument decides |
| `self` in every body, lines 253, 269, 348, 435, 473, 692, 858, 875 and 1089 | right: it ranges over existing objects, or the call on an undefined receiver is guarded before |
| Variable of an invariant or of a quantifier over a class, lines 634 and 1241 | right: it ranges over existing objects |
| Iterator and `with` variable, lines 967 and 1364 | right: the elements of the range decide |
| `let` variable, line 1386 | right: always taken as possibly undefined |
| Target of `new`, lines 1162 and 1180 | right: the object exists |

### 2.2 An equality reads the types that built the values

USE's `=` is false when neither value has a type that conforms to the type of the other, even when the contents are equal. The type of a value is the type of the expression that **built** it, not the declared type of the operand. So an empty set built from objects is not equal to an empty set built from integers. TLA+ has one empty set.

Rule: the plugin computes, for each operand of `=`, every type that its value can have. It writes TLA+ equality only when each pair of these types conforms in one direction or the other. Otherwise it refuses with `UNKNOWN_OPERATION`.

| Operand | Types that its value can have |
| --- | --- |
| Literal of a collection, a tuple or a map, `oclEmpty`, `allInstances` | its own type |
| `if` | the types of both branches |
| `let` | the types of its `in` expression |
| `select`, `reject` | the types of the range |
| Anything else: a variable, an attribute, a query, another operation | the declared type, each type under it that some expression of the model has, and the types that `asSet`, `powerset` and `product` can build from those |

- The types that the model builds are known only after every operation and every invariant is read. The model is therefore read twice. The first reading collects the types, the second decides.
- Two operands of basic types or of object types need no check, as before.
- Two known and different kinds still give "both undefined", as before.
- `<>` does not change. USE's `<>` compares contents only, so TLA+ inequality is right for it (`2-different`).
- Below the top level USE compares contents only. `includes`, `excludes`, `count`, `get`, `put`, `union`, `intersection`, `includesAll`, `-`, `asSet`, `flatten`, `product` and literals keep the rule of the earlier change: the static element types must agree at every depth, or the plugin refuses.

These are all the places where the plugin decides "same kind" from a type. Line numbers are those of `read/ExprLowering.java` at `371e77b4`.

| Place | Why it is right, or what changes |
| --- | --- |
| `=`, line 352 | **changes**, by the rule above |
| `<>`, line 352 | right: USE does not read the types (`2-different`) |
| Elements of a literal, line 140 | right: USE compares contents, and two element types that do not agree are refused |
| Operations that compare elements, lines 413 to 417 | right, for the same reason |

### 2.3 Reserved words come from the jar

The pinned `tla2tools.jar` holds the words:

| Words | Class and member |
| --- | --- |
| Configuration file, 22 words | `tlc2.tool.impl.ModelConfig`, public static field `ALL_KEYWORDS` |
| TLA+ keywords with one spelling | `tla2sany.parser.TLAplusParserConstants`, field `tokenImage` |
| TLA+ keywords that share a token, such as `THEOREM` and `LEMMA` | `tla2tex.BuiltInSymbols`, field `builtInHashTable`, after a call of `Initialize()` |
| Judge for one word | `tla2sany.parser.TLAplusParserTokenManager` in the state `SPEC`: the word is reserved when its first token is not `IDENTIFIER` |
| Built-in names | `TRUE`, `FALSE`, `BOOLEAN` and `STRING`, which SANY reads as identifiers and does not let a module define |

TLC reads the names after `INVARIANT` up to the next configuration word. An invariant named `CONSTRAINT` therefore ends the list, and TLC does not check it.

Rule for a name of the model that meets a reserved word. It follows section 2.2 of the earlier spec: a name of the model is never respelled, and a name that no module can declare is refused with its element.

| Element | TLA+ keyword or built-in name | Configuration word |
| --- | --- | --- |
| Invariant | refused with `NAME_RESERVED` | refused with `NAME_RESERVED`: TLC must read this name in the configuration file |
| Constant | refused with `NAME_RESERVED` | kept: the module defines it, and it stays out of the configuration file |
| Class, association, `assume` | refused with `NAME_RESERVED` | kept: the configuration file never holds it |
| Attribute, operation | kept: the module writes `C_LAMBDA`, not `LAMBDA` | kept |
| Label, local, parameter, iterator, tuple part | kept, as today | kept, as today |
| Model | refused with `NAME_RESERVED` for `ASSUMPTION`, `AXIOM`, `COROLLARY`, `LEMMA`, `PROPOSITION` and `THEOREM`, the six words that SANY does not read after `MODULE` | kept |

A model name that TLA+ does not read as one identifier (`WF_a`, `SF_a`, `$b`, `__`, `_1`) is also refused with `NAME_RESERVED`. It stops with `TLC_OUTPUT_UNKNOWN` today.

### 2.4 An init operation that USE refuses stops the run

When USE refuses a statement, it undoes the call. In a step, the spec disables the step. The init operation has no other way to go on, so the run must stop.

Rule: each condition that a step tests before a statement is an assertion in the init operation. The run ends with `EVALUATION_ERROR <init operation>: <what USE refuses>`.

| Statement in the init operation | When USE refuses it | What the plugin says |
| --- | --- | --- |
| `insert (a, b) into B` | the link exists | **new:** `insert of a link that exists into B` |
| `insert (a, b) into B` | `a` or `b` is undefined | **new:** `insert of an undefined object into B` |
| `a.x := v` | `a` is undefined | **new:** `assignment to x of an undefined object`. TLC stopped with `TLC_OUTPUT_UNKNOWN` before |
| `new C` | never in USE. The plugin's pool is full | as today: `the pool of C (objects=1) is full` |
| `assert e` | `e` is false or undefined | as today: `assertion '...' failed` |
| Precondition of the init operation | it does not hold | as today |
| Query with a precondition | it does not hold | as today: `C::q: precondition small failed` |
| `if` with an undefined condition | never: USE takes the `else` branch | the `else` branch, as today |
| Division by zero, assignment of an undefined value | never: the value is undefined | the same, as today |
| `->at(i)` out of range | the plugin has no `->at()` | refused with `UNKNOWN_OPERATION`, as today |
| Multiplicity of an association | never in the call: `check` reports it | the multiplicity invariant fails, as today |

The first insert into an association that no statement has filled needs no test for an existing link, and its text does not change.

### 2.5 Claims

Each claim is a test that runs USE and `tla -check` on one model through the real shell. The judge is USE's `check` after the listed commands. The models and commands are in `hidden/live4.sh` under the name of the case. Every console line and every field below comes from a run of the tried change. `exit_status` is 0 for `pass`, 3 for `partial_pass`, 4 for `refused`, 12 for `invariant_violated` and 14 for `evaluation_error`. "Pass" means no `Error:` line and `"outcome":"pass"`. In the USE column, "OK, FAILED" gives the verdict of each `check` in order.

New class `AssignedParameterTest`, target `//plugins/TlaPlugin:it_AssignedParameterTest`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| P1 | `1-if` | OK, FAILED | `Error: tla: INVARIANT_VIOLATED I after 2 steps` |
| P2 | `1-if-ok` | OK | pass |
| P3 | `1-not` | OK, FAILED | same as P1 |
| P4 | `1-defined` (works today) | OK | pass |
| P5 | `1-unassigned` (works today) | OK, FAILED | same as P1 |

New class `RuntimeTypeTest`, target `//plugins/TlaPlugin:it_RuntimeTypeTest`. "Refused" means `tla: slice removed=C::I(UNKNOWN_OPERATION) omitted=none`, then `Error: tla: PARTIAL_PASS the run did not cover C::I`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| T1 | `2-if`, `2-let`, `2-sequence`, `2-nested`, `2-tuple`, `2-undefined` | FAILED | refused, for each |
| T2 | `2-attribute` | FAILED | refused |
| T3 | `2-as-set`, `2-product` | FAILED | refused, for each |
| T4 | `2-assigned-later` | OK, FAILED | refused |
| T5 | `2-other-operation` | OK, FAILED | the slice line names `C::aim(UNKNOWN_OPERATION)`, then `Error: tla: PARTIAL_PASS the run did not cover C::aim` |
| T6 | `2-same`, `2-empty` (both work today) | OK | pass, for each |
| T7 | `2-different` (works today) | FAILED | `Error: tla: INVARIANT_VIOLATED I after 0 steps` |

New class `ReservedWordTest`, target `//plugins/TlaPlugin:it_ReservedWordTest`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| R1 | the ten `3-inv-` cases | OK, FAILED | `Error: tla: NAME_RESERVED C::CONSTRAINT: C::CONSTRAINT has the reserved name CONSTRAINT is not supported.`, with the name of the case |
| R2 | the three `3-const-` cases | OK, FAILED | `Error: tla: INVARIANT_VIOLATED I after 1 steps`. The constant is defined in the module and absent from the configuration file |
| R3 | `3-attribute`, with attributes `CONSTRAINT`, `LAMBDA` and `IF` | OK | pass |
| R4 | `3-class`, a class `VIEW` (works today) | OK, FAILED | same as R2 |
| R5 | `3-model-THEOREM` | OK, FAILED | `Error: tla: NAME_RESERVED model THEOREM: model THEOREM has the reserved name THEOREM is not supported.` |
| R6 | `3-model-LAMBDA` (works today) | OK, FAILED | same as R2 |
| R7 | every word that the members of section 2.3 give, read from the pinned jar by the test, as the name of an invariant | not run | refused with `NAME_RESERVED`. The test fails when the jar has a word that `Names` lacks, and when it reads fewer than 22 configuration words |
| R8 | every TLA+ keyword of the jar as the name of a model | not run | refused exactly when SANY of the same jar does not parse a module of that name |

R7 and R8 judge by the jar, so a new version of the jar cannot bring back the cause.

New class `RefusedInitTest`, target `//plugins/TlaPlugin:it_RefusedInitTest`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| I1 | `4-twice` | refuses the init call, then FAILED | `Error: tla: EVALUATION_ERROR C::setup: insert of a link that exists into B` |
| I2 | `4-twice-local` | the same | same as I1 |
| I3 | `4-undefined` | the same | `Error: tla: EVALUATION_ERROR C::setup: insert of an undefined object into B` |
| I4 | `4-assign` | the same | `Error: tla: EVALUATION_ERROR C::setup: assignment to x of an undefined object` |
| I5 | `4-two-links` (works today) | OK, FAILED | `Error: tla: INVARIANT_VIOLATED I after 1 steps` |

Three formal judges complete the claims. `fuzz4.py` compares every invariant of a generated model with USE's `check`, before and after one call. `fuzz4_steps.py` compares the states that TLC reaches with the states that USE reaches. `fuzz4_names.py` gives reserved words of the jar to the names of a model and compares the verdicts. Each exits 1 on a silent difference.

`ClaimHarnessTest` passes with no edit, so its gate line does not change: `claims live=72 pending=4 failed=0 surviving-mutants=0`.

### 2.6 Broken variants

Each variant is one edit of the changed code. Each was built and run, and the live cases of the last column fail on it.

| Cause | Variant | Cases that fail |
| --- | --- | --- |
| 1 | a parameter counts as defined when it is declared | `1-if`, `1-if-ok`, `1-not` |
| 2 | an operand has its declared type only | `2-let`, `2-attribute`, `2-product`, `2-assigned-later` |
| 2 | an `if` has its declared type only | `2-if`, `2-sequence`, `2-nested`, `2-tuple`, `2-undefined` |
| 2 | only the types of expressions count, not those that an operation builds | `2-product` |
| 2 | the model is read once | `2-other-operation` |
| 3 | an invariant may have the name of a configuration word | the seven `3-inv-` cases with a configuration word |
| 3 | every constant with a plain value goes into the configuration file | the three `3-const-` cases |
| 3 | one TLA+ keyword is missing from the list | `3-inv-LAMBDA` |
| 3 | one configuration word is missing from the list | `3-inv-_POSSIBLE` |
| 3 | an attribute may not have the name of a keyword | `3-attribute` |
| 3 | the name of the model is not checked | `3-model-THEOREM` |
| 4 | a refused statement disables the init operation and does not stop the run | `4-twice`, `4-twice-local`, `4-undefined`, `4-assign` |
| 4 | the init operation does not test for an existing link | `4-twice`, `4-twice-local` |
| 4 | the init operation does not test the ends of a link | `4-undefined` |
| 4 | the init operation does not test the object of an assignment | `4-assign` |

## 3. Where the change goes

| Root cause at `371e77b4` | File and line |
| --- | --- |
| A frame variable is defined when it is a declared parameter | `core/Emitter.java:351`, `callRecords` |
| `comparable` reads two declared types | `read/Kinds.java:19`, called from `read/ExprLowering.java:352` |
| The keywords are a list of 32 words written by hand. No list holds the configuration words | `core/Names.java:20`, `KEYWORDS` |
| A constant goes into the configuration file by its value only | `core/Emitter.java:502`, `cfg` |
| Attributes and operations are refused for a keyword that the module never writes alone | `core/Names.java:137`, `Registry.add` |
| The name of the model is compared with the standard modules only | `core/CheckPlanner.java:29` and `core/Names.java`, `of` |
| The init operation skips the test of the object of an assignment | `core/Emitter.java:979`, `run` |
| The init operation adds a link with no test | `core/Emitter.java:1007`, `run` |

No port signature, refusal code or self-model element changes.

## 4. Smallest change

1. In `callRecords`, take a parameter as possibly undefined when the body assigns it. The function that lists the assigned locals exists.
2. Make `Kinds` an object that collects the types of the model. Every expression passes through one function when it is read, and that function reports its type. Read the model twice with the same `Kinds`. Compare the possible types of the two operands of `=`.
3. Complete the list of TLA+ keywords, and add the list of configuration words. Refuse an invariant that has a configuration word. Send a constant that has one to the module. Check the name of the model. Stop checking the bare name of attributes and operations against the keywords.
4. Write the tests of a statement in one place for both kinds of operation. In the init operation, wrap them in an assertion.

The change adds no class and no nested class, so `build/baseline/entries/TlaPlugin.jar.txt` keeps its lines. `release_entries_test` confirms it.

## 5. Results on the tried change

- `hidden/live4.sh`: exit 0, `PASS live`, 41 cases. On `371e77b4`: exit 1, `32 of 41 cases differ`. The nine others work today.
- The hidden checks of the two earlier changes, `live.sh` and `live3.sh`, still end with `PASS live`.
- `bazel test --config=ci` on `//plugins/TlaPlugin:unit`, `//plugins/TlaPlugin:gate_test` and `//use-assembly:release_entries_test`: exit 0, 3 of 3 pass.
- `bazel test --config=ci //plugins/TlaPlugin:it`: exit 0, 63 of 63 pass.
- The fifteen broken variants of section 2.6 were built and run. Each fails its cases.

The four targets that section 2.5 names do not exist yet. Their cases ran through `hidden/live4.sh`, except R7 and R8. For R7, seeds 0 to 79 of `fuzz4_names.py` gave each word of the jar to an invariant: 77 reserved words were refused by name, and the 3 other strings that the reader finds in the classes gave USE's verdict. For R8, SANY was run by hand on one module per word.

### The search

No batch below shows a silent mismatch, a false alarm or a state difference. After the first four batches of `fuzz4.py` and `fuzz4_steps.py`, the change gained the check of the model's name and nothing else that affects a verdict. The last batch of each ran on the final change.

`fuzz4.py`, 60 invariants per model. "Init refused" counts the models whose init operation USE refuses. The plugin stops on each of them:

| Seeds | Models | Init refused | Verdicts compared | Not OK in USE | TLC stopped | of these, OK in USE | Refused invariants |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1000 to 1039 | 40 | 13 | 1,599 | 1,145 | 13 | 2 | 474 |
| 1040 to 1079 | 40 | 12 | 1,621 | 1,146 | 14 | 5 | 454 |
| 1080 to 1119 | 40 | 17 | 1,477 | 1,106 | 12 | 4 | 345 |
| 1120 to 1159 | 40 | 11 | 1,634 | 1,164 | 19 | 6 | 453 |
| 1200 to 1239, refusable statements in every init | 40 | 29 | 735 | 508 | 4 | 3 | 153 |
| 2000 to 2039, final change | 40 | 14 | 1,603 | 1,171 | 10 | 3 | 402 |

`fuzz4_steps.py`:

| Seeds | Models compared | States | Ends |
| --- | --- | --- | --- |
| 1000 to 1029 | 29 | 141 | 35 |
| 1030 to 1059 | 29 | 124 | 38 |
| 1060 to 1089 | 29 | 169 | 33 |
| 1090 to 1119 | 27 | 110 | 38 |
| 2000 to 2029, final change | 27 | 124 | 35 |

`fuzz4_names.py`, all on the final change:

| Seeds | Models | Refused by name | Same verdict as USE |
| --- | --- | --- | --- |
| 2000 to 2044 | 45 | 33 | 12 |
| 2045 to 2089 | 45 | 24 | 21 |
| 2090 to 2134 | 45 | 28 | 17 |

A dry batch counts only when the generator can find the cause. Each generator was therefore run on the code before the change:

| Generator | Seeds | Found before the change |
| --- | --- | --- |
| `fuzz4.py` | 1000 to 1039 | 12 silent verdicts, and 11 calls that USE refuses and the spec ends |
| `fuzz4_steps.py` | 400 to 440 | 4 models with other states, all from cause 1. The first versions of this generator found none, because they did not compare the attribute that shows the parameter |
| `fuzz4_names.py` | 0 to 79 | 11 silent invariant names |

Earlier batches of `fuzz4_names.py` found that a model named `THEOREM` stops with a parse error. The rule for model names in section 2.3 comes from there.

The batches of `fuzz4.py` and `fuzz4_steps.py` stopped with an error on these forms that USE accepts:

| Cause | Verdicts | Calls |
| --- | --- | --- |
| `flatten()`, or `collect` with a collection as its body, over an undefined element, or an undefined value in a set of sets | 11 | 8 |
| `sortedBy` with an undefined key or element | 3 | 5 |
| An object of a class with a one-letter name in a set with another value | 5 | 0 |
| `<>` between two basic kinds behind `OclAny` | 3 | 0 |
| `any` with several matches, the plugin's own stop | 1 | 0 |
| A refused query in a statement, where USE warns and goes on | 0 | 2 |
| A call that ends the body of a procedure, refused with `UNKNOWN_STATEMENT` | 0 | 6 |

### Existing tests whose expected output changes

No Java test changes.

Two journeys of the skill `verify-tla-plugin` record another sha256 of the generated module and configuration file: `check-stops-before-tlc` and `self-model-refused`. Both generate the self-model, whose init operation inserts several links into one association. Each insert after the first now has its assertion. Their transcripts and exit statuses stay the same, and so do all outputs of the 34 other journeys. These two are among the six journeys that already need new hashes after the earlier change. The four others need only the hashes of that change.

The scripts `make-broken-jar.sh` of the skills give the same result before and after this change for every variant. The three edits that no longer apply are those that the earlier spec lists.

### What passes today and is refused after

- An equality that involves a variable with a type over `OclAny`, such as `let q : Set(OclAny) = Set{1, 2} in q = Set{1, 2}`. The pass was right on this model. The declared type does not say what `q` holds, and the plugin does not follow a variable to its value. The author can declare `Set(Integer)`, and the model passes.
- An equality between two values of one declared tuple, map or collection type, in a model that also builds values of that type which do not conform to each other. An example is a model that builds both `Tuple{p = null, q = 1}` and `Tuple{p = 1, q = null}` and compares two attributes of that type. The pass was right when the attributes held values of one built type. The spec does not know which one an attribute holds. A tag on every value would tell, and would change every operator and slow every run.
- A model named `_`. The rule is the one of every other name, and it needs no exception.
- A model whose init operation USE refuses. The pass was wrong.
- An invariant with one of the eleven silent names. The pass was wrong, because TLC did not check the invariant.

On seeds 1000 to 1039, the plugin refuses 474 of 1,640 invariants after the change and 419 before. This generator aims at `OclAny` and at null values on purpose. No model of the existing tests is refused.

What stopped before and works after: constants named with a configuration word, and attributes or operations named with a TLA+ keyword, such as `C::IF`.

## 6. Found, not fixed

- An `await` whose condition is undefined is an error in USE and a disabled step in the spec. The run ends with `DEADLOCK` when nothing else can step. This is the documented decision.
- `<>` between two basic kinds behind `OclAny` stops with `TLC_OUTPUT_UNKNOWN` where USE gives true.
- `union` of a set over `OclAny` with itself is refused, although USE gives a value. This is the rule of the earlier change.
- The items of section 6 of the earlier spec stay open: `flatten()` over an undefined element, `sortedBy` with an undefined key, classes with a one-letter name, and a call that ends the body of a procedure.
