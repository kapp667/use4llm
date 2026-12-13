"""Claims of U7 lot A (spec 3) that the committed tree itself answers: the `[upstream_pom]` table of the model, the
`//ci:upstream_pom_sync` binary and its step in `pr.yml`, its row in the fault table, and the verify-build script that
planted its fault on the old `upstream_pom = ""` key. Claims that run the generator or the intake script are the
targets `u7a_generate_test`, `u7a_intake_test` and `//ci:upstream_intake_test`.

The checkout comes from $U1_SOURCE_ROOT, as for u6_tree_test (the host sandbox hides the tree).
"""
import re
import unittest

from tools.buildgen.u4_tree_test import exists, model, read
from tools.buildgen.u6_tree_test import ci_calls, one
from tools.buildgen.u6b_tree_test import jobs, steps, tsv

# Upstream blobs at the intake mark be907351 and at upstream main (spec section 2)
ROWS = {
    "pom.xml": "c7f4526323feefb7f8d2d0205e9c75d827e0b1ef",
    "use-assembly/pom.xml": "b47fc1fe38481161401f5b2aeab0440ee78fb52b",
    "use-core/pom.xml": "50d104b862f2ac8732ad11a7d4f6ac3b15e4348a",
    "use-gui/pom.xml": "1333e5fcbf17ef6ee8826056ae627da4364fb906",
}
DROPPED = "the upstream POM change was dropped"


class Model(unittest.TestCase):
    def test_a1_no_module_row_keeps_the_upstream_pom_key(self):
        self.assertIsNone(re.search(r"(?m)^upstream_pom = ", read("build/model.toml")))
        for m in model()["module"]:
            self.assertNotIn("upstream_pom", m, m["path"])

    def test_a2_the_table_holds_the_four_upstream_poms(self):
        self.assertEqual(model().get("upstream_pom"), ROWS)

    def test_a2_every_row_is_a_blob_sha_of_a_pom_path(self):
        for path, sha in model()["upstream_pom"].items():
            self.assertRegex(path, r"^([a-z0-9-]+/)*pom\.xml$")
            self.assertRegex(sha, r"^[0-9a-f]{40}$")


class SyncBinary(unittest.TestCase):
    def test_the_sync_check_is_a_binary_of_the_ci_package(self):
        call = one(ci_calls(), "upstream_pom_sync")
        self.assertEqual(call["_rule"], "py_binary")

    def test_the_intake_test_runs_in_the_pr_gate_and_sees_the_fixtures(self):
        call = one(ci_calls(), "upstream_intake_test")
        self.assertIn("gate-pr", call["tags"])
        self.assertTrue(exists("ci/test-upstream-intake/use-core.after.xml.in"))

    def test_a25_pr_runs_the_sync_with_the_range_of_the_tla_base_step(self):
        ci = steps(jobs("pr.yml")["ci"])
        sync = [s for s in ci if "//ci:upstream_pom_sync" in s]
        tla_base = [s for s in ci if "//ci:tla_base" in s]
        self.assertEqual((len(sync), len(tla_base)), (1, 1))
        self.assertRegex(sync[0], r"""run: bazel run --config=ci //ci:upstream_pom_sync -- "\$RANGE"\s*$""")
        range_of = lambda s: re.search(r"(?m)^\s+RANGE: (.+)$", s).group(1)
        self.assertEqual(range_of(sync[0]), range_of(tla_base[0]))

    def test_a26_the_fault_table_has_a_row_for_the_dropped_change(self):
        rows = [r for r in tsv("build/faults/faults.tsv")[1:] if "//ci:upstream_pom_sync" in r[2]]
        self.assertEqual(len(rows), 1, rows)
        self.assertIn(DROPPED, rows[0][1])


class VerifyBuild(unittest.TestCase):
    def test_a29_the_skip_plant_anchors_on_a_key_the_model_still_has(self):
        text = read(".claude/skills/verify-build/scripts/tests-skip-not-allowed.sh")
        anchors = re.findall(r"0,/\^(\w+) = ", text)
        self.assertEqual(len(anchors), 1, anchors)
        self.assertNotEqual(anchors[0], "upstream_pom")
        self.assertRegex(read("build/model.toml"), r"(?m)^" + anchors[0] + r" = ")


if __name__ == "__main__":
    unittest.main()
