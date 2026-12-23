# Check a USE model in your CI

Your CI job checks each USE model with TLC, the model checker of TLA+. The job is green only when TLC explored every state that it can reach and found no error. A model that the plugin cannot check completely makes the job red, unless a file in your repository names each element that is left out.

A test runs every command and command table of this guide, except the commands that download files or copy the example.

## Know the limits first

The plugin translates a growing part of USE's language, and it refuses most existing models today.

- With the smallest possible settings, it refused 43 of 44 models and gave the last one a partial pass. No model passed ([corpus.tsv](../../../docs/proof-chain/metrics/corpus.tsv)). The set is the USE examples that have operations, plus the plugin's own model.
- Of six complete models with a TLA+ reference, none reached the verdict of its reference ([plan, unit U18b](../../../p2p/tla-plugin/plan.md#u18b-the-constructs-of-the-first-target-model)).

Models that depend on real numbers, enumerations, generalization or postconditions are typical refusals. For the full list, read [the allow-list of model elements](../../../p2p/tla-plugin/shape.md#the-allow-list-of-model-elements) and [the category table](../../../p2p/tla-plugin/shape.md#the-category-table).

The plugin also has known defects. Some of them are false passes, where the check passes although USE rejects a state of the model. Read the [open false passes](https://github.com/kapp667/use4llm/issues?q=is%3Aissue+is%3Aopen+in%3Atitle+%22False+pass%22) before you rely on a green job, and the [other open issues](https://github.com/kapp667/use4llm/issues) when a verdict surprises you.

## Install the tools

You need Linux on x86-64, Java 21, `jq`, `git`, `curl` and `unzip`. No published release holds the plugin yet, so `get-tools.sh` builds USE from a pinned commit with Bazel. Bazel's sandbox needs user namespaces. If your machine forbids them, run the scripts in the container that the workflow names, with `--privileged`.

Copy the example into the root of your repository. The copy replaces an existing `.gitignore`. If you have one, add the lines `tools/` and `out/` to it instead.

<!-- not run by the test: it downloads the example -->
```sh
git clone --depth 1 --branch TLA+ https://github.com/kapp667/use4llm.git /tmp/use4llm
cp -R /tmp/use4llm/plugins/docs/tla-plugin-in-ci/example/. .
```

Then get USE and TLC. The build takes about two minutes on four cores. A second run does nothing.

<!-- not run by the test: it downloads the sources and builds USE -->
```sh
./get-tools.sh
```

## Check a model

Run `check-model.sh` on a model:

```sh
./check-model.sh models/booking.use
```

It prints the verdict file, then one line:

```text
PASS: models/booking.use: 5 distinct states
```

The four example models show the outcomes that you meet first:

| Command | Exit status | Outcome | Why |
| --- | --- | --- | --- |
| `./check-model.sh models/booking.use` | 0 | `pass` | TLC checked every element in every reachable state |
| `./check-model.sh models/booking-faulty.use` | 12 | `invariant_violated` | A wrong precondition sells one seat too many |
| `./check-model.sh models/booking-price.use` | 3 | `partial_pass` | Three elements depend on a real number and were left out |
| `./check-model.sh models/booking-price.use models/booking-price.expect` | 0 | `pass` | The expect file names those three elements |
| `./check-model.sh models/account.use` | 4 | `refused` | A property reads an attribute that was left out |

TLC stops after 300 seconds. To change the limit, set `TIME_LIMIT` to a number of seconds.

The script wraps this USE command. The path of the TLC jar must be absolute:

```sh
printf 'tla -check -tlc "%s" -timeout 300 out/raw\n' "$PWD/tools/tla2tools.jar" > out/raw.txt
tools/use-7.5.0/bin/use -nogui -nr -q models/booking.use out/raw.txt
jq -r .outcome out/raw/tla-verdict.json
```

```text
pass
```

## Add settings to your model

`@tla` settings tell the plugin what to run. TLC then checks every invariant of the model in every state that these steps reach.

| Setting | Put it before | Effect |
| --- | --- | --- |
| `@tla(objects="1")` | a class | At most one object of the class exists. Use any number from 1 |
| `@tla(step="new")` | a class | Creating an object is a step |
| `@tla(step="call")` | an operation with no result | Calling the operation is a step, when its preconditions hold |
| `@tla(property="eventually")` | a Boolean query | The query becomes true in every run |

Write two settings of one element together, as in `@tla(objects="1", step="new")`. [SettingsTable.java](../../TlaPlugin/src/main/java/org/tzi/use/tla/read/SettingsTable.java) defines every other setting.

An element without its setting stays out of the check, and the verdict says so:

- An operation with no result and no `step` is `omitted` with the reason `not_run`, so the outcome is `partial_pass` at best.
- A class with no `objects` is `removed` with the code `UNKNOWN_MODEL_ELEMENT`, and so is everything that reads it.

A pass covers only the number of objects and the constant values that you gave. It says nothing about larger ones.

If the model has constants, give their values in `CONSTANTS`:

```sh
cat > models/venue.use <<'END'
model Venue

constants
	capacity : Integer

@tla(objects="1", step="new")
class Room
attributes
	guests : Integer init: 0
operations
	@tla(step="call")
	enter()
	begin
		self.guests := self.guests + 1
	end
	pre roomLeft: self.guests < capacity
end

constraints
context Room inv NotOverfull: self.guests <= capacity
END
CONSTANTS='capacity = 3' ./check-model.sh models/venue.use
```

```text
PASS: models/venue.use: 5 distinct states
```

## Set up the job

The example's `.github/workflows/check-models.yml` checks `booking.use` and `booking-price.use` on each push and pull request.

1. Replace the two example steps with one step per model of yours. The job does not check a model that has no step.
2. Keep `if: ${{ !cancelled() }}` on each step. Every model is then checked after one fails, and the job stays red.
3. Keep `timeout-minutes` above the sum of the time limits plus the build.
4. Make `check-models` a required status check of your branch, so that a red job blocks the merge.
5. Delete the example models.

Each run keeps `out/` as the artifact `check-models`, also when a check fails.

### Keep the job red by default

If you write your own script, keep the three conditions that `check-model.sh` requires for exit status 0:

- **USE runs with `-q` and exits 0.** Without `-q`, USE exits 0 after a violation and after a refusal.
- **The output folder is new.** A command file with no `tla` line exits 0 and leaves an older verdict file in place.
- **The verdict file has `schema` 1, `exit_status` 0 and `outcome` `pass`.** USE also exits 0 for `generated`, where TLC never ran.

## Act on the outcome

`check-model.sh` exits with USE's status, or with 1 when USE exits 0 without a pass. Only `pass` turns the job green.

| Outcome | Exit status | Meaning | What to do |
| --- | --- | --- | --- |
| `pass` | 0 | TLC found no error, and it checked every element that the expect file does not name | Nothing |
| `generated` | 0 | `tla` ran without `-check`, so TLC did not run | Add `-check` |
| `internal_error` | 2 | The plugin failed | [Report it](#report-an-internal-error) |
| `partial_pass` | 3 | TLC found no error, but part of the model was not checked | [Cover or accept the rest](#resolve-a-partial-pass) |
| `generated_partial` | 3 | As `generated`, and part of the model was left out | Add `-check` |
| `refused` | 4 | The plugin gives no verdict on the model | [Read the refusal](#resolve-a-refusal) |
| `timeout` | 5 | TLC reached the time limit | [Make the model smaller](#resolve-a-timeout) |
| `assumption_false` | 10 | The constant values make an `assume` of the model false | Change the values |
| `deadlock` | 11 | A state has no next step | [Read the counterexample](#read-a-counterexample) |
| `invariant_violated` | 12 | A reachable state breaks an invariant | [Read the counterexample](#read-a-counterexample) |
| `property_violated` | 13 | A run breaks a temporal property | [Read the counterexample](#read-a-counterexample) |
| `evaluation_error` | 14 | TLC could not evaluate an expression | Read `message` |

Three cases do not fit the table:

- Exit status 1 means that a file is missing or that USE cannot parse the model. It has no outcome and no verdict file.
- Exit status 4 with no verdict file means that USE did not accept the `tla` line. Check `TIME_LIMIT` and `out/<model name>/commands.txt`.
- Exit status 2 with another outcome means that USE itself logged an error, such as a constant with no value.

### Read the verdict file

The verdict is in `out/<model name>/tla-verdict.json`. A partial pass shows most of its fields:

```sh
./check-model.sh models/booking-price.use
# exit status 3
```

```sh
jq . out/booking-price/tla-verdict.json
```

```json
{
	"schema": 1,
	"model": "Booking",
	"outcome": "partial_pass",
	"exit_status": 3,
	"distinct_states": 5,
	"initial_states": 1,
	"actions": ["Show_new", "Show_book", "Show_cancel"],
	"slice": [
		{"kind": "class", "element": "Show", "status": "translated"},
		{"kind": "attribute", "element": "Show::seats", "status": "translated"},
		{"kind": "attribute", "element": "Show::sold", "status": "translated"},
		{"kind": "attribute", "element": "Show::price", "status": "removed", "code": "REAL_TYPE"},
		{"kind": "operation", "element": "Show::book", "status": "translated"},
		{"kind": "operation", "element": "Show::cancel", "status": "translated"},
		{"kind": "operation", "element": "Show::reprice", "status": "removed", "code": "UNKNOWN_OPERATION"},
		{"kind": "invariant", "element": "Show::NotOversold", "status": "translated"},
		{"kind": "invariant", "element": "Show::NotNegative", "status": "translated"},
		{"kind": "invariant", "element": "Show::PricePositive", "status": "removed", "code": "UNKNOWN_OPERATION"}
	],
	"never_enabled": []
}
```

- `slice` gives every element of the model one status. Only a `translated` element was checked.
- `never_enabled` names the steps that never ran, for example because a precondition is always false.
- `violated` and `steps` name what a violation broke and count the steps that lead to it.
- `refusals` gives the `code`, `site` and `message` of each refusal.

[Outcomes and the verdict file](../../../p2p/tla-plugin/shape.md#outcomes-and-the-verdict-file) defines every field.

### Read a counterexample

The verdict file names the broken invariant, but it does not hold the states. After a violation, the TLA+ files stay in the output folder. Run TLC on them to print the states:

```sh
./check-model.sh models/booking-faulty.use
# exit status 12
```

```sh
(cd out/booking-faulty && java -cp ../../tools/tla2tools.jar tlc2.TLC -noGenerateSpecTE -config Booking.cfg Booking.tla)
# exit status 12
```

The output contains these lines, among others:

```text
Error: Invariant NotOversold is violated.
State 1: <Initial predicate>
/\ Show_sold = (Show_1 :> Undef)
/\ Show_sold = (Show_1 :> 3)
/\ Show_sold = (Show_1 :> 4)
```

Each state names the step that led to it, such as `Show_book` for `Show::book`. `Show_sold` is the attribute `sold`, and it maps each object to its value. `Undef` means that the object does not exist yet or that the attribute has no value. In the last state, the show has sold 4 of its 3 seats.

The two files have the name of the USE model, here `Booking`. To debug a failed job, download its artifact and run the same `java` command in the folder of the model, with the path of your `tla2tools.jar`.

### Resolve a partial pass

The `FAIL` line names each element that was not checked. For each one, choose a fix or accept the gap.

- **Fix the model.** Add the missing setting, or replace the construct that `code` names. For example, store an amount in cents as an `Integer`.
- **Accept the gap.** Write one element per line in an expect file, spelled as in the verdict file, and pass the file as the second argument.

An expect file turns the job green. The job then says nothing about the named elements, and the fault may be in one of them. The `PASS` line and the verdict file keep listing them:

```sh
./check-model.sh models/booking-price.use models/booking-price.expect
```

```text
PASS: models/booking-price.use: 5 distinct states, not checked: Show::price, Show::reprice, Show::PricePositive
```

The job turns red again when an element outside the file is left out. When `expected_translated` lists an element, delete its line from the file. Otherwise the job stays green if that element is left out again.

### Resolve a refusal

Read `refusals` in the verdict file. Change the element that `site` names, or its setting. For example, `account.use` gets the code `SETTING_READS_REMOVED`, because its property reads a `Real` attribute. With an `Integer` balance, the plugin checks the property.

An expect file never accepts a refusal. If you cannot change the model, take its step out of the workflow. The model then has no check.

`ONLY_INITIAL_STATES` means that no step ever ran. Check that a class has `step="new"` and that the preconditions can hold.

### Resolve a timeout

The number of reachable states is too large or has no bound. TLC's result so far is not a verdict.

1. Check that preconditions bound every attribute that a step increases.
2. Lower the number of objects and the constant values.
3. Raise `TIME_LIMIT`, and `timeout-minutes` with it.

### Report an internal error

An internal error is a defect of the plugin and says nothing about your model. Open an [issue](https://github.com/kapp667/use4llm/issues) with the model and the `message` field of the verdict file.

## Move a pinned version

| Version | Pinned in | How to move it |
| --- | --- | --- |
| USE and the plugin | `USE4LLM_COMMIT` in `get-tools.sh` | Set the full hash of a commit of the branch `TLA+` |
| TLC | `TLC_URL` and `TLC_SHA256` in `get-tools.sh` | Move it only with a commit whose plugin accepts the new jar. The plugin refuses any other jar with `TLC_JAR_MISMATCH` |
| Bazelisk | `BAZELISK_URL` and `BAZELISK_SHA256` in `get-tools.sh` | Set both. The use4llm commit chooses the Bazel version |
| Java | `openjdk-21-jdk-headless` in the workflow | Keep 21, the version that USE is built for |
| Container | The digest of `image` in the workflow | Set the digest of a newer `ubuntu:24.04` |
| Actions | The `uses` lines of the workflow | Set the tag of a newer release |

After you change `get-tools.sh`, run it again. It rebuilds USE when the commit changed, and the workflow's cache key follows the file.
