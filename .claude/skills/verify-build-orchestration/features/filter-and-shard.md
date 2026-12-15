# --test_filter and shard_count reach the JUnit runner

Bazel passes `--test_filter` to the test as `TESTBRIDGE_TEST_ONLY`, and the runner must run only
the matching cases. When a test is sharded, Bazel sets `TEST_TOTAL_SHARDS` and `TEST_SHARD_INDEX`.
A runner that supports sharding touches `TEST_SHARD_STATUS_FILE`. Otherwise, with
`--incompatible_check_sharding_support` on by default, Bazel fails the sharded test
(https://bazel.build/versions/8.4.2/reference/test-encyclopedia, https://bazel.build/versions/8.4.2/reference/command-line-reference#flag--test_filter,
https://bazel.build/versions/8.4.2/reference/command-line-reference#flag--incompatible_check_sharding_support).

## Sub-features

| Anchor | Fault | Expected | Journey |
| --- | --- | --- | --- |
| <a id="filter-and-shard"></a>`filter-and-shard` | A `build/junit/Runner.java` that selects the class only, as before the fix of issue #210 | With a runner that supports both, `--test_filter=<class>#<method>` runs one of the five cases of `//plugins/TlaPlugin:it_SpecWriterTest`, and `--test_sharding_strategy=forced=2` runs the five cases once across two shards | `scripts/filter-and-shard.sh` |

## How to get to it (user POV)

Run `bazel test --test_filter=org.tzi.use.tla.store.SpecWriterTest#S6_anOutputPathThatIsAFileIsRefusedAsUnwritable //plugins/TlaPlugin:it_SpecWriterTest`, then read `bazel-testlogs/plugins/TlaPlugin/it_SpecWriterTest/test.xml`.

## Driving it with the journey scripts

Run `bash scripts/filter-and-shard.sh`. It counts the `<testcase` elements of each `test.xml`.

## Gotchas

- With the class-only runner, the journey fails with both refusals. The filter is ignored in silence
  and runs all five cases. The forced shards fail, because the runner never touches the status file.
  `//build/junit:runner_test` checks the same two behaviors on a four-case fixture.
- Once the runner is fixed, the planted fault for this journey is the runner without its
  `TESTBRIDGE_TEST_ONLY` handling.
