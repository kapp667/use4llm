#!/usr/bin/env python3
"""Check a prototype-to-production run dir against the playbook's rules.

Usage: check-run.py <run dir>
Prints one PASS, FAIL or NOTE line per step and per rule. Exits 1 on any FAIL.
The row format is in the SKILL.md next to this folder.
"""
import csv
import os
import re
import shutil
import subprocess
import sys

KINDS = {"goal", "exit", "gate", "deviation", "replan", "owner", "copy-check", "unit-close"}
CLOSE_ITEMS = ("gate", "verify", "formal", "upkeep", "reviewer", "corrections", "ship", "records")
SKILL_ITEMS = ("verify", "formal")
HIDDEN_SUFFIXES = (".sh", ".py")
JOURNEY = re.compile(r"^#\s*Public journey:\s*(\S+)\s*$")
OWNER_STEPS = {4, 8}
JSCPD = ["npx", "--yes", "jscpd@4.0.5", "--min-tokens", "50", "--min-lines", "5",
         "--mode", "mild", "--threshold", "0", "--skipLocal",
         "--ignore-pattern", "import\\s+(static\\s+)?[\\w.*]+;"]


def load(run_dir):
    with open(os.path.join(run_dir, "decisions.tsv"), newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE))
    for i, row in enumerate(rows):
        kind, _, text = (row.get("decision") or "").partition(":")
        row["kind"] = kind.strip() if kind.strip() in KINDS else None
        row["text"] = text.strip()
        row["i"] = i
        phase = (row.get("phase") or "").strip()
        row["step"] = int(phase) if phase.isdigit() else None
    return rows


def evidence_ok(run_dir, row):
    items = [e.strip() for e in (row.get("evidence") or "").split(",") if e.strip()]
    missing = [e for e in items if not os.path.exists(os.path.join(run_dir, e))]
    return bool(items) and not missing, missing or ["no evidence"]


def check_direction(rows, out):
    for kind in ("goal", "exit"):
        found = [r for r in rows if r["kind"] == kind]
        if not found:
            out.append(("FAIL", f"{kind}: no {kind} row"))
            continue
        bad = [r for prev, r in zip(found, found[1:]) if r["text"] != prev["text"]
               and rows[r["i"] - 1]["kind"] != "owner"]
        if bad:
            out.append(("FAIL", f"{kind}: row {bad[0]['i'] + 2} changes it with no owner row just before"))
        else:
            out.append(("PASS", f"{kind}: unchanged or changed only after an owner row"))


def check_step(run_dir, rows, step):
    mine = [r for r in rows if r["step"] == step]
    problems = []
    gates = [r for r in mine if r["kind"] == "gate" and (r.get("result") or "").startswith("pass")]
    passed = [r for r in gates if evidence_ok(run_dir, r)[0]]
    devs = [r for r in mine if r["kind"] == "deviation" and (r.get("why") or "").strip()]
    owners = [r for r in mine if r["kind"] == "owner" and evidence_ok(run_dir, r)[0]]
    if passed:
        how = "gate passed"
    elif devs and (step not in OWNER_STEPS or owners):
        how = "gate skipped by a deviation row"
    elif devs:
        how = None
        problems.append("deviation with no owner row whose evidence exists")
    elif gates:
        how = None
        problems.append("gate evidence missing: " + ", ".join(evidence_ok(run_dir, gates[-1])[1]))
    else:
        how = None
        problems.append("no gate row and no deviation row")
    closing = [r["i"] for r in mine if r["kind"] in ("gate", "deviation")]
    last = max(closing) if closing else -1
    replans = [r for r in mine if r["kind"] == "replan" and r["i"] > last
               and (r.get("result") or "").strip() in ("kept", "changed")
               and (r.get("why") or "").strip()]
    if not replans:
        problems.append("no replan row (kept or changed, with a reason) after the gate")
    if problems:
        return ("FAIL", f"step {step}: " + "; ".join(problems))
    return ("PASS", f"step {step}: {how}, then replan {replans[-1]['result'].strip()}")


def repo_root(path):
    path = os.path.abspath(path)
    while not os.path.exists(os.path.join(path, ".git")):
        parent = os.path.dirname(path)
        if parent == path:
            return None
        path = parent
    return path


def close_item_problem(root, key, value):
    if key not in SKILL_ITEMS:
        if value == "pass" or re.fullmatch(r"none:\s*\S.*", value):
            return None
        return f"{key}={value} is not pass or none:<reason>"
    folders = [d.strip() for d in value.split(",") if d.strip()]
    if value == "pass" or value.startswith("none:") or not folders:
        return f"{key}={value} does not name a skill folder"
    if root is None:
        return f"{key}: no repository root above the run dir"
    missing = [d for d in folders if not os.path.isfile(os.path.join(root, d, "SKILL.md"))]
    return f"{key}: no SKILL.md in " + ", ".join(missing) if missing else None


