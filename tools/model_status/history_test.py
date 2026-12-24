"""Tests of history_entry(previous_tsv, current_tsv, heading) -> str.

`latest.tsv` is a header line `path<TAB>tool<TAB>status<TAB>detail`, then one row per model and
tool. The function returns the entry that the nightly job appends to history.md, ending in a
newline. The caller composes the heading line, so these tests pass one in and read it back.
"""
import os
import re
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import history  # noqa: E402  the module under test, written in the next PR

HEADING = "## 2026-12-20, TLA+ 1a2b3c4d (7 commits since 9f8e7d6c), run 12345678901"
HEADER_ROW = "| tool | pass | fail | wrong | crash | timeout | skip |\n| --- | --- | --- | --- | --- | --- | --- |\n"


def tsv(*rows):
    """rows: (path, tool, status) or (path, tool, status, detail)."""
    lines = ["path\ttool\tstatus\tdetail"]
    for row in rows:
        path, tool, status = row[:3]
        detail = row[3] if len(row) > 3 else ""
        lines.append(f"{path}\t{tool}\t{status}\t{detail}")
    return "\n".join(lines) + "\n"


def counts(use=(0,) * 6, mv=(0,) * 6, filmstrip=(0,) * 6, tla=(0,) * 6):
    table = HEADER_ROW
    for name, row in (("use", use), ("mv", mv), ("filmstrip", filmstrip), ("tla", tla)):
        table += f"| {name} | " + " | ".join(str(n) for n in row) + " |\n"
    return table


class UnchangedStatuses(unittest.TestCase):
    PREVIOUS = tsv(("a.use", "use", "pass", "2 invariants, 0 failures"), ("a.use", "tla", "fail", "tla: EMPTY_SLICE"))

    def test_same_statuses_give_the_two_line_entry(self):
        entry = history.history_entry(self.PREVIOUS, self.PREVIOUS, HEADING)
        self.assertEqual(entry, HEADING + "\nNo status change.\n")

    def test_a_changed_detail_with_the_same_status_is_no_change(self):
        current = tsv(("a.use", "use", "pass", "3 invariants, 0 failures"), ("a.use", "tla", "fail", "tla: GENERALIZATION B"))
        entry = history.history_entry(self.PREVIOUS, current, HEADING)
        self.assertEqual(entry, HEADING + "\nNo status change.\n")

    def test_row_order_does_not_matter(self):
        shuffled = tsv(("a.use", "tla", "fail", "tla: EMPTY_SLICE"), ("a.use", "use", "pass", "2 invariants, 0 failures"))
        self.assertEqual(history.history_entry(self.PREVIOUS, shuffled, HEADING), HEADING + "\nNo status change.\n")


