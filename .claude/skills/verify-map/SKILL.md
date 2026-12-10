---
name: verify-map
description: Check that the OCL type `Map(K, V)` in USE prints, compares, reads and updates every map of a small scope exactly as a Python dict does, by running every literal, `get`, `keys`, `put` and `=` query of that scope, and `s->functions(t)` for every pair of small sets, through the real USE jar in one batch. Use after any change to MapValue, MapType, ExpMapLiteral, StandardOperationsMap, Op_set_functions in StandardOperationsSet, the map rules of OCLBase.gpart, or to how USE prints or compares values.
---

# Verify map

## The property

For every map `m` in scope and every probed key `k` and value `v`, USE answers as a finite function does.

1. Literal. `m` written as a literal prints its pairs with the keys in sorted order, typed `Map(Integer, String)`. The same pairs written in reverse order print the same text. A repeated key keeps its last value.
2. Equality. `m` equals the literal of its pairs in reverse order.
3. Keys. `m->keys()` prints the key set of `m`.
4. Get. `m->get(k)` prints the value of `k`, or `null : OclVoid` when `k` is not a key of `m`.
5. Put. `m->put(k, v)` prints `m` with `k` bound to `v`, added or replaced. This is TLA+'s `(k :> v) @@ m`.
6. Put and equality. `m->put(k, v) = m` is true exactly when the two Python dicts are equal.

For every subset `s` of the keys `{0,1,2}` and every subset `t` of the values `{'a','b','c'}`, empty sets included, the set of all total maps answers as TLA+'s `[s -> t]` does.

7. Functions. `s->functions(t)` prints exactly the maps that Python's `itertools.product` gives, each once, in USE's order, typed `Set(Map(Integer, String))`. With an empty `t` and a non-empty `s`, it prints `Set{} : Set(OclVoid)`.
8. Functions size. `s->functions(t)->size()` prints `|t|^|s|`.

The harm if it breaks: USE prints a wrong map, or a wrong value for a key, as an answer. A missing or partial map in `functions` makes `exists` and `forAll` over `[S -> T]` give a wrong verdict. The TLA+ translator maps a USE map to a TLA+ function and assumes that USE agrees, so a lost key or a wrong value gives a wrong verdict that nobody sees.

No verifier runs on the USE Java code, so the check tests the real jar with generated inputs. It uses no hand model of `eval`. The Python side builds each expected answer from a `dict`.

## Run it

1. Build the jar from the repository root.

	```sh
	./mvnw -q -B -o -pl use-core,use-gui -am package -DskipTests
	```

	If the offline build fails, run it again without `-o`. The jar is `use-gui/target/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-map/map_check.py check
	```

	Use `--jar J` to test another build, and `--keep DIR` to keep `model.use`, `cmds.cmd` and `transcript.txt`. The queries take about one second, plus the JVM start.

It prints one of three results and exits with the matching code.

- `PASS 80 maps from keys 0..3 to {a,b}, keys probed 0..4, and functions(t) for 64 pairs of subsets of keys 0..2 and of {a,b,c}, 2528 queries in one USE run (...)`. Exit 0.
- `FAIL N findings ...`, then one line per finding with its kind (`literal`, `order`, `dup`, `equal`, `keys`, `get`, `put`, `putequal`, `functions`, `fsize`), the query, the printed line and the expected line. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2. Build the jar, or point `--use-home` at a USE 7.5.0 release.
- `USE did not start` or `cannot read the transcript`. Exit 2. The environment is wrong, not USE.

## What is checked

The scope is every map from a non-empty subset of the keys `{0,1,2,3}` to the values `{'a','b'}`: 80 maps. The probed keys are 0 to 4, so key 4 is never in a map. For each map the check sends 30 queries: `literal`, `order`, `dup`, `equal` and `keys` once, `get` for each of the 5 keys, and `put` and `putequal` for each of the 10 pairs of a key and a value. For each of the 64 pairs of a subset of `{0,1,2}` and a subset of `{'a','b','c'}`, the check sends `functions` and `fsize`: 128 queries over 170 maps, the largest result 27 maps. An empty set is written `Set{0}->excluding(0)` or `Set{'a'}->excluding('a')`. One USE run reads all 2528 queries from one command file.

The check compares each answer line with the exact line that Python builds, type included. It does not parse USE's output.

## Read a failure

