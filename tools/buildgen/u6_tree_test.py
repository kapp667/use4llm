"""Claims of U6 lot A (spec 3) that the committed tree itself answers: the `[[download]]` linters, the `[[gate]]` row,
the `ci/` coverage, the targets of the `light` checks and of the git checks, the deleted files, the untouched hooks and
the tags of the host tree tests. Claims that need a running Bazel (the linters on a planted file, the checksum error) are
the targets of the tree and the hidden checks.

The checkout comes from $U1_SOURCE_ROOT, as for u5_tree_test (the host sandbox hides the tree).
"""
import re
import unittest

from tools.buildgen.u4_tree_test import exists, git, model, named_calls, read

U5_HEAD = "62ee14bd"
LINTERS = {
    "shellcheck": ("https://github.com/koalaman/shellcheck/releases/download/v0.10.0/shellcheck-v0.10.0.linux.x86_64.tar.xz",
                   "6c881ab0698e4e6ea235245f22832860544f17ba386442fe7e9d629f8cbedf87", "shellcheck-v0.10.0"),
    "ruff": ("https://github.com/astral-sh/ruff/releases/download/0.16.9/ruff-x86_64-unknown-linux-gnu.tar.gz",
             "1bfbb819b5d4f9af501748862276b60e412d336034d99387691a4d4bce7a6f13", "ruff-x86_64-unknown-linux-gnu"),
    "actionlint": (None, "8aca8db96f1b94770f1b0d72b6dddcb1ebb8123cb3712530b08cc387b349a3d8", None),
    "lychee": (None, "0d48569e2dc11c1917fa98321dfd7aa675fba03b79f41e8e74afa3223e30d379", None),
}
DELETED = ["ci/check-build-writes.sh", "ci/test-check-build-writes.sh", "ci/audit-writes.sh",
           "ci/check-outside-maven.py", "ci/test-check-outside-maven.sh", "ci/outside-maven.tsv"]
# A *_test of //ci that wraps a script of the `light` job: target -> the script it runs (spec A7 to A16)
CI_TESTS = {"pstack_extends_test": "test-pstack-extends.sh", "upstream_intake_test": "test-upstream-intake.sh",
            "role_split_test": "test-check-role-split.sh", "check_inputs_test": "test-check-inputs.sh"}
CI_LINT_TESTS = ["lint_test", "actionlint_test", "links_test", "run_records_test"]
GIT_CHECKS = {"hygiene": "hygiene.sh", "role_split": "check-role-split.sh", "tla_base": "tla-base-check.sh"}
BINARIES = ("sh_binary", "py_binary")


def ci_calls():
    return named_calls(read("ci/BUILD.bazel"))


def one(calls, name):
    found = calls.get(name)
    assert found, f"no target {name}"
    return found[0]


def tracked(*patterns):
    return git("ls-files", "--", *patterns)


def glob_matches(glob, path):
    """`*` stays inside a folder and `**` crosses folders, as in the `[[uncovered]]` globs of the model."""
    rx = re.escape(glob).replace(r"\*\*/", "(.*/)?").replace(r"\*\*", ".*").replace(r"\*", "[^/]*")
    return re.fullmatch(rx, path) is not None


class Downloads(unittest.TestCase):
    def rows(self):
        return {d["name"]: d for d in model()["download"]}

    def test_a1_the_four_linters_are_archive_rows(self):
        rows = self.rows()
        for name, (url, sha, strip) in LINTERS.items():
            with self.subTest(name):
                self.assertIn(name, rows)
                self.assertEqual(rows[name]["kind"], "archive")
                self.assertEqual(rows[name]["sha256"], sha)
                if url:
                    self.assertEqual(rows[name]["url"], url)
                if strip:
                    self.assertEqual(rows[name]["strip_prefix"], strip)

    def test_a1_the_urls_name_the_pinned_versions(self):
        rows = self.rows()
        self.assertIn("/v1.7.12/", rows["actionlint"]["url"])
        self.assertTrue(rows["actionlint"]["url"].endswith("linux_amd64.tar.gz"), rows["actionlint"]["url"])
        self.assertIn("lychee-v0.18.1", rows["lychee"]["url"])
        self.assertTrue(rows["lychee"]["url"].endswith("x86_64-unknown-linux-gnu.tar.gz"), rows["lychee"]["url"])

    def test_a1_the_generated_module_file_fetches_them(self):
        text = read("MODULE.bazel")
        for name, (_, sha, _) in LINTERS.items():
            self.assertIn(sha, text, name)