def hidden_dirs(run_dir, row):
    """The hidden/ folder next to each evidence/ folder that the row's evidence lies in."""
    dirs = []
    for item in (e.strip() for e in (row.get("evidence") or "").split(",") if e.strip()):
        parts = os.path.normpath(os.path.join(run_dir, item)).split(os.sep)
        if "evidence" in parts:
            unit = os.sep.join(parts[:len(parts) - 1 - parts[::-1].index("evidence")])
            hidden = os.path.join(unit, "hidden")
            if os.path.isdir(hidden) and hidden not in dirs:
                dirs.append(hidden)
    return dirs


def first_fields(path):
    with open(path, encoding="utf-8") as f:
        return {line.split("\t")[0].strip() for line in f}


def journey_problems(root, run_dir, row, items):
    """Each hidden check must name, in a '# Public journey: <path>[#<case>]' line, a journey of the
    unit's verify= or formal= skill, so the check stays replayable after the unit closes."""
    if root is None:
        return []
    skills = [d.strip().rstrip("/") + "/" for k in SKILL_ITEMS for d in items.get(k, "").split(",") if d.strip()]
    problems = []
    for hidden in hidden_dirs(run_dir, row):
        for base, _, files in os.walk(hidden):
            for name in sorted(f for f in files if f.endswith(HIDDEN_SUFFIXES)):
                path = os.path.join(base, name)
                rel = os.path.relpath(path, root)
                with open(path, encoding="utf-8", errors="replace") as f:
                    refs = [m.group(1) for m in map(JOURNEY.match, f) if m]
                if not refs:
                    problems.append(f"hidden check {rel} names no public journey (add '# Public journey: <path>')")
                for ref in refs:
                    target, _, case = ref.partition("#")
                    full = os.path.join(root, target)
                    if not any(target.startswith(s) for s in skills):
                        problems.append(f"hidden check {rel}: journey {target} is not in the unit's verify or formal skill")
                    elif not os.path.exists(full):
                        problems.append(f"hidden check {rel}: journey {target} does not exist")
                    elif case and (os.path.isdir(full) or case not in first_fields(full)):
                        problems.append(f"hidden check {rel}: no case {case} in {target}")
    return problems


def check_units(run_dir, rows, out):
    root = repo_root(run_dir)
    units = {}
    for r in rows:
        if r["step"] == 7 and r["kind"] == "gate" and r["text"].startswith("unit "):
            units[r["text"].split()[1].rstrip(":,")] = r["i"]
    for name, last_gate in units.items():
        closes = [r for r in rows if r["step"] == 7 and r["kind"] == "unit-close"
                  and r["i"] > last_gate and r["text"].split()[:1] == [name]]
        if not closes:
            out.append(("FAIL", f"unit {name}: no unit-close row after its last gate row"))
            continue
        row = closes[-1]
        items = dict(re.findall(r"([\w-]+)=(.*?)(?=\s+[\w-]+=|\s*$)", row.get("result") or ""))
        problems = [f"{k} missing" if k not in items else close_item_problem(root, k, items[k])
                    for k in CLOSE_ITEMS]
        problems = [p for p in problems if p] + journey_problems(root, run_dir, row, items)
        ok, missing = evidence_ok(run_dir, row)
        if not ok:
            problems.append("evidence missing: " + ", ".join(missing))
        if problems:
            out.append(("FAIL", f"unit {name}: " + "; ".join(problems)))
        else:
            skipped = [k for k in CLOSE_ITEMS if items[k].startswith("none:")]
            out.append(("PASS", f"unit {name}: closed" + (", none for " + ", ".join(skipped) if skipped else "")))


def check_copies(run_dir, rows, out):
    for r in (r for r in rows if r["kind"] == "copy-check"):
        args = dict(p.split("=", 1) for p in r["text"].split() if "=" in p)
        if not {"format", "prototype", "production"} <= args.keys():
            out.append(("FAIL", "copy-check: row needs format=, prototype= and production="))
            continue
        if shutil.which("npx") is None:
            out.append(("NOTE", "copy-check: npx not found, jscpd skipped"))
            continue
        cmd = JSCPD + ["--format", args["format"],
                       os.path.join(run_dir, args["prototype"]), os.path.join(run_dir, args["production"])]
        res = subprocess.run(cmd, capture_output=True, text=True)
        label = f"copy-check {args['format']} {args['prototype']} vs {args['production']}"
        if res.returncode == 0:
            out.append(("PASS", f"{label}: jscpd exit 0"))
        else:
            clone = next((l.strip() for l in res.stdout.splitlines() if "Clone found" in l), "")
            out.append(("FAIL", f"{label}: jscpd exit {res.returncode} {clone}".rstrip()))


def main():
    if len(sys.argv) != 2:
        sys.exit("usage: check-run.py <run dir>")
    run_dir = sys.argv[1]
    rows = load(run_dir)
    out = []
    check_direction(rows, out)
    current = max((r["step"] for r in rows if r["step"] and 1 <= r["step"] <= 9), default=0)
    out.extend(check_step(run_dir, rows, s) for s in range(1, current + 1))
    check_units(run_dir, rows, out)
    check_copies(run_dir, rows, out)
    for status, line in out:
        print(f"{status} {line}")
    sys.exit(1 if any(s == "FAIL" for s, _ in out) else 0)


if __name__ == "__main__":
    main()
