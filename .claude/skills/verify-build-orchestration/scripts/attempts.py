"""Prints one line per test attempt from the Build Event Protocol files that CI keeps as the artifact test-attempts.

Usage: python3 -I attempts.py <attempts-*.json>...
Fetch the files of a run with: gh api repos/kapp667/use4llm/actions/runs/<run id>/artifacts, then the archive_download_url
of the artifact test-attempts. Columns, tab-separated: run (GitHub run id and attempt), runner, label, shard, attempt,
status, seconds, start, strategy. A result that came from a cache has the strategy "cached". The fields are those of
TestResult in https://github.com/bazelbuild/bazel/blob/8.4.2/src/main/java/com/google/devtools/build/lib/buildeventstream/proto/build_event_stream.proto.
"""
import json
import sys


def rows(path):
    meta, out = {}, []
    with open(path, encoding="utf-8") as f:
        for line in f:
            event = json.loads(line)
            if "buildMetadata" in event["id"]:
                meta = event["buildMetadata"].get("metadata", {})
            elif "testResult" in event["id"]:
                i, r = event["id"]["testResult"], event["testResult"]
                strategy = "cached" if r.get("cachedLocally") else r.get("executionInfo", {}).get("strategy", "")
                out.append([i["label"], str(i.get("shard", 1)), str(i.get("attempt", 1)), r.get("status", ""),
                            f"{int(r.get('testAttemptDurationMillis', 0)) / 1000:.1f}", r.get("testAttemptStart", ""),
                            strategy])
    return [[meta.get("RUN", ""), meta.get("RUNNER", "")] + row for row in out]


def main(paths):
    print("\t".join(["run", "runner", "label", "shard", "attempt", "status", "seconds", "start", "strategy"]))
    for path in paths:
        for row in rows(path):
            print("\t".join(row))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
