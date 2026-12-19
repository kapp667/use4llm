"""Checks the gate level of every test of the tree (U6 spec A21, A22).

Usage: `bazel run --config=ci //ci:gate_levels -- TESTS.json`, where the dump is
`bazel query --config=ci 'tests(//...)' --output=streamed_jsonproto`. A test cannot enumerate `//...` and `genquery`
refuses wildcard patterns, so the dump comes from outside, as the aquery dump of //build:ep_aquery does.

Each test carries exactly one `gate-*` tag and no `manual` tag. A `gate-<level>` tag other than `gate-pr` needs a
`[[gate]]` row of build/model.toml whose carrier is the test, and every live `[[gate]]` row of a level other than `pr`
names a decision that is a row of prototypes/use-to-tla/tla-protocol-log.tsv. A module with `sources.it` has an
`//<module>:it` target. Exit 0 when every check passes, exit 1 with one line per problem otherwise.
"""
import json
import os
import sys
import tomllib


def workspace():
    root = os.environ.get("BUILD_WORKSPACE_DIRECTORY")
    if not root:
        print("gate_levels: run me with bazel run", file=sys.stderr)
        sys.exit(2)
    return root


def tests_of(dump):
    out = {}
    with open(dump, encoding="utf-8") as f:
        for line in f:
            if not line.strip():
                continue
            msg = json.loads(line)
            if msg.get("type") != "RULE":
                continue
            rule = msg["rule"]
            tags = []
            for a in rule.get("attribute", []):
                if a["name"] == "tags":
                    tags = a.get("stringListValue", [])
            out[rule["name"]] = tags
    return out


def main(argv):
    if len(argv) != 2:
        print("usage: gate_levels TESTS.json", file=sys.stderr)
        return 2
    root = workspace()
    with open(os.path.join(root, "build", "model.toml"), "rb") as f:
        model = tomllib.load(f)
    with open(os.path.join(root, "prototypes", "use-to-tla", "tla-protocol-log.tsv"), encoding="utf-8") as f:
        log_ts = {line.split("\t", 1)[0] for line in f}
    tests = tests_of(argv[1])
    problems = []
    if not tests:
        problems.append("gate_levels: the dump holds no test")
    rows = {g["carrier"]: g for g in model.get("gate", []) if not g.get("retired")}
    for label, tags in sorted(tests.items()):
        gates = [t for t in tags if t.startswith("gate-")]
        if len(gates) != 1:
            problems.append(f"{label}: expected exactly one gate-* tag, found {len(gates)}")
        if "manual" in tags:
            problems.append(f"{label}: tagged manual")
        if len(gates) == 1 and gates[0] != "gate-pr" and label not in rows:
            problems.append(f"{label}: tagged {gates[0]} but no [[gate]] row names it as its carrier")
    for g in rows.values():
        if g["level"] != "pr" and g["decision"] not in log_ts:
            problems.append(f"gate[{g['name']}]: decision {g['decision']} is not a row of tla-protocol-log.tsv")
    for m in model.get("module", []):
        # `tests(//...)` expands the test_suite //<module>:it into its tests, which are named it_<Class>.
        has_it = f"//{m['path']}:it" in tests or any(t.startswith(f"//{m['path']}:it_") for t in tests)
        if m.get("sources", {}).get("it") and not has_it:
            problems.append(f"{m['path']}: sources.it but no //{m['path']}:it target")
    for p in problems:
        print(p)
    print(f"gate_levels: {len(tests)} tests, {len(problems)} problems")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
