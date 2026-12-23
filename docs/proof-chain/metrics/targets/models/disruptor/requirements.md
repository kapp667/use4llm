# Ring buffer between a producer and its consumers

One producer thread hands events to several consumer threads through a small ring buffer that they all share. Every consumer reads every event. The threads use no lock. Each one keeps a cursor, and a thread waits until the cursors of the others show that the next slot is free for it. No thread may write a slot while another thread uses it.

## Entities, relations, and sizes

All objects exist from the start. No object is created or destroyed.

- **Producer**, 1 thread. It keeps the publication cursor, which is the number of the last published event.
- **Consumer**, 3 threads. Each keeps its own read cursor, and the list of the values that it has read, in the order of reading.
- **Slot**, 4 objects, numbered 0 to 3. A slot holds a value or is empty. It also has the set of threads that are writing it now and the set of threads that are reading it now.

Events are numbered 0, 1, 2, and so on. Event n lives in the slot whose number is n modulo 4, and its value is the number n.

A run is bounded. The producer publishes at most 10 events, numbered 0 to 9. It can start to write event 10, but it can never publish it.

## What an observer sees

- For each thread, which of its two steps is next.
- The publication cursor.
- The read cursor of each consumer.
- The value of each slot.
- The set of threads that are writing each slot, and the set of threads that are reading it.
- The list of values that each consumer has read.

## Initial state

There is one initial state. Every slot is empty, and no thread is writing or reading it. The publication cursor and every read cursor are -1, which means "no event yet". Every list of read values is empty. Every thread is at its first step.

## The program of each thread

Each thread repeats its two steps for ever. It takes step 1, then step 2, then step 1 again.

### Producer

Here n is the publication cursor plus 1.

| Step | Permitted when | Reads | Writes |
| --- | --- | --- | --- |
| 1. `BeginWrite` | The producer is at step 1. The read cursor of every consumer is at least n minus 4. | The publication cursor and every read cursor. | The producer joins the writers of the slot of event n. The value of that slot becomes n. The producer moves to step 2. |
| 2. `Publish` | The producer is at step 2. n is at most 9. | The publication cursor. | The producer leaves the writers of the slot of event n. The publication cursor becomes n. The producer moves to step 1. |

### Consumer

Here m is the read cursor of this consumer plus 1.

| Step | Permitted when | Reads | Writes |
| --- | --- | --- | --- |
| 1. `BeginRead` | The consumer is at step 1. The publication cursor is at least m. | Its read cursor, the publication cursor, and the value of the slot of event m. | The consumer joins the readers of that slot, appends the value to its list, and moves to step 2. |
| 2. `EndRead` | The consumer is at step 2. | Its read cursor. | The consumer leaves the readers of the slot of event m. Its read cursor becomes m. It moves to step 1. |

## Concurrency and fairness

The four threads run on their own, and their steps interleave in every order.

For each consumer, each of its two steps is weakly fair. If the step stays permitted without interruption, the consumer takes it in the end. The producer has no fairness assumption, so it can stop at any moment.

## Steps, states, and counts

- One step of one thread is one atomic step. All its effects happen at once. Two steps never happen at the same time.
- A state is the list of facts under "What an observer sees". Two states with the same facts are one state. A model must keep no other information, such as a counter of steps.
- The count of a step is a sum over all reachable states. Each state adds the number of threads that are permitted to take the step.
- A state is blocked when no thread is permitted to take a step. The property `NoDeadlock` says that no reachable state is blocked.

## Properties to check

- `NoDataRaces`. In every state, no slot has a reader and a writer at the same time, and no slot has two writers.
- `TypeOk`. Every fact has a value of its kind.
- `Liveliness`. For each consumer and each event number i from 0 to 9, a moment comes after which this stays true for ever: if event i has been published, the value at position i of the consumer's list, counted from 0, is i.
- `NoDeadlock`. It is violated in the correct version. When the producer has published 10 events and is writing event 10, and every consumer has read event 9, no thread can take a step. This end is expected, because the run is bounded.

## Faulty version

A consumer advances its read cursor too early, when it begins a read and not when it ends it. `BeginRead` also sets the read cursor to m. `EndRead` leaves the readers of the slot of the event that the read cursor names, and does not change the cursor. The producer can then take a slot that a consumer is still reading. `NoDataRaces` is violated. `TypeOk` and `Liveliness` still hold.
