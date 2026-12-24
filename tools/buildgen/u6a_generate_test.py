"""Lot A of U6 (spec 3, A1, A3, A4): the `[[gate]]` retirement rows and the `[[uncovered]]` reasons that the generator
accepts and refuses.

A refusal is observed as: exit status 2, the text the spec gives for the key path, nothing written.
"""
import unittest

from tools.buildgen import testlib as T

RETIRED = {"name": "maven4-compat", "carrier": ".github/workflows/maven4-compat.yml", "level": "none",
           "decision": "2026-12-11T18:10:00Z", "retired": True}


def refused(test, t, text):
    r = t.run()
    test.assertEqual(r.code, 2, r.text)
    test.assertIn(text, "\n".join(T.refusal_lines(r)))
    test.assertEqual(t.changed_paths(), [], "a refused run must write nothing")


def with_gate(row):
    t = T.Tree()
    m = t.model()
    m.setdefault("gate", []).append(row)
    t.set_model(m)
    return t


class RetiredGates(unittest.TestCase):
    def test_a3_a_retired_row_with_level_none_and_a_missing_carrier_generates(self):
        t = with_gate(RETIRED)
        r = t.run()
        self.assertEqual(r.code, 0, r.text)
        self.assertTrue(t.changed_paths(), "the run writes the generated files")

    def test_a3_a_retired_row_is_accepted_by_check_after_generation(self):
        t = with_gate(RETIRED)
        t.generate()
        r = t.run("check")
        self.assertEqual((r.code, r.text), (0, ""))

    def test_a3_level_none_without_retired_is_refused(self):
        for retired in ({}, {"retired": False}):
            with self.subTest(retired=retired):
                row = {k: v for k, v in RETIRED.items() if k != "retired"}
                row.update(retired)
                refused(self, with_gate(row), "gate[maven4-compat].level: none needs retired = true")

    def test_a3_a_retired_row_whose_carrier_still_exists_is_refused(self):
        t = T.Tree()
        t.write(RETIRED["carrier"], "name: still here\n")
        m = t.model()
        m.setdefault("gate", []).append(RETIRED)
        t.set_model(m)
        refused(self, t, f"gate[maven4-compat].carrier: retired carrier {RETIRED['carrier']} still exists")

    def test_a3_a_live_row_with_a_missing_carrier_is_still_refused(self):
        row = {**RETIRED, "level": "pr", "retired": False}
        t = with_gate(row)
        r = t.run()
        self.assertEqual(r.code, 2, r.text)
        self.assertIn("gate[maven4-compat].carrier", "\n".join(T.refusal_lines(r)))

    def test_a3_other_unknown_levels_are_still_refused(self):
        refused(self, with_gate({**RETIRED, "level": "monthly"}), "gate[maven4-compat].level")


class UncoveredReasons(unittest.TestCase):
    def uncovered(self, reason):
        t = T.Tree()
        m = t.model()
        m["uncovered"] = [{"glob": "ci/*.sh", "reason": reason, "until": "U6"}]
        t.set_model(m)
        return t

    def test_a4_the_reason_carried_by_U6_is_refused(self):
        r = self.uncovered("carried-by-U6").run()
        self.assertEqual(r.code, 2, r.text)
        lines = T.refusal_lines(r)
        self.assertTrue(any("uncovered[ci/*.sh].reason: expected one of" in x for x in lines), lines)

    def test_a4_the_listed_reasons_do_not_name_U6(self):
        r = self.uncovered("carried-by-U6").run()
        listed = [x for x in T.refusal_lines(r) if "expected one of" in x]
        self.assertTrue(listed, r.text)
        self.assertNotIn("carried-by-U6", listed[0].split("expected one of", 1)[1])

    def test_a4_a_reason_that_is_still_listed_is_accepted(self):
        r = self.uncovered("skill-script").run()
        self.assertEqual(r.code, 0, r.text)


class Downloads(unittest.TestCase):
    def test_a1_four_archive_rows_with_a_strip_prefix_generate_and_check(self):
        t = T.Tree()
        m = t.model()
        m["download"] = m["download"] + [{"name": n, "url": f"https://example.org/{n}.tar.gz", "sha256": "ab" * 32,
                          "kind": "archive", "strip_prefix": n} for n in ("shellcheck", "ruff", "actionlint", "lychee")]
        t.set_model(m)
        t.generate()
        for n in ("shellcheck", "ruff", "actionlint", "lychee"):
            self.assertIn(f'"{n}"', t.read("MODULE.bazel"))
        r = t.run("check")
        self.assertEqual((r.code, r.text), (0, ""))

    def test_a1_a_download_with_a_short_sha256_is_refused(self):
        t = T.Tree()
        m = t.model()
        m["download"] = m["download"] + [{"name": "ruff", "url": "https://example.org/r.tar.gz", "sha256": "abc",
                          "kind": "archive", "strip_prefix": "ruff"}]
        t.set_model(m)
        r = t.run()
        self.assertEqual(r.code, 2, r.text)
        self.assertIn("download[ruff].sha256", "\n".join(T.refusal_lines(r)))


if __name__ == "__main__":
    unittest.main()
