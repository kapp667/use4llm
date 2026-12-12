"""Lot C of U3 (spec 3.4): what the generator writes for a module that tests against a USE home (C6)
and for a test that runs a downloaded jar (C7).
"""
import unittest

from tools.buildgen.u3a_generate_test import TEST_BODY, generated, lib

IT = {"LibIT.java": TEST_BODY % "LibIT"}
USE_HOME = "//use-assembly:use_home"


def outside_sysprops(rule):
    return {k: v for k, v in rule.items() if k not in ("sysprops", "env", "name")}


class UseHome(unittest.TestCase):
    def targets(self, use_home):
        return generated(IT, lambda m: lib(m).update(use_home=use_home))

    def test_c6_an_it_target_of_a_use_home_module_has_the_use_home_as_data(self):
        self.assertIn(USE_HOME, str(outside_sysprops(self.targets(True)["it_LibIT"])))

    def test_c6_a_module_without_use_home_has_none(self):
        b = self.targets(False)
        self.assertNotIn(USE_HOME, str(b["it_LibIT"]))
        self.assertNotIn(USE_HOME, str(b["unit_LibTest"]))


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
