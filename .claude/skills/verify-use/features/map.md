# Map type

A user declares an attribute or a variable of type `Map(K, V)`, writes a literal `Map{k1 |-> v1, ..., kn |-> vn}`, and calls `m->get(k)`, `m->keys()` and `m->put(k, v)`. A map is a TLA+ finite function. `get` is `m[k]`, `keys` is `DOMAIN m`, and `put` is `(k :> v) @@ m`. A missing key gives an undefined value, never a made-up one. A call with arguments of the wrong type is refused at compile time. USE never reports a wrong map as a success.

## Sub-features

- `map-literal` prints a map with its keys in sorted order, typed `Map(K, V)`. With a repeated key, the last value wins.
- `map-put` returns a new map. A new key is added, and an existing key gets the new value.
- `map-get` gives the value of a key in the map, and `null : OclVoid` for a key that is not in the map.
- `map-keys` gives the keys as a `Set(K)`.
- `map-equal` compares the pairs, whatever the order of the literal.
- `map-undefined` makes a literal with an undefined value undefined.
- `map-refused` refuses `get` and `put` with arguments of the wrong type, the empty literal `Map{}`, and a value of another map type in an assignment.
- `map-attribute` holds a map in an attribute that an operation updates with `put`.
- `map-others` leaves `Set{...}` and `Tuple{...}` literals unchanged.

## How to get to it (user POV)

- Type `?Map{1 |-> 'a'}->put(2, 'b')` at the USE shell.
- Declare an attribute `pc : Map(Integer, String)` in a class, and assign it in a SOIL statement or an operation body.
- Write `m->get(k)` or `m->keys()` in an invariant, a pre- or postcondition, or a SOIL statement.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`. The jar must be built from a checkout that has `MapValue` and `StandardOperationsMap`.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/map <evidence>/map` must print `PASS`.
- **Literal.** `?Map{2 |-> 'b', 1 |-> 'a'}` gives `-> Map{1 |-> 'a', 2 |-> 'b'} : Map(Integer, String)`. `?Map{1 |-> 'a', 1 |-> 'b'}` gives `-> Map{1 |-> 'b'} : Map(Integer, String)`.
- **Put.** `?Map{1 |-> 'a'}->put(2, 'b')` gives `-> Map{1 |-> 'a', 2 |-> 'b'} : Map(Integer, String)`. `?Map{1 |-> 'a'}->put(1, 'z')` gives `-> Map{1 |-> 'z'} : Map(Integer, String)`.
- **Get and keys.** `?Map{1 |-> 'a'}->get(1)` gives `-> 'a' : String`. `->get(3)` gives `-> null : OclVoid`. `?Map{1 |-> 'a', 2 |-> 'b'}->keys()` gives `-> Set{1,2} : Set(Integer)`. A map of sets works. `?Map{'b' |-> Set{2}, 'a' |-> Set{1}}->get('a')->includes(1)` gives `true`.
- **Equality.** `Map{1 |-> 'a', 2 |-> 'b'} = Map{2 |-> 'b', 1 |-> 'a'}` gives `true`. `Map{1 |-> 'a'} = Map{1 |-> 'b'}` gives `false`.
- **Undefined.** `?Map{1 |-> null}` gives `-> null : OclVoid`.
- **Refusal.** `?Map{1 |-> 'a'}->get('x')` prints ``<input>:1:16: Undefined operation `Map(Integer, String).get(String)'.`` The `put(1, 2)` form prints the same text for `put(Integer, Integer)`. `?Map{}` prints `<input>:line 1:4 no viable alternative at input '}'`.
- **Attribute.** After `!create s : Sys`, `?s.pc` gives `-> null : OclVoid`. After `!s.pc := Map{1 |-> 'a'}`, `!s.step(2, 'b')` and `!s.step(1, 'z')`, `?s.pc` gives `-> Map{1 |-> 'z', 2 |-> 'b'} : Map(Integer, String)`. `!s.pc := Map{'x' |-> 'a'}` prints ``<input>:1:0: Type mismatch in assignment expression. Expected type `Map(Integer, String)', found `Map(String, String)'.`` Then `?s.pc` still gives the old value.
- **Proof.** The run prints `PASS` and `verdict` holds `PASS`.

For the promise over every map of a small scope, run `verify-map`.

## Gotchas

- A refused query is not an exit status. USE exits `0`. Read the error line and a `?` query after it.
- `get` on a missing key prints `null : OclVoid`, not `null : String`. USE's undefined value has no type.
- No empty literal exists. `Map{}` is a syntax error, and an attribute of type `Map` starts undefined, not empty.
- `Map` is still an identifier. A model class named `Map` keeps working, as ShellIT `t086` and `t101` show. The journey does not drive one.
- TLC prints a function whose domain is `1..n` as a sequence, `<<"a">>` for `1 :> "a"`. Parse both forms before you compare USE output with TLC output.
