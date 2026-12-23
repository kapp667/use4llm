# Target models of the TLA+ plugin

Six complete systems, each written as a USE model and as a TLA+ reference. The bench `targets.py` runs `tla -check` on each USE model and says which verdicts of the reference the plugin reaches. `targets.tsv` holds the current answer.

## The models

| Model | System | Reference | Fault in `faulty.use` |
| --- | --- | --- | --- |
| [`twophase`](models/twophase/requirements.md) | A transaction manager and three resource managers commit or abort | Public, `TwoPhase.tla` | The manager never gives up |
| [`allocator`](models/allocator/requirements.md) | Three clients share two resources through a waiting list | Public, `SchedulingAllocator.tla` | A grant ignores the clients that are earlier on the list |
| [`disruptor`](models/disruptor/requirements.md) | A producer and three consumers share a ring buffer | Public, `Disruptor_SPMC.tla` | A consumer advances its cursor when it begins a read |
| [`elevator`](models/elevator/requirements.md) | Two elevators serve two persons on two floors | Public, `Elevator.tla` | The doors close before a person has left |
| [`approval`](models/approval/requirements.md) | Expense requests climb a hierarchy of managers | Written for this set | The requester may decide on the request |
| [`order`](models/order/requirements.md) | Customers fill, place, pay, and cancel orders | Written for this set | A cancelled paid order does not give the stock back |

The public references come from `tlaplus/Examples` at one commit. This repository does not hold copies of them. Each `references/<model>/reference/SOURCE` gives the commit, the license, and the sha256 of each file. [The reference page](references/README.md) gives the state counts, the features that each system covers, and what the set leaves out.

## Files

- `models/<model>/` holds the requirements, the USE model, `faulty.use`, the start state `start.cmd`, and the scenarios. `notes.md` lists what the USE model does not state directly.
- `references/<model>/` holds the reference or its `SOURCE`, the patch that makes the faulty version, and TLC's results in `expected.tsv`.
- `targets.toml` maps each action of a reference to the USE operation and the processes that call it. It also bounds the classes whose objects the run creates.
- `targets.tsv` is the table that `targets.py` writes.

## Run the checks

CI runs the four `bazel test` targets on every pull request that changes their inputs.

- `bazel test //docs:target_scenarios_test` runs the 25 scenarios in the USE shell and compares the answers, the errors, and the invariant verdicts with the `.expected` files.
- `bazel test //docs:target_table_test` runs the bench and compares its result with `targets.tsv`.
- `bazel test //docs:target_bench_test` gives the bench wrong runs and checks that it reports each one.
- `bazel test //docs:target_expected_test` derives the counts of `expected.tsv` again from the text of each `requirements.md`.
- `python3 models/make-faulty.py` writes each `faulty.use` again. Run it after you change a model.
- `references/run-reference.sh` runs TLC on the references and compares the results with `expected.tsv`. It needs a clone of `tlaplus/Examples`, so you run it by hand. See [the reference page](references/README.md).

When a change of the plugin moves a verdict, write the table again and commit it with the change:

	bazel run //docs:target_table_test -- --write

The command refuses to write the table when a run contradicts its reference.

## What the bench adds to a model

A run adds only what a user of the plugin must add: a bound on the objects of each class, `invariants="every-state"`, and an `init` operation that repeats `start.cmd`. The files in `models/` stay as they are.

## What counts as a verdict

- **A run must explore.** A run that finds only its initial states gives no verdict, whatever its outcome says.
- **A property holds** when the run finds exactly the distinct states of the reference and the plugin translated every invariant and postcondition with the name of the property.
- **A property is violated** when the plugin names it. TLC stops at the first violation, so such a run gives a verdict to one property only and its states are not compared.
- **A called operation counts** when the plugin translated it and the processes that call it, and `never_enabled` does not name it.
- **A model has its full verdict** when the correct version passes with every operation and property of the reference, and the faulty version violates a property that the reference also violates.

A run that claims something the reference or the run itself denies is a contradiction. The bench then fails even when the table is equal. Examples are a pass with another state count, a pass that also reports a refusal or a violation, an exit status that does not belong to the outcome, and a violation of a property that holds.

## Limits

- The bench trusts `never_enabled`. While the plugin counts a process as one action, a called operation that never runs inside a process that does run is counted as reached.
- The USE models do not state the seven temporal properties of the references, because USE has no temporal operator. These properties have no verdict until a run adds a query for each one. Every model but `twophase` has at least one of them, so today only `twophase` can reach its full verdict.
- `NoDeadlock` is violated in both versions of `disruptor`. One run stops there, so `disruptor` cannot reach its full verdict before the bench runs its properties one at a time.
- `elevator` has 64 initial states, and `start.cmd` gives one of them.