class GateRows(unittest.TestCase):
    def test_a3_the_maven4_compat_row_is_retired_at_level_none(self):
        rows = [g for g in model().get("gate", []) if g["name"] == "maven4-compat"]
        self.assertEqual(rows, [{"name": "maven4-compat", "carrier": ".github/workflows/maven4-compat.yml",
                                 "level": "none", "decision": "2026-12-11T18:10:00Z", "retired": True}])

    def test_a3_the_retired_carrier_is_gone(self):
        self.assertFalse(exists(".github/workflows/maven4-compat.yml"))

    def test_a3_the_decision_is_a_row_of_the_protocol_log(self):
        log = read("prototypes/use-to-tla/tla-protocol-log.tsv")
        self.assertTrue(any(line.startswith("2026-12-11T18:10:00Z\t") for line in log.splitlines()))


class CiCoverage(unittest.TestCase):
    def test_a4_no_uncovered_row_waits_for_U6(self):
        rows = model().get("uncovered", [])
        self.assertEqual([u for u in rows if u["until"] == "U6"], [])
        self.assertEqual([u for u in rows if u["reason"] == "carried-by-U6"], [])

    def test_a4_every_ci_script_is_a_source_of_a_binary_or_a_test(self):
        owners = set()
        for rows in ci_calls().values():
            for r in rows:
                if r["_rule"] in ("sh_binary", "sh_test", "py_binary", "py_test"):
                    if isinstance(r.get("srcs"), list):
                        owners.update(r["srcs"])
                    if isinstance(r.get("main"), str):
                        owners.add(r["main"])
        for path in tracked("ci/*.sh", "ci/*.py"):
            self.assertIn(path.split("/", 1)[1], owners, f"{path} is a source of no sh_binary, sh_test, py_binary or py_test")

    def test_a5_the_hook_tests_are_four_gated_sh_tests(self):
        hooks = sorted(p.split("/")[-1] for p in tracked(".claude/hooks/test-*.sh"))
        self.assertEqual(len(hooks), 4)
        calls = named_calls(read(".claude/BUILD.bazel"))
        tests = [r for rows in calls.values() for r in rows if r["_rule"] == "sh_test" and r["name"].startswith("hook_")]
        self.assertEqual(len(tests), 4, [t["name"] for t in tests])
        for t in tests:
            self.assertTrue(t["name"].endswith("_test"), t["name"])
            self.assertIn("gate-pr", t["tags"], t["name"])
        self.assertEqual(sorted(s.split("/")[-1] for t in tests for s in t["srcs"]), hooks)

    def test_a5_no_uncovered_row_matches_an_owned_hook_test(self):
        for u in model().get("uncovered", []):
            for path in tracked(".claude/hooks/test-*.sh"):
                self.assertFalse(glob_matches(u["glob"], path), f"{u['glob']} matches the owned {path}")