A FAIL is a real bug when the query is the one you expect and the answer differs. Rerun with `--keep DIR` and read `DIR/transcript.txt` for the first failing query.

- `put` alone: `Op_map_put.eval` adds or replaces the key wrongly. `putequal` usually fails with it.
- `literal`, `order` or `dup`: `ExpMapLiteral.eval` or the order in `MapValue` changed.
- `equal` or `putequal` alone: `MapValue.equals` or `compareTo` changed.
- `get` with `null` expected: a missing key gives a value. With a value expected: `Op_map_get` reads the wrong key.
- The type at the end of a line differs: `MapType` prints its name differently.
- `functions` or `fsize`: `Op_set_functions.eval` enumerates the maps wrongly, or `MapValue.compareTo` orders them differently. Within one result every map has the same keys, so the order is the order of the value tuples in key order.

Do not weaken an expected line to make a finding pass. Report the query and the transcript.

A `cannot read the transcript` result can mean that USE changed the way it echoes a command or prints an error after it. Fix `answers` only after you read the transcript.

## Shown to fail

On a copy of the jar with a changed `Op_map_put.eval`, built outside the checkout (`StandardOperationsMap.java` compiled with `javac` against the jar, its classes put into a copy of the jar with `jar uf`), the check failed.

- `put` drops the old keys: the new map starts from `new HashMap<Value, Value>()` and not from the pairs of the receiver. FAIL, 992 findings, first `put: ?Map{0 |-> 'a'}->put(1, 'a') printed "-> Map{1 |-> 'a'} : Map(Integer, String)", expected "-> Map{0 |-> 'a', 1 |-> 'a'} : Map(Integer, String)"`, exit 1. This is the break of `MapAttrBroken.tla` in the U5 spec.

- `functions` skips its last map: the loop in `Op_set_functions.eval` runs `k < count - 1`. FAIL, 114 findings, first `functions: ?Set{0}->excluding(0)->functions(Set{'a'}->excluding('a')) printed '-> Set{} : Set(OclVoid)', expected '-> Set{Map{}} : Set(Map(Integer, String))'`, exit 1. Every pair with a non-empty result fails both queries (57 pairs). This is the break of `FunSetBroken.tla` in the U6 spec.

The unbroken jar prints PASS and exits 0.

## Not covered

- Key and value types other than `Integer` and `String`. A map of sets is in the `map` journey of `verify-use`, with fixed values.
- The empty map. No literal writes it, and `put` never removes a key.
- Maps of more than 4 keys. `functions` over domains of more than 3 keys or ranges of more than 3 values, and the 65536 limit. The `functions` journey of `verify-use` drives the limit.
- `functions` with a `null` element, a refused argument type, or inside `exists`, `forAll` and `includes`. The `functions` journey drives them.
- An undefined key, value or receiver. The `map` journey drives `Map{1 |-> null}` and an undefined attribute.
- The compile-time refusals of `get` and `put` with wrong argument types, and of `Map{}`. The `map` journey drives them.
- Maps in attributes, operation bodies, invariants, pre- and postconditions. The `map` journey drives an attribute updated by an operation.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsMap.java` | classes `Op_map_get`, `Op_map_keys` and `Op_map_put`: `matches` and `eval` |
| `use-core/src/main/java/org/tzi/use/uml/ocl/value/MapValue.java` | the sorted pairs, `toString`, `equals`, `hashCode` and `compareTo` |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpMapLiteral.java` | `eval`: the pairs in order, the last value of a repeated key |
| `use-core/src/main/java/org/tzi/use/uml/ocl/type/MapType.java` | the printed type name `Map(K, V)` |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsSet.java` | class `Op_set_functions`: `matches`, `eval`, `MAX_FUNCTIONS`, and its registration |

Sync commit: `570e41c4e20757b96dfe0a21445f4a88415964af`. That commit adds `Op_set_functions`. The `functions` scope was added and run at it.

To see whether the covered code changed since then, run this command.

```sh
git diff 570e41c4e20757b96dfe0a21445f4a88415964af -- use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsMap.java use-core/src/main/java/org/tzi/use/uml/ocl/value/MapValue.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpMapLiteral.java use-core/src/main/java/org/tzi/use/uml/ocl/type/MapType.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsSet.java
```

When it shows a change, read the change and confirm that the conditions above still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. If the change gives a map another meaning, such as an empty literal, a `remove` operation or a `get` with a default, extend the scope and the expected lines before you run the check again.
