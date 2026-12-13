"""Claims B1 to B15 (spec 3.3) plus the other refusals of the schema table (spec 3.1).

A refusal is observed as: exit status 2, a line `buildgen: refused: <key path>: <reason>` that
names the key path, and nothing written. The reason's wording is not asserted.
"""
import copy
import re
import unittest

from tools.buildgen import testlib as T


def mod(m, path):
    return next(x for x in m["module"] if x["path"] == path)


class Refusal(unittest.TestCase):
    def refuse(self, mutate, *key_paths, regex=None):
        t = T.Tree()
        m = t.model()
        mutate(m, t)
        t.set_model(m)
        r = t.run()
        self.assertEqual(r.code, 2, r.text)
        lines = T.refusal_lines(r)
        self.assertTrue(lines, "no `buildgen: refused:` line in: " + r.text)
        for kp in key_paths:
            self.assertTrue(any(kp in x for x in lines), f"{kp!r} not named in {lines}")
        if regex:
            self.assertTrue(any(re.search(regex, x) for x in lines), f"{regex!r} not matched in {lines}")
        self.assertEqual(t.changed_paths(), [], "a refused run must write nothing")
        return r

    # B1, B3, B2: closed schema, types, required keys
    def test_b1_unknown_key(self):
        self.refuse(lambda m, t: m["java"].update(jdkk="x"), "java.jdkk")

    def test_b1_unknown_key_in_a_module(self):
        self.refuse(lambda m, t: mod(m, "alpha").update(bogus=1), "module[alpha].bogus")

    def test_b2_missing_required_key(self):
        self.refuse(lambda m, t: mod(m, "alpha").pop("coords"), "module[alpha].coords")

    def test_b3_wrong_type(self):
        self.refuse(lambda m, t: m["java"].update(release="21"), "java.release")

    # B4, B12: versions
    def test_b4_artifact_without_version(self):
        def f(m, t):
            m["resolution"][0]["artifacts"][0] = "org.apiguardian:apiguardian-api"
        self.refuse(f, "resolution[m2_main].artifacts[0]")

    def test_b12_dynamic_versions(self):
        for v in ("[1.0,2.0)", "LATEST", "RELEASE", "1.+"):
            with self.subTest(version=v):
                def f(m, t, v=v):
                    m["resolution"][0]["artifacts"][0] = "org.apiguardian:apiguardian-api:" + v
                self.refuse(f, "resolution[m2_main].artifacts[0]")

    def test_b12_dynamic_tool_versions(self):
        for key in ("errorprone", "lombok"):
            with self.subTest(key=key):
                self.refuse(lambda m, t, key=key: m["java"].update({key: "[1.0,2.0)"}), "java." + key)

    # B5, B6: modules
    def test_b5_dep_names_no_module(self):
        def f(m, t):
            mod(m, "beta")["deps"][0]["dep"] = "//gamma"
        self.refuse(f, "module[beta].deps[0].dep")

    def test_b6_two_modules_in_one_folder(self):
        def f(m, t):
            second = copy.deepcopy(mod(m, "alpha"))
            second["coords"] = "org.example:alpha2"
            m["module"].append(second)
        self.refuse(f, regex=r"module\[[^\]]*\]\.path")

    def test_dep_on_artifact_missing_from_resolution(self):
        def f(m, t):
            mod(m, "alpha")["deps"].append({"dep": "org.other:thing", "scope": "compile"})
        self.refuse(f, "module[alpha].deps[2].dep")

    def test_system_dep_without_jar(self):
        def f(m, t):
            mod(m, "alpha")["deps"].append({"dep": "org.other:thing", "scope": "system"})
        self.refuse(f, "module[alpha].deps[2]")

    def test_module_names_no_resolution(self):
        self.refuse(lambda m, t: mod(m, "alpha").update(resolution="m2_none"), "module[alpha].resolution")

    # B7: globs that match no file
    def test_b7_globs_matching_nothing(self):
        cases = {
            "module[alpha].sources.main": lambda m: mod(m, "alpha")["sources"].update(main=["src/none/**/*.java"]),
            "module[alpha].sources.resources": lambda m: mod(m, "alpha")["sources"].update(resources=["src/none/**"]),
            "module[alpha].sources.antlr3": lambda m: mod(m, "alpha")["sources"].update(antlr3=["src/main/antlr3/Missing.gpart"]),
            "module[alpha].inputs": lambda m: mod(m, "alpha").update(inputs=["nothing/*.txt"]),
        }
        for key, mutate in cases.items():
            with self.subTest(key=key):
                self.refuse(lambda m, t, mutate=mutate: mutate(m), key)

    # B8: gate carriers
    def test_b8_gate_carrier_names_nothing(self):
        def f(m, t):
            m["gate"].append({"name": "orphan", "carrier": "//nowhere:target", "level": "pr", "decision": ""})
        self.refuse(f, "gate[orphan].carrier")

    def test_b8_gate_carrier_tag_is_accepted(self):
        t = T.Tree()
        self.assertEqual(t.model()["gate"][0]["carrier"], "gate-pr")
        self.assertEqual(t.run().code, 0)

    # B9: jpms
    def test_b9_jpms_without_module_info(self):
        self.refuse(lambda m, t: mod(m, "alpha").update(jpms=True), "module[alpha].jpms")

    def test_b9_jpms_with_module_info_is_accepted(self):
        t = T.Tree()
        t.write("alpha/src/main/java/module-info.java", "module org.example.alpha {}\n")
        m = t.model()
        mod(m, "alpha")["jpms"] = True
        t.set_model(m)
        self.assertEqual(t.run().code, 0)

    # B10: a class in both suites
    def test_b10_class_selected_by_both_suites(self):
        def f(m, t):
            a = mod(m, "alpha")
            a["sources"]["it"] = a["sources"]["it"] + ["src/test/java/org/**/FooTest.java"]
            a["tests"]["it"]["includes"] = ["**/*IT.java", "**/FooTest.java"]
        r = self.refuse(f)
        line = next(x for x in T.refusal_lines(r) if "FooTest" in x)
        self.assertRegex(line, r"\bunit\b")
        self.assertRegex(line, r"\bit\b")

    # B11: the checkout path in a test property
    def test_b11_absolute_checkout_path_in_sysprops(self):
        def f(m, t):
            mod(m, "alpha")["tests"]["it"]["sysprops"] = {"repo": t.root}
        self.refuse(f, "module[alpha].tests.it.sysprops.repo")

    def test_b11_absolute_checkout_path_as_workdir(self):
        def f(m, t):
            mod(m, "alpha")["tests"]["unit"]["workdir"] = t.root
        self.refuse(f, "module[alpha].tests.unit.workdir")

    def test_b11_runfiles_token_is_accepted(self):
        t = T.Tree()
        m = t.model()
        mod(m, "alpha")["tests"]["it"]["sysprops"] = {"repo": "@runfiles"}
        t.set_model(m)
        self.assertEqual(t.run().code, 0)

    # B13, B14, B15: Enforcer rules and the RJE name
    def test_b13_repository_other_than_central(self):
        self.refuse(lambda m, t: m["resolution"][0].update(repositories=["https://repo.example.org/maven2"]),
                    "resolution[m2_main].repositories[0]")

    def test_b14_same_dep_twice(self):
        def f(m, t):
            a = mod(m, "alpha")
            a["deps"].append(dict(a["deps"][0]))
        self.refuse(f, "module[alpha].deps[2]")

    def test_b15_resolution_named_maven(self):
        def f(m, t):
            m["resolution"][0]["name"] = "maven"
            for x in m["module"]:
                x["resolution"] = "maven"
        self.refuse(f, "resolution[maven].name")

    def test_resolution_name_without_m2_prefix(self):
        def f(m, t):
            m["resolution"][0]["name"] = "main"
            for x in m["module"]:
                x["resolution"] = "main"
        self.refuse(f, "resolution[main].name")

    # The remaining rows of the schema table (spec 3.1)
    def test_java_jdk_other_than_remotejdk_21(self):
        self.refuse(lambda m, t: m["java"].update(jdk="remotejdk_17"), "java.jdk")

    def test_download_bad_sha256(self):
        self.refuse(lambda m, t: m["download"][0].update(sha256="xyz"), "download[tla2tools].sha256")

    def test_download_other_kind(self):
        self.refuse(lambda m, t: m["download"][0].update(kind="zip"), "download[tla2tools].kind")

    def test_download_executable_false(self):
        self.refuse(lambda m, t: m["download"][0].update(executable=False), "download[tla2tools].executable")

    def test_download_executable_on_an_archive(self):
        self.refuse(lambda m, t: m["download"][0].update(kind="archive", executable=True), "download[tla2tools].executable")

    def test_release_natives_other_than_linux(self):
        self.refuse(lambda m, t: m["release"].update(natives="windows"), "release.natives")

    def test_artifact_twice_in_one_resolution(self):
        self.refuse(lambda m, t: m["resolution"][0]["artifacts"].append("junit:junit:4.13.1"),
                    "resolution[m2_main].artifacts")

    def test_license_for_an_artifact_not_requested(self):
        self.refuse(lambda m, t: m["resolution"][0]["licenses"].update({"org.other:thing:1.0": {"license": "MIT License", "name": "thing", "url": "https://example.org"}}),
                    "resolution[m2_main].licenses")

    def test_coords_not_group_artifact(self):
        self.refuse(lambda m, t: mod(m, "alpha").update(coords="nocolon"), "module[alpha].coords")

    def test_classpath_entry_at_unpinned_version(self):
        def f(m, t):
            mod(m, "alpha")["classpath"]["test"].append("junit:junit:4.12")
        self.refuse(f, "module[alpha].classpath")

    def test_processor_absent_from_resolution(self):
        self.refuse(lambda m, t: mod(m, "alpha")["javac"].update(processors=["org.other:proc"]),
                    "module[alpha].javac.processors")

    def test_upstream_pom_not_a_blob_id(self):
        self.refuse(lambda m, t: mod(m, "alpha").update(upstream_pom="not-a-sha"), "module[alpha].upstream_pom")

    def test_allowed_skips_malformed(self):
        self.refuse(lambda m, t: mod(m, "alpha").update(allowed_skips=["NoMethodSeparator"]),
                    "module[alpha].allowed_skips")

    def test_checkstyle_file_missing(self):
        self.refuse(lambda m, t: mod(m, "alpha").update(checkstyle="missing.xml"), "module[alpha].checkstyle")


if __name__ == "__main__":
    unittest.main()