class Targets(unittest.TestCase):
    def test_a7_to_a16_the_light_checks_are_small_gate_pr_tests(self):
        calls = ci_calls()
        for name in [*CI_TESTS, *CI_LINT_TESTS]:
            with self.subTest(name):
                t = one(calls, name)
                self.assertIn(t["_rule"], ("sh_test", "py_test"))
                self.assertIn("gate-pr", t["tags"])
                self.assertEqual(t.get("size"), "small")

    def test_a7_to_a9_a16_each_test_runs_the_script_it_wraps(self):
        calls = ci_calls()
        for name, script in CI_TESTS.items():
            with self.subTest(name):
                t = one(calls, name)
                self.assertIn(script, str(t.get("srcs")) + str(t.get("data")) + str(t.get("main")))

    def test_a10_to_a12_the_linters_come_from_the_download_rows(self):
        calls = ci_calls()
        for name, tool in {"lint_test": "shellcheck", "actionlint_test": "actionlint", "links_test": "lychee"}.items():
            self.assertIn(f"@{tool}", str(one(calls, name).get("data")), name)
        self.assertIn("@ruff", str(one(calls, "lint_test").get("data")))

    def test_a14_the_skill_sync_is_a_binary_that_no_test_filter_selects(self):
        t = one(ci_calls(), "skill_sync")
        self.assertIn(t["_rule"], BINARIES)

    def test_a16_the_check_inputs_test_reads_the_use_home_and_calls_no_maven(self):
        script = read("ci/test-check-inputs.sh")
        self.assertIsNone(re.search(r"\bmvnw?\b", script), "ci/test-check-inputs.sh still calls Maven")
        self.assertIn("//use-assembly:use_home", str(one(ci_calls(), "check_inputs_test").get("data")))

    def test_a17_to_a19_the_git_checks_are_binaries_at_their_current_paths(self):
        calls = ci_calls()
        for name, script in GIT_CHECKS.items():
            with self.subTest(name):
                t = one(calls, name)
                self.assertIn(t["_rule"], BINARIES)
                self.assertIn(script, str(t.get("srcs")))
                self.assertTrue(exists(f"ci/{script}"))

    def test_a21_a23_the_gate_levels_binary_and_its_test(self):
        calls = ci_calls()
        self.assertEqual(one(calls, "gate_levels")["_rule"], "py_binary")
        t = one(calls, "gate_levels_test")
        self.assertEqual(t["_rule"], "py_test")
        self.assertIn("gate-pr", t["tags"])


class Deletes(unittest.TestCase):
    def test_a6_the_six_files_are_gone(self):
        for f in DELETED:
            self.assertFalse(exists(f), f)

    def test_a6_only_the_rewritten_verify_build_features_still_name_them(self):
        names = [f.split("/")[-1] for f in DELETED]
        hits = git("grep", "-l", "-F", *sum((["-e", n] for n in names), []), "--", ".",
                   ":!plugins/docs", ":!prototypes/use-to-tla/tla-protocol-log.tsv", ":!tools/buildgen/u6_tree_test.py")
        stray = [h for h in hits if not (h.startswith(".claude/skills/verify-build/features/") and h.endswith(".md"))]
        self.assertEqual(stray, [])


class Hooks(unittest.TestCase):
    def test_a20_the_hooks_that_call_the_ci_scripts_by_path_are_unchanged(self):
        paths = ["prototypes/use-to-tla/githooks", ".claude/hooks/privacy-gate.sh", ".claude/hooks/tla-pr-target.py"]
        self.assertEqual(git("diff", "--stat", U5_HEAD, "--", *paths), [])

    def test_a20_the_scripts_the_hooks_call_keep_their_paths(self):
        hooks = read("prototypes/use-to-tla/githooks/pre-push") + read(".claude/hooks/privacy-gate.sh")
        for script in ("ci/hygiene.sh", "ci/check-role-split.sh", "ci/tla-base-check.sh"):
            self.assertIn(script, hooks)
            self.assertTrue(exists(script), script)


class HostTreeTests(unittest.TestCase):
    TESTS = ["u1_tree_test", "u2_tree_test", "u3_tree_test", "u4_tree_test", "u4b_tree_test", "u5_tree_test",
             "u5b_tree_test", "u6_tree_test", "u6b_tree_test"]

    def test_a25_every_host_tree_test_is_gate_pr_and_host(self):
        calls = named_calls(read("tools/buildgen/BUILD.bazel"))
        for name in self.TESTS:
            with self.subTest(name):
                t = one(calls, name)
                self.assertIn("gate-pr", t["tags"])
                self.assertIn("host", t["tags"])

    def test_a25_no_host_test_lacks_the_gate_pr_tag(self):
        for name, rows in named_calls(read("tools/buildgen/BUILD.bazel")).items():
            for r in rows:
                if "host" in r.get("tags", []):
                    self.assertIn("gate-pr", r["tags"], name)


if __name__ == "__main__":
    unittest.main()
