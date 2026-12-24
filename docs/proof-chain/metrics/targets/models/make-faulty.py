#!/usr/bin/env python3
"""Writes <name>/faulty.use: the full model with only the change that the requirements call the faulty version."""
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parent

CHANGES = {
    "allocator": [
        ("    and self.waitingList->includes(c)\n"
         "    and self.earlierThan(c)->forAll(e | e.wanted->intersection(resources)->isEmpty())\n",
         "    and self.waitingList->includes(c)\n")],
    "twophase": [
        ("  abort()\n  begin\n    self.status := ManagerStatus::aborted\n  end\n"
         "    pre isInit: self.status = ManagerStatus::init\n"
         "    post Aborted: self.status = ManagerStatus::aborted\n\n", ""),
        ("      | await self.status = ManagerStatus::init; self.abort()\n", ""),
        (re.compile(r"\ncontext TransactionManager::abort\(\)\n(?:  .*\n)+"), "")],
    "elevator": [
        ("self.doorsOpen and not self.canEnter() and not self.canExit()",
         "self.doorsOpen and not self.canEnter()")],
    "order": [
        ("    if self.holdsStock() then\n", "    if self.status = OrderStatus::placed then\n"),
        ("      + (if self.status@pre = OrderStatus::draft then 0 else self.quantityOf(p) endif))",
         "      + (if self.status@pre = OrderStatus::placed then self.quantityOf(p) else 0 endif))")],
    "approval": [("    and self <> r.requester\n", "")],
    "disruptor": [
        ("    self.readValues := self.readValues->append(s.value)\n",
         "    self.readValues := self.readValues->append(s.value);\n    self.cursor := self.next()\n"),
        ("      and self.readValues = self.readValues@pre->append(self.slotOf(self.cursor@pre + 1).value)\n"
         "    post CursorKept: self.cursor = self.cursor@pre\n",
         "      and self.readValues = self.readValues@pre->append(self.slotOf(self.cursor@pre + 1).value)\n"
         "    post CursorAdvanced: self.cursor = self.cursor@pre + 1\n"),
        ("    s := self.slotOf(self.next());\n    delete (s, self) from Reading;\n    self.cursor := self.next()\n",
         "    s := self.slotOf(self.cursor);\n    delete (s, self) from Reading\n"),
        ("    pre atSecondStep: self.slotOf(self.next()).readers->includes(self)\n"
         "    post CursorAdvanced: self.cursor = self.cursor@pre + 1\n",
         "    pre atSecondStep: self.slotOf(self.cursor).readers->includes(self)\n"
         "    post CursorKept: self.cursor = self.cursor@pre\n")],
}

for name, changes in CHANGES.items():
    text = (ROOT / name / f"{name}.use").read_text()
    for old, new in changes:
        pattern = old if isinstance(old, re.Pattern) else re.compile(re.escape(old))
        text, count = pattern.subn(lambda _: new, text)
        assert count == 1, f"{name}: {count} matches of {pattern.pattern!r}"
    (ROOT / name / "faulty.use").write_text(text)
