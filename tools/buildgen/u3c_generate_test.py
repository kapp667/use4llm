"""Lot C of U3 (spec 3.4): what the generator writes for a module that tests against a USE home (C6)
and for a test that runs a downloaded jar (C7).
"""
import unittest

from tools.buildgen.u3a_generate_test import TEST_BODY, generated, lib

IT = {"LibIT.java": TEST_BODY % "LibIT"}
def outside_sysprops(rule):
    return {k: v for k, v in rule.items() if k not in ("sysprops", "env", "name")}


class UseHome(unittest.TestCase):
    def targets(self, sysprops):
        def mutate(m):
            lib(m)["tests"]["it"]["sysprops"] = sysprops
        return generated(IT, mutate)

    def test_c6_an_it_target_gets_the_use_home_that_its_sysprop_names_and_no_other(self):
        rule = str(outside_sysprops(self.targets({"use.home": "@runfiles/use-assembly/use_home_tla"})["it_LibIT"]))
        self.assertIn("'//use-assembly:use_home_tla'", rule)
        for other in ("use_home", "use_home_core", "use_home_mv"):
            self.assertNotIn(f"'//use-assembly:{other}'", rule)

    def test_c6_a_file_of_a_use_home_names_that_home(self):
        jar = "@runfiles/use-assembly/use_home_mv/lib/plugins/ModelValidatorPlugin.jar"
        rule = str(outside_sysprops(self.targets({"mv.jar": jar})["it_LibIT"]))
        self.assertIn("'//use-assembly:use_home_mv'", rule)

    def test_c6_a_target_whose_sysprops_name_no_use_home_has_none(self):
        b = self.targets({})
        self.assertNotIn("use-assembly:use_home", str(b["it_LibIT"]))
        self.assertNotIn("use-assembly:use_home", str(b["unit_LibTest"]))


class DownloadedJars(unittest.TestCase):
    def rule(self, value):
        def mutate(m):
            lib(m)["tests"]["it"]["sysprops"] = {"tla.tlc.jar": value}
        return generated(IT, mutate)["it_LibIT"]

    def test_c7_a_test_that_named_the_download_gets_it_as_data(self):
        self.assertIn("tla2tools", str(outside_sysprops(self.rule("target/tla/tla2tools.jar"))))

    def test_c7_a_test_that_names_no_download_gets_none(self):
        self.assertNotIn("tla2tools", str(outside_sysprops(self.rule("src/main/resources/lib.properties"))))


if __name__ == "__main__":
    unittest.main()
