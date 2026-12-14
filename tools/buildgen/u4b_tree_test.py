"""Lot B of U4 (spec 3): the release workflow (B1 to B3, B6) and the verify skills that read use-gui.jar from
`bazel build //use-assembly:use_home` (B7, B10). Same host step and same helpers as u4_tree_test.
"""
import re
import unittest

from tools.buildgen.u4_tree_test import CONTAINER, VERIFY_SKILLS, git, read


class ReleaseWorkflow(unittest.TestCase):
    def setUp(self):
        self.text = read(".github/workflows/release.yml")

    def test_b1_one_linux_job_in_the_pinned_container_and_no_maven(self):
        self.assertEqual(len(re.findall(r"^  [A-Za-z0-9_-]+:\s*$", self.text.split("\njobs:\n")[1], re.M)), 1)
        self.assertIn("runs-on: ubuntu-latest", self.text)
        self.assertIn(CONTAINER, self.text)
        self.assertNotIn("windows", self.text.lower())
        self.assertNotRegex(self.text, r"\bmvnw?\b")

    def test_b2_a_dispatch_with_a_boolean_dry_run_skips_the_release_and_the_issue(self):
        self.assertRegex(self.text, r"workflow_dispatch:\s*\n\s*inputs:\s*\n\s*dry_run:")
        self.assertRegex(self.text.split("dry_run:")[1][:300], r"type:\s*boolean")
        for action in ("ncipollo/release-action", "JasonEtco/create-an-issue"):
            step = self.text.split(action)[1]
            before = self.text.split(action)[0].rsplit("- name:", 1)[1]
            self.assertRegex(before + step.split("- name:")[0], r"if:.*dry_run", action)

    def test_b3_the_steps_test_sandbox_then_host_build_check_reproducibility_then_release(self):
        order = [self.text.find(x) for x in (
            "bazel test --config=ci --test_tag_filters=-host //...",
            "bazel test --config=ci --config=host --test_tag_filters=host //...",
            "bazel build --config=ci //use-assembly:release_zip",
            "reproducible.sh",
            "ncipollo/release-action")]
        self.assertTrue(all(i >= 0 for i in order), order)
        self.assertEqual(order, sorted(order))
        self.assertIn("bazel-bin/use-assembly/use-7.5.0-use-bin.zip", self.text)
        self.assertRegex(self.text, r"U1_SOURCE_ROOT: \$\{\{ github\.workspace \}\}\s*\n\s+run: bazel test --config=ci --config=host")

    def test_b3_the_reproducibility_check_rebuilds_the_zip_from_a_fresh_export(self):
        line = next(l for l in self.text.splitlines() if "reproducible.sh" in l)
        self.assertIn("use-assembly/use-7.5.0-use-bin.zip", line)
        self.assertIn("//use-assembly:release_zip", self.text.split("reproducible.sh")[1][:400])

    def test_b6_the_zip_is_never_stamped(self):
        self.assertNotIn("--stamp", self.text)
        self.assertNotIn("--stamp", read(".bazelrc"))


class VerifySkills(unittest.TestCase):
    def files(self, skill):
        return [f for f in git("ls-files", f".claude/skills/{skill}")]

    def test_b7_no_skill_calls_maven(self):
        for s in VERIFY_SKILLS:
            for f in self.files(s):
                try:
                    text = read(f)
                except UnicodeDecodeError:
                    continue  # a binary fixture, not text a skill could call Maven from
                self.assertNotIn("mvnw", text, f)

    def test_b7_each_skill_gets_use_home_from_bazel_and_names_the_maven_plugin_jar_name(self):
        for s in VERIFY_SKILLS:
            text = read(f".claude/skills/{s}/SKILL.md")
            self.assertIn("//use-assembly:use_home", text, s)
            self.assertIn("bazel-bin/use-assembly/use_home", text, s)
            self.assertNotIn("TlaPlugin_plugin.jar", text, s)

    def test_b10_the_build_journeys_name_no_target_folder_k5(self):
        for f in ("jar-entries.md", "writes-outside.md"):
            text = read(f".claude/skills/verify-build/features/{f}")
            self.assertNotRegex(text, r"(^|[\s`\"(])target/", f)


if __name__ == "__main__":
    unittest.main()
