"""U6 lot A, A22 to A24: `//ci:gate_levels` on fixture dumps of `bazel query 'tests(//...)' --output=streamed_jsonproto`.

The binary takes the dump as its one argument and reads `build/model.toml` and
`prototypes/use-to-tla/tla-protocol-log.tsv` of the checkout named by BUILD_WORKSPACE_DIRECTORY, as `bazel run` sets it.
The target passes the binary's path in $GATE_LEVELS. Without it the test runs `gate_levels.py` beside this file.
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
LOG_TS = "2026-12-11T18:10:00Z"
MODEL = """
[[module]]
path = "alpha"
coords = "org.example:alpha"
sources = { "main" = ["src/main/java/**/*.java"], "test" = [], "it" = ["src/it/java/**/*IT.java"], "resources" = [] }

[[module]]
path = "beta"
coords = "org.example:beta"
sources = { "main" = ["src/main/java/**/*.java"], "test" = [], "it" = [], "resources" = [] }
"""
GATE_FULL_ROW = f"""
[[gate]]
name = "chunks"
carrier = "//prototypes/use-to-tla/ci:chunk_0"
level = "full"
decision = "{LOG_TS}"
"""


def binary():
    env = os.environ.get("GATE_LEVELS")
    if env:
        return [env if os.path.isabs(env) else os.path.join(os.environ.get("TEST_SRCDIR", "."), "_main", env)]
    return [sys.executable, os.path.join(HERE, "gate_levels.py")]


def rule(label, tags, rule_class="py_test"):
    """One streamed_jsonproto message, with the attributes the dump carries for a test."""
    return {"type": "RULE", "rule": {"name": label, "ruleClass": rule_class, "attribute": [
        {"name": "tags", "type": "STRING_LIST", "stringListValue": tags, "explicitlySpecified": True},
        {"name": "size", "type": "STRING", "stringValue": "medium", "explicitlySpecified": False}]}}


CLEAN = [rule("//alpha:unit_FooTest", ["gate-pr"]), rule("//alpha:it", ["gate-pr", "requires-network", "external"]),
         rule("//beta:unit_BarTest", ["gate-pr", "host"]), rule("//tools/buildgen:u1_tree_test", ["gate-pr", "host", "external"])]


class GateLevels(unittest.TestCase):
    def run_check(self, rules, model=MODEL, log_ts=(LOG_TS,)):
        d = tempfile.mkdtemp(prefix="gl-", dir=os.environ.get("TEST_TMPDIR"))
        self.addCleanup(shutil.rmtree, d, True)
        os.makedirs(os.path.join(d, "ws", "build"))
        os.makedirs(os.path.join(d, "ws", "prototypes", "use-to-tla"))
        with open(os.path.join(d, "ws", "build", "model.toml"), "w") as f:
            f.write(model)
        with open(os.path.join(d, "ws", "prototypes", "use-to-tla", "tla-protocol-log.tsv"), "w") as f:
            f.write("".join(f"{ts}\tmigration\ta decision\n" for ts in log_ts))
        dump = os.path.join(d, "tests.json")
        with open(dump, "w") as f:
            f.write("\n".join(json.dumps(r) for r in rules) + "\n")
        env = {"PATH": os.environ.get("PATH", "/usr/bin:/bin"), "HOME": d, "BUILD_WORKSPACE_DIRECTORY": os.path.join(d, "ws")}
        p = subprocess.run([*binary(), dump], env=env, capture_output=True, text=True, timeout=120)
        return p.returncode, p.stdout + p.stderr

    def test_a21_a_clean_dump_exits_0(self):
        code, out = self.run_check(CLEAN)
        self.assertEqual(code, 0, out)

    def test_a22_a_test_with_no_gate_tag_fails_and_is_named(self):
        code, out = self.run_check([*CLEAN, rule("//beta:orphan_test", ["external"])])
        self.assertEqual(code, 1, out)
        self.assertIn("//beta:orphan_test: expected exactly one gate-* tag, found 0", out)

    def test_a22_a_test_with_two_gate_tags_fails_and_is_named(self):
        code, out = self.run_check([*CLEAN, rule("//beta:twice_test", ["gate-pr", "gate-full"])])
        self.assertEqual(code, 1, out)
        self.assertIn("//beta:twice_test: expected exactly one gate-* tag, found 2", out)

    def test_a22_a_manual_test_fails_and_is_named(self):
        code, out = self.run_check([*CLEAN, rule("//beta:manual_test", ["gate-pr", "manual"])])
        self.assertEqual(code, 1, out)
        self.assertIn("//beta:manual_test: tagged manual", out)

    def test_a22_host_external_and_requires_network_are_allowed_extra_tags(self):
        code, out = self.run_check([rule("//alpha:it", ["gate-pr", "host", "external", "requires-network"]),
                                    rule("//alpha:x_test", ["requires-network", "gate-pr"])])
        self.assertEqual(code, 0, out)

    def test_a22_a_module_with_it_sources_and_no_it_target_fails(self):
        code, out = self.run_check([r for r in CLEAN if r["rule"]["name"] != "//alpha:it"])
        self.assertEqual(code, 1, out)
        self.assertIn("alpha: sources.it but no //alpha:it target", out)

    def test_a22_a_non_pr_gate_row_whose_decision_is_not_in_the_log_fails(self):
        code, out = self.run_check([*CLEAN, rule("//prototypes/use-to-tla/ci:chunk_0", ["gate-full"])],
                                   model=MODEL + GATE_FULL_ROW, log_ts=("2026-01-01T00:00:00Z",))
        self.assertEqual(code, 1, out)
        self.assertIn(f"gate[chunks]: decision {LOG_TS} is not a row of tla-protocol-log.tsv", out)

    def test_a24_a_gate_full_test_with_no_gate_row_fails_and_names_the_test(self):
        code, out = self.run_check([*CLEAN, rule("//prototypes/use-to-tla/ci:chunk_0", ["gate-full"])])
        self.assertEqual(code, 1, out)
        self.assertTrue(any("chunk_0" in line for line in out.splitlines()), out)

    def test_a24_a_gate_full_test_with_a_row_whose_decision_is_in_the_log_passes(self):
        code, out = self.run_check([*CLEAN, rule("//prototypes/use-to-tla/ci:chunk_0", ["gate-full"])],
                                   model=MODEL + GATE_FULL_ROW)
        self.assertEqual(code, 0, out)

    def test_a21_a_dump_with_no_tests_is_not_a_pass(self):
        code, out = self.run_check([])
        self.assertNotEqual(code, 0, out)


if __name__ == "__main__":
    unittest.main()
