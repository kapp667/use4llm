"""U6 lot B, B20 and B22: every planted fault of the plan sections U1 to U6 has a row in `build/faults/faults.tsv`.

The list below is written from the text of plugins/docs/bazel-migration/plan.md, "Planted faults" of each unit, and is
not parsed from it. A row covers a fault when its `origin` column holds the unit (`U3`) and a keyword of the fault, in
any letter case. The row of a fault that no patch can express names `ci/noop-build.sh`, `ci/writes-outside.sh` or
`ci/reproducible.sh` in its `command` column.
"""
import os
import re
import subprocess
import sys
import tempfile
import unittest

TABLE = os.environ.get("FAULTS_TSV", "build/faults/faults.tsv")
# (unit, keyword of the fault)
PLAN = [
    ("U1", "edited by hand"), ("U1", "pom.xml"), ("U1", "hand-written java_library"), ("U1", "ci/foo.sh"),
    ("U1", "coordinate removed"), ("U1", "file://"), ("U1", "sandbox flags"), ("U1", "spawn_strategy"),
    ("U1", "stale"), ("U1", "dropped from the probe"), ("U1", "system_python"),
    ("U2", "exports"), ("U2", "error prone source"), ("U2", "ep_off"), ("U2", "javabuilder"), ("U2", "raw-type"),
    ("U2", "checkstyle"), ("U2", "lombok"), ("U2", "junit-jupiter"), ("U2", "module-info"),
    ("U3", "every test method removed"), ("U3", "unit target"), ("U3", "allowed_skips"), ("U3", "archunit"),
    ("U3", "use_home"),
    ("U4", "lombok in the zip"), ("U4", "allow list"), ("U4", "timestamp"),
    ("U5", "chunks.tsv"), ("U5", "reruns"), ("U5", "tla-ci.sh"),
    ("U6", "gate-full"), ("U6", "norun_validations"), ("U6", "tag filter"), ("U6", "python3 ci/foo.py"),
    ("U6", "container line"), ("U6", "/tmp"), ("U6", "second bazel build"),
    ("U8", "archived URL"),
]


def rows():
    with open(TABLE, encoding="utf-8") as f:
        lines = [line.rstrip("\n").split("\t") for line in f if line.strip()]
    assert lines[0] == ["patch", "regex", "command", "origin"], lines[0]
    return lines[1:]


class FaultsTable(unittest.TestCase):
    def test_b22_every_planted_fault_of_the_plan_has_a_row(self):
        origins = [r[3].lower() for r in rows()]
        missing = []
        for n, (unit, keyword) in enumerate(PLAN, 1):
            if not any(re.search(rf"\b{unit.lower()}\b", o) and keyword.lower() in o for o in origins):
                missing.append(f"fault {unit}.{n} ({keyword}) of plan {unit} has no row")
        self.assertEqual(missing, [])

    @unittest.skipIf(os.environ.get("U8_NESTED"), "the nested run is the one this test starts")
    def test_u8_the_table_test_fails_when_the_row_of_the_archived_url_is_deleted(self):
        with open(TABLE, encoding="utf-8") as f:
            lines = f.read().splitlines(keepends=True)
        kept = [x for x in lines if not re.search(r"\bU8\b.*archived URL", x, re.IGNORECASE)]
        self.assertLess(len(kept), len(lines), "the table has no row for the archived URL of U8")
        with tempfile.NamedTemporaryFile("w", suffix=".tsv", encoding="utf-8") as t:
            t.writelines(kept)
            t.flush()
            p = subprocess.run([sys.executable, "-I", __file__], capture_output=True, text=True,
                               env={**os.environ, "FAULTS_TSV": t.name, "U8_NESTED": "1"})
        self.assertNotEqual(p.returncode, 0, p.stderr)
        self.assertRegex(p.stderr, r"fault U8\.\d+ \(archived URL\) of plan U8 has no row")

    def test_b20_each_row_has_four_fields(self):
        for r in rows():
            self.assertEqual(len(r), 4, r)
            self.assertTrue(all(c.strip() for c in r), r)

    def test_b20_each_row_names_the_plan_unit_of_its_fault(self):
        for r in rows():
            self.assertRegex(r[3], r"\bU[1-8]\b", r)


if __name__ == "__main__":
    unittest.main()