class ChangedStatuses(unittest.TestCase):
    def test_worse_and_better_models_are_listed_with_counts_per_tool(self):
        previous = tsv(
            ("plugins/TlaPlugin/fixtures/queue.use", "tla", "pass"),
            ("a.use", "mv", "crash"),
            ("a.use", "use", "pass"),
            ("b.use", "use", "pass"),
            ("b.use", "mv", "pass"),
        )
        current = tsv(
            ("plugins/TlaPlugin/fixtures/queue.use", "tla", "crash"),
            ("a.use", "mv", "pass"),
            ("a.use", "use", "pass"),
            ("b.use", "use", "pass"),
            ("b.use", "mv", "wrong"),
        )
        expected = (
            HEADING + "\n\n"
            + counts(use=(2, 0, 0, 0, 0, 0), mv=(1, 0, 1, 0, 0, 0), tla=(0, 0, 0, 1, 0, 0))
            + "\n"
            + "Now worse, 2: `b.use` mv pass to wrong; `plugins/TlaPlugin/fixtures/queue.use` tla pass to crash.\n"
            + "Now better, 1: `a.use` mv crash to pass.\n"
            + "New models, 0. Removed models, 0.\n"
        )
        self.assertEqual(history.history_entry(previous, current, HEADING), expected)

    def test_a_pass_that_becomes_a_fail_is_worse_and_the_reverse_is_better(self):
        previous = tsv(("a.use", "tla", "pass"), ("b.use", "tla", "fail"))
        current = tsv(("a.use", "tla", "fail"), ("b.use", "tla", "pass"))
        entry = history.history_entry(previous, current, HEADING)
        self.assertIn("Now worse, 1: `a.use` tla pass to fail.\n", entry)
        self.assertIn("Now better, 1: `b.use` tla fail to pass.\n", entry)

    def test_new_and_removed_models_are_counted_and_not_listed_as_changes(self):
        previous = tsv(("a.use", "use", "pass"), ("b.use", "use", "pass"))
        current = tsv(("b.use", "use", "pass"), ("c.use", "use", "crash"))
        entry = history.history_entry(previous, current, HEADING)
        self.assertIn("Now worse, 0.\n", entry)
        self.assertIn("Now better, 0.\n", entry)
        self.assertIn("New models, 1. Removed models, 1.\n", entry)
        self.assertNotIn("`c.use`", entry)
        self.assertNotIn("`a.use`", entry)

    def test_the_first_run_has_no_previous_file_and_every_model_is_new(self):
        current = tsv(("a.use", "use", "pass"), ("a.use", "mv", "fail"), ("b.use", "use", "skip"))
        entry = history.history_entry("", current, HEADING)
        self.assertTrue(entry.startswith(HEADING + "\n\n"))
        self.assertIn("| use | 1 | 0 | 0 | 0 | 0 | 1 |\n", entry)
        self.assertIn("| mv | 0 | 1 | 0 | 0 | 0 | 0 |\n", entry)
        self.assertIn("New models, 2. Removed models, 0.\n", entry)
        self.assertNotIn("No status change", entry)

    def test_the_table_counts_every_status_of_the_current_run(self):
        statuses = ("pass", "fail", "wrong", "crash", "timeout", "skip")
        previous = tsv(("a.use", "use", "pass"))
        current = tsv(*[(f"m{i}.use", "tla", status) for i, status in enumerate(statuses)], ("a.use", "use", "fail"))
        entry = history.history_entry(previous, current, HEADING)
        self.assertIn("| tla | 1 | 1 | 1 | 1 | 1 | 1 |\n", entry)
        self.assertIn("| use | 0 | 1 | 0 | 0 | 0 | 0 |\n", entry)
        self.assertIn("| filmstrip | 0 | 0 | 0 | 0 | 0 | 0 |\n", entry)


class ListsAreCapped(unittest.TestCase):
    def test_a_list_of_more_than_20_models_names_20_and_counts_the_rest(self):
        paths = [f"models/m{i:02d}.use" for i in range(25)]
        previous = tsv(*[(p, "mv", "pass") for p in paths])
        current = tsv(*[(p, "mv", "crash") for p in paths])
        entry = history.history_entry(previous, current, HEADING)
        worse = next(line for line in entry.splitlines() if line.startswith("Now worse, "))
        self.assertTrue(worse.startswith("Now worse, 25: "))
        self.assertEqual(re.findall(r"`([^`]+)`", worse), paths[:20])
        self.assertTrue(worse.endswith("; and 5 more."))

    def test_exactly_20_models_are_all_named_with_no_remainder(self):
        paths = [f"models/m{i:02d}.use" for i in range(20)]
        previous = tsv(*[(p, "mv", "pass") for p in paths])
        current = tsv(*[(p, "mv", "crash") for p in paths])
        worse = next(l for l in history.history_entry(previous, current, HEADING).splitlines() if l.startswith("Now worse, "))
        self.assertEqual(len(re.findall(r"`([^`]+)`", worse)), 20)
        self.assertNotIn("more", worse)

    def test_each_list_is_capped_on_its_own(self):
        paths = [f"models/m{i:02d}.use" for i in range(22)]
        previous = tsv(*[(p, "tla", "pass") for p in paths] + [(p, "use", "crash") for p in paths])
        current = tsv(*[(p, "tla", "crash") for p in paths] + [(p, "use", "pass") for p in paths])
        lines = history.history_entry(previous, current, HEADING).splitlines()
        worse = next(l for l in lines if l.startswith("Now worse, "))
        better = next(l for l in lines if l.startswith("Now better, "))
        for line in (worse, better):
            self.assertEqual(len(re.findall(r"`([^`]+)`", line)), 20)
            self.assertTrue(line.endswith("; and 2 more."))


if __name__ == "__main__":
    unittest.main()
