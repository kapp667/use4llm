"""Tests of classify(tool, transcript, timed_out) -> (status, detail).

Each recorded transcript under testdata/ is a real run of the USE shell with the end-of-run
sentinel, and testdata/expected.json names the status and detail it must give. The rest are
properties that the status table of the design states: a crash that exits 0 is a crash, a
timeout wins, and a detail never varies with timings or carries a path.
"""
import json
import os
import re
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import classify as classify_module  # noqa: E402  the module under test, written in the next PR

TESTDATA = os.path.join(HERE, "testdata")
STATUSES = ("pass", "fail", "wrong", "crash", "timeout", "skip")


def read_transcript(name):
    with open(os.path.join(TESTDATA, name), encoding="utf-8") as f:
        return f.read()


def load_cases():
    with open(os.path.join(TESTDATA, "expected.json"), encoding="utf-8") as f:
        return json.load(f)


CASES = load_cases()


class RecordedTranscripts(unittest.TestCase):
    """One method per recorded transcript, generated below from expected.json."""


def make_case(row):
    def check(self):
        status, detail = classify_module.classify(row["tool"], read_transcript(row["file"]), row["timed_out"])
        self.assertEqual((status, detail), (row["status"], row["detail"]))

    return check


for _row in CASES:
    setattr(RecordedTranscripts, "test_" + _row["case"].replace("-", "_"), make_case(_row))


class CoverageOfTheRecordings(unittest.TestCase):
    def test_every_status_has_a_recorded_case(self):
        self.assertEqual(set(STATUSES), {row["status"] for row in CASES})

    def test_every_tool_has_a_recorded_case(self):
        self.assertEqual({"use", "mv", "filmstrip", "tla"}, {row["tool"] for row in CASES})

    def test_every_transcript_file_is_used_by_a_case(self):
        files = {name for name in os.listdir(TESTDATA) if name.endswith(".txt")}
        self.assertEqual(files, {row["file"] for row in CASES})


class Issue284(unittest.TestCase):
    """A plugin command that throws ends the shell with exit status 0 and skips the rest."""

    def test_stack_trace_without_sentinel_is_a_crash_not_a_pass(self):
        status, detail = classify_module.classify("use", read_transcript("filmstrip-crash.txt"), False)
        self.assertEqual(status, "crash")
        self.assertIn("NoSuchMethodError", detail)

    def test_stack_trace_that_the_plugin_survived_is_still_a_crash(self):
        # The ModelValidator catches its own exception, so the sentinel prints afterwards.
        transcript = read_transcript("mv-crash-plugin-error.txt")
        self.assertIn("-> 'END-OF-RUN' : String", transcript)
        self.assertEqual(classify_module.classify("mv", transcript, False)[0], "crash")

    def test_missing_sentinel_without_any_message_is_a_crash(self):
        # The process ended on its own before the sentinel, with no error line: never a pass.
        status, _ = classify_module.classify("use", read_transcript("use-hang.txt"), False)
        self.assertEqual(status, "crash")

    def test_empty_transcript_is_a_crash(self):
        self.assertEqual(classify_module.classify("use", "", False)[0], "crash")


class Timeout(unittest.TestCase):
    def test_timed_out_run_is_a_timeout_whatever_it_printed(self):
        for name, tool in (("use-hang.txt", "use"), ("use-pass.txt", "use"), ("filmstrip-crash.txt", "filmstrip")):
            with self.subTest(name):
                self.assertEqual(classify_module.classify(tool, read_transcript(name), True)[0], "timeout")


class DetailIsStable(unittest.TestCase):
    """Without this, every nightly run would change every row."""

    def mutate_timings(self, text):
        text = re.sub(r"\d+\.\d+s\b", "987.654s", text)
        text = re.sub(r"\b\d+ ms\b", "987 ms", text)
        text = re.sub(r"\b\d+ms\b", "987ms", text)
        return re.sub(r"\b\d\d:\d\d:\d\d\b", "23:59:59", text)

    def test_timings_and_clock_times_do_not_change_the_result(self):
        for row in CASES:
            if row["timed_out"]:
                continue
            with self.subTest(row["case"]):
                text = read_transcript(row["file"])
                self.assertEqual(
                    classify_module.classify(row["tool"], text, False),
                    classify_module.classify(row["tool"], self.mutate_timings(text), False),
                )

    def test_a_timing_alone_is_not_in_any_detail(self):
        for row in CASES:
            with self.subTest(row["case"]):
                self.assertIsNone(re.search(r"\d+\.\d+s\b|\b\d+ ?ms\b", row["detail"]))

    def test_detail_is_one_tsv_safe_line_without_a_path(self):
        for row in CASES:
            with self.subTest(row["case"]):
                _, detail = classify_module.classify(row["tool"], read_transcript(row["file"]), row["timed_out"])
                self.assertNotRegex(detail, r"[\n\r\t]")
                self.assertLessEqual(len(detail), 300)
                self.assertNotIn("/home/runner", detail)
                self.assertNotRegex(detail, r"(^|\s)/\w+/")


# What a run of each tool echoes, and a recorded transcript in which that tool refuses.
PROOF_OF_A_PASS = {
    "use": (("check",), "use-fail-error-line.txt"),
    "mv": (("mv -validate pets-sat.properties", "check"), "mv-fail-bad-bounds.txt"),
    "filmstrip": (("filmstrip fs.use",), "filmstrip-fail-reserved.txt"),
    "tla": (("tla out",), "tla-fail-slice.txt"),
}


class APassNeedsProof(unittest.TestCase):
    def test_no_tool_passes_without_text_of_its_own_that_proves_it(self):
        self.assertEqual(set(classify_module.TOOLS), set(PROOF_OF_A_PASS))
        banner = read_transcript("use-pass.txt").splitlines(keepends=True)[0]
        for tool, (commands, refusal) in PROOF_OF_A_PASS.items():
            echoes = "".join(f"run.cmd> {command}\n" for command in (*commands, classify_module.SENTINEL_COMMAND))
            transcripts = {
                "empty": "",
                "banner only": banner,
                "only echoes and the sentinel": f"{banner}{echoes}{classify_module.SENTINEL_RESULT}\nrun.cmd> \nuse> ",
                "refusal": read_transcript(refusal),
            }
            for name, transcript in transcripts.items():
                with self.subTest(tool=tool, transcript=name):
                    status, detail = classify_module.classify(tool, transcript, False)
                    self.assertNotEqual(status, "pass", detail)


class Refusals(unittest.TestCase):
    def test_unknown_tool_raises_instead_of_guessing(self):
        with self.assertRaises(ValueError):
            classify_module.classify("kodkod", read_transcript("use-pass.txt"), False)

    def test_a_model_that_does_not_load_fails_use_and_skips_the_others(self):
        text = read_transcript("use-fail-load.txt")
        got = {tool: classify_module.classify(tool, text, False)[0] for tool in ("use", "mv", "filmstrip", "tla")}
        self.assertEqual(got, {"use": "fail", "mv": "skip", "filmstrip": "skip", "tla": "skip"})


if __name__ == "__main__":
    unittest.main()
