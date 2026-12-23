"""Broken runs and broken inputs that targets.py must report. It is driven only through its command line.

The runs are made here, shaped like the plugin's verdict files. Expected lines and cells are written by hand from the
references, so that no number is computed the way targets.py computes it.
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
import tomllib
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
BENCH = os.path.join(HERE, "targets.py")
ENV = {k: v for k, v in os.environ.items() if k not in ("USE_HOME", "TLA_TOOLS")}
MODELS = ["twophase", "allocator", "disruptor", "elevator", "approval", "order"]
REFERENCE_DISTINCT = 288
FAULTY_DISTINCT = 72

with open(os.path.join(HERE, "targets.toml"), "rb") as f:
	TOML = tomllib.load(f)

RM_OPERATIONS = ["ResourceManager::" + o for o in ("prepare", "chooseToAbort", "rcvCommitMsg", "rcvAbortMsg")]
TM_OPERATIONS = ["TransactionManager::" + o for o in ("rcvPrepared", "commit", "abort")]
APPROVAL_OPERATIONS = ["Employee::submit", "Employee::decide", "Employee::delegate", "Employee::revoke", "Request::withdraw"]
ORDER_OPERATIONS = ["Shop::openOrder", "Shop::finished"] + ["Order::" + o for o in ("addLine", "removeLine", "place", "pay", "ship", "cancel")]

# The invariants and postconditions of each model that carry the name of a reference property.
INVARIANTS = {
	"twophase": ["TransactionManager::NoDeadlock", "TransactionManager::TPTypeOK", "ResourceManager::Consistent"],
	"allocator": ["Allocator::NoDeadlock", "Allocator::TypeInvariant", "Allocator::AllocatorInvariant", "Client::ResourceMutex"],
	"disruptor": ["Producer::NoDeadlock", "Slot::TypeOk", "Producer::TypeOk", "Consumer::TypeOk", "Slot::NoDataRaces"],
	"elevator": ["Floor::NoDeadlock", "Floor::TypeInvariant", "Floor::SafetyInvariant"],
	"approval": ["Budget::NoDeadlock", "Budget::BudgetRespected"] + ["Request::" + p for p in ("NoSelfDecision", "ApprovedWithAuthority", "RejectedOnce", "DecidedAbove", "EachDecidesOnce")],
	"order": ["Shop::NoDeadlock", "Order::TypeOK", "Order::PlacedHasLine", "Product::StockNotNegative", "Product::StockAccounted", "Customer::MoneyAccounted"],
}
POSTCONDITIONS = {
	"twophase": [o + "::FollowsCommitRule" for o in RM_OPERATIONS + TM_OPERATIONS],
	"approval": [o + "::" + p for o in APPROVAL_OPERATIONS for p in ("DecisionsKept", "ClosedStays")],
	"order": ["Order::place::PlaceTakesStock"] + [o + "::" + p for o in ORDER_OPERATIONS for p in ("LinesFrozen", "ShippedStays")],
}

COLUMNS = "model version outcome exit codes distinct reference_distinct operations reference_operations properties reference_properties postconditions all_postconditions violated reference_violated full_verdict".split()

# Twophase reaches its full verdict, the other five models are refused.
TABLE = [
	"twophase reference pass 0 - 288 288 7 7 4 4 7 7 - - yes",
	"twophase faulty invariant_violated 12 - - 72 0 6 1 4 0 6 NoDeadlock NoDeadlock yes",
	"allocator reference refused 4 ONLY_INITIAL_STATES 1 1690 0 4 0 7 0 0 - - no",
	"allocator faulty refused 4 ONLY_INITIAL_STATES 1 2134 0 4 0 7 0 0 - AllocatorInvariant,ClientsWillObtain,InfOftenSatisfied no",
	"disruptor reference refused 4 ONLY_INITIAL_STATES 1 8496 0 4 0 4 0 0 - NoDeadlock no",
	"disruptor faulty refused 4 ONLY_INITIAL_STATES 1 11305 0 4 0 4 0 0 - NoDataRaces,NoDeadlock no",
	"elevator reference refused 4 ONLY_INITIAL_STATES 1 4122 0 9 0 4 0 0 - - no",
	"elevator faulty refused 4 ONLY_INITIAL_STATES 1 7418 0 9 0 4 0 0 - NoDeadlock,SafetyInvariant,TemporalInvariant no",
	"approval reference refused 4 ONLY_INITIAL_STATES 1 10161 0 5 0 10 0 10 - - no",
	"approval faulty refused 4 ONLY_INITIAL_STATES 1 16911 0 5 0 10 0 10 - NoSelfDecision no",
	"order reference refused 4 ONLY_INITIAL_STATES 1 3281 0 8 0 10 0 17 - - no",
	"order faulty refused 4 ONLY_INITIAL_STATES 1 3951 0 8 0 10 0 17 - StockAccounted no",
]

REFUSED_MODELS = [
	"allocator: full verdict no, 0 of 4 called operations, 0 of 7 reference properties, refused / refused",
	"disruptor: full verdict no, 0 of 4 called operations, 0 of 4 reference properties, refused / refused",
	"elevator: full verdict no, 0 of 9 called operations, 0 of 4 reference properties, refused / refused",
	"approval: full verdict no, 0 of 5 called operations, 0 of 10 reference properties, refused / refused",
	"order: full verdict no, 0 of 8 called operations, 0 of 10 reference properties, refused / refused",
]
ALL_REFUSED = [
	"twophase: full verdict no, 0 of 7 called operations, 0 of 4 reference properties, refused / refused",
	*REFUSED_MODELS,
	"0 of 6 models with a full verdict, 0 of 37 called operations, 0 of 39 reference properties",
]


def twophase_line(full, operations, properties, reference="pass", faulty="invariant_violated"):
	return f"twophase: full verdict {full}, {operations} of 7 called operations, {properties} of 4 reference properties, {reference} / {faulty}"


TWOPHASE_FULL = [
	twophase_line("yes", 7, 4),
	*REFUSED_MODELS,
	"1 of 6 models with a full verdict, 7 of 37 called operations, 4 of 39 reference properties",
]


def setUpModule():
	"""Under Bazel the interpreter has no bytecode, so every bench process would compile the standard library again."""
	global PYCACHE
	folder = tempfile.TemporaryDirectory()
	unittest.addModuleCleanup(folder.cleanup)
	PYCACHE = folder.name


def tsv(row):
	return "\t".join(row.split(" "))


def slice_of(model, version, status):
	actions = TOML[model]["operations"]
	# The faulty twophase model has no TransactionManager::abort.
	lacking = "TransactionManager::abort" if (model, version) == ("twophase", "faulty") else None
	operations = dict.fromkeys(e for elements in actions.values() for e in elements)
	entries = [("operation", e) for e in operations]
	entries += [("postcondition", e) for e in POSTCONDITIONS.get(model, [])]
	entries += [("invariant", e) for e in INVARIANTS[model]]
	return [{"kind": kind, "element": e, "status": status} for kind, e in entries if not (lacking and e.startswith(lacking))]


def verdict(model, outcome, exit_status, **fields):
	return {"schema": 1, "model": model, "outcome": outcome, "exit_status": exit_status, **fields}


def refused(model, version):
	return verdict(model, "refused", 4, distinct_states=1, initial_states=1, actions=[], never_enabled=[],
		refusals=[{"code": "ONLY_INITIAL_STATES"}], slice=slice_of(model, version, "removed"))


def passed(model, version, distinct):
	return verdict(model, "pass", 0, distinct_states=distinct, initial_states=1, never_enabled=[], slice=slice_of(model, version, "translated"))


def violation(model, version, names, outcome="invariant_violated", exit_status=12):
	"""As the plugin writes it: a violation carries no state counts."""
	return verdict(model, outcome, exit_status, violated=names, steps=3, slice=slice_of(model, version, "translated"))


def run(found, process_exit=None):
	return (found, found["exit_status"] if process_exit is None else process_exit)


def all_refused():
	return {(m, v): run(refused(m, v)) for m in MODELS for v in ("reference", "faulty")}


def twophase_full(reference=None, faulty=None):
	runs = all_refused()
	runs["twophase", "reference"] = reference or run(passed("twophase", "reference", REFERENCE_DISTINCT))
	runs["twophase", "faulty"] = faulty or run(violation("twophase", "faulty", ["NoDeadlock"]))
	return runs


def reference_pass():
	return passed("twophase", "reference", REFERENCE_DISTINCT)


def entry(found, element):
	[one] = [e for e in found["slice"] if e["element"] == element]
	return one


def copy_inputs(target):
	def copy(*parts):
		os.makedirs(os.path.join(target, *parts[:-1]), exist_ok=True)
		shutil.copyfile(os.path.join(HERE, *parts), os.path.join(target, *parts))

	copy("targets.toml")
	for model in MODELS:
		with open(os.path.join(HERE, "models", model, "start.cmd")) as start:
			opened = [line.split(None, 1)[1].strip() for line in start if line.startswith("open ")]
		for name in [model + ".use", "faulty.use", "start.cmd", *opened]:
			copy("models", model, name)
		copy("references", model, "expected.tsv")


class BenchTest(unittest.TestCase):
	def setUp(self):
		folder = tempfile.TemporaryDirectory()
		self.addCleanup(folder.cleanup)
		self.work = folder.name
		self.targets = os.path.join(self.work, "targets")
		copy_inputs(self.targets)

	def bench(self, runs, *flags):
		folder = tempfile.mkdtemp(dir=self.work)
		for (model, version), (found, process_exit) in runs.items():
			out = os.path.join(folder, f"{model}-{version}", "out")
			os.makedirs(out)
			if process_exit is not None:
				with open(os.path.join(out, "..", "exit"), "w") as f:
					f.write(f"{process_exit}\n")
			if found is not None:
				with open(os.path.join(out, "tla-verdict.json"), "w") as f:
					f.write(found if isinstance(found, str) else json.dumps(found))
		command = [sys.executable, "-I", "-X", f"pycache_prefix={PYCACHE}", BENCH, *flags, "--runs", folder, "--targets", self.targets]
		return subprocess.run(command, capture_output=True, text=True, env=ENV, cwd=self.work, timeout=30)

	def path(self, *parts):
		return os.path.join(self.targets, *parts)

	def read(self, *parts):
		with open(self.path(*parts)) as f:
			return f.read()

	def write(self, text, *parts):
		with open(self.path(*parts), "w") as f:
			f.write(text)

	def replace(self, old, new, *parts):
		text = self.read(*parts)
		self.assertEqual(text.count(old), 1, f"{old!r} in {parts}")
		self.write(text.replace(old, new), *parts)

	def commit(self, runs):
		done = self.bench(runs, "--write")
		self.assertEqual(done.returncode, 0, done.stdout + done.stderr)

	def row(self, model, version):
		header, *rows = [line.split("\t") for line in self.read("targets.tsv").splitlines()]
		[found] = [dict(zip(header, r)) for r in rows if r[:2] == [model, version]]
		return found

	def assert_cells(self, model, version, **cells):
		found = self.row(model, version)
		self.assertEqual({k: found[k] for k in cells}, cells)

	def assert_equal_table(self, runs, report):
		done = self.bench(runs)
		self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
		self.assertEqual(done.stdout.splitlines(), report)

	def assert_counted(self, runs):
		"""A change that is no contradiction: it differs from the committed table, and --write accepts it."""
		self.commit(twophase_full())
		done = self.bench(runs)
		self.assertEqual(done.returncode, 1, done.stdout + done.stderr)
		lines = done.stdout.splitlines()
		self.assertEqual([x for x in lines if x.startswith("CONTRADICTION")], [])
		self.assertTrue([x for x in lines if x.startswith("measured ")], done.stdout)
		self.commit(runs)
		return lines[-7:]

	def assert_contradiction(self, runs, version, *mentions):
		"""Every contradiction is about this twophase version, the reason names `mentions`, and the table keeps its bytes."""
		if not os.path.exists(self.path("targets.tsv")):
			self.commit(twophase_full())
		committed = self.read("targets.tsv")
		done = self.bench(runs)
		self.assertEqual(done.returncode, 1, done.stdout + done.stderr)
		found = [x for x in done.stdout.splitlines() if x.startswith("CONTRADICTION ")]
		self.assertTrue(found, done.stdout)
		prefix = f"CONTRADICTION twophase {version}: "
		self.assertEqual([x for x in found if not x.startswith(prefix)], [])
		reasons = "\n".join(x.removeprefix(prefix) for x in found)
		for mention in mentions:
			self.assertIn(mention.lower(), reasons.lower())
		written = self.bench(runs, "--write")
		self.assertEqual(written.returncode, 1, written.stdout + written.stderr)
		self.assertEqual(self.read("targets.tsv"), committed)
		return done.stdout.splitlines()

	def assert_cannot_run(self, runs, mention):
		committed = self.read("targets.tsv") if os.path.exists(self.path("targets.tsv")) else None
		for flags in ([], ["--write"]):
			done = self.bench(runs, *flags)
			self.assertEqual(done.returncode, 2, done.stdout + done.stderr)
			self.assertIn(mention, done.stderr)
		if committed is not None:
			self.assertEqual(self.read("targets.tsv"), committed)


class Table(BenchTest):
	def test_every_run_refused_gives_no_full_verdict(self):
		self.commit(all_refused())
		self.assert_equal_table(all_refused(), ALL_REFUSED)

	def test_twophase_full_verdict_fills_every_cell(self):
		self.commit(twophase_full())
		self.assertEqual(self.read("targets.tsv"), "\t".join(COLUMNS) + "\n" + "".join(tsv(r) + "\n" for r in TABLE))
		self.assert_equal_table(twophase_full(), TWOPHASE_FULL)

	def test_an_edited_cell_prints_the_committed_and_the_measured_line(self):
		self.commit(twophase_full())
		measured = self.read("targets.tsv")
		edited = tsv("twophase reference pass 0 - 288 288 7 7 3 4 7 7 - - yes")
		self.replace(tsv(TABLE[0]), edited, "targets.tsv")
		done = self.bench(twophase_full())
		self.assertEqual(done.returncode, 1, done.stdout + done.stderr)
		self.assertEqual(done.stdout.splitlines(), ["committed " + edited, "measured " + tsv(TABLE[0]), *TWOPHASE_FULL])
		self.commit(twophase_full())
		self.assertEqual(self.read("targets.tsv"), measured)


class Counting(BenchTest):
	def test_an_omitted_invariant_leaves_3_of_4_properties(self):
		found = reference_pass()
		entry(found, "ResourceManager::Consistent")["status"] = "omitted"
		self.assertEqual(self.assert_counted(twophase_full(reference=run(found)))[0], twophase_line("no", 7, 3))

	def test_a_missing_invariant_leaves_3_of_4_properties(self):
		found = reference_pass()
		found["slice"].remove(entry(found, "ResourceManager::Consistent"))
		self.assertEqual(self.assert_counted(twophase_full(reference=run(found)))[0], twophase_line("no", 7, 3))

	def test_one_untranslated_postcondition_of_seven_drops_its_property(self):
		found = reference_pass()
		entry(found, "TransactionManager::commit::FollowsCommitRule")["status"] = "omitted"
		self.assertEqual(self.assert_counted(twophase_full(reference=run(found)))[0], twophase_line("no", 7, 3))
		self.assert_cells("twophase", "reference", postconditions="6", all_postconditions="7")

	def test_postcondition_cells_count_every_postcondition_of_the_slice(self):
		found = reference_pass()
		for name, status in (("prepare::Prepared", "translated"), ("chooseToAbort::AbortedInSilence", "omitted")):
			found["slice"].append({"kind": "postcondition", "element": "ResourceManager::" + name, "status": status})
		self.assertEqual(self.assert_counted(twophase_full(reference=run(found)))[0], twophase_line("yes", 7, 4))
		self.assert_cells("twophase", "reference", postconditions="8", all_postconditions="9", properties="4")

	def test_a_property_with_no_element_never_holds(self):
		runs = twophase_full()
		runs["allocator", "reference"] = run(passed("allocator", "reference", 1690))
		report = self.assert_counted(runs)
		self.assertEqual(report[1], "allocator: full verdict no, 4 of 4 called operations, 4 of 7 reference properties, pass / refused")
		self.assertEqual(report[-1], "1 of 6 models with a full verdict, 11 of 37 called operations, 8 of 39 reference properties")

	def test_violated_temporal_properties_of_a_faulty_version_count(self):
		runs = twophase_full()
		runs["allocator", "faulty"] = run(violation("allocator", "faulty", ["InfOftenSatisfied", "ClientsWillObtain"], "property_violated", 13))
		report = self.assert_counted(runs)
		self.assertEqual(report[1], "allocator: full verdict no, 0 of 4 called operations, 0 of 7 reference properties, refused / property_violated")
		self.assertEqual(report[-1], TWOPHASE_FULL[-1])
		self.assert_cells("allocator", "faulty", violated="ClientsWillObtain,InfOftenSatisfied", properties="2", full_verdict="yes")

	def test_a_deadlock_of_the_faulty_version_is_a_full_verdict(self):
		found = verdict("twophase", "deadlock", 11, steps=4, slice=slice_of("twophase", "faulty", "translated"))
		report = self.assert_counted(twophase_full(faulty=run(found)))
		self.assertEqual(report[0], twophase_line("yes", 7, 4, faulty="deadlock"))
		self.assert_cells("twophase", "faulty", exit="11", violated="-", properties="1", full_verdict="yes")

	def test_refusal_codes_are_sorted_and_distinct(self):
		found = refused("twophase", "reference")
		found["refusals"] = [{"code": c} for c in ("ENUM_TYPE", "EMPTY_SLICE", "ENUM_TYPE")]
		self.assert_counted(twophase_full(reference=run(found)))
		self.assert_cells("twophase", "reference", codes="EMPTY_SLICE,ENUM_TYPE")

	def test_a_partial_pass_on_a_smaller_graph_is_no_contradiction_and_gives_no_property(self):
		found = reference_pass() | {"outcome": "partial_pass", "exit_status": 3, "distinct_states": 100}
		self.assertEqual(self.assert_counted(twophase_full(reference=run(found)))[0], twophase_line("no", 7, 0, "partial_pass"))
		self.assert_cells("twophase", "reference", distinct="100", reference_distinct="288", postconditions="0", full_verdict="no")

	def test_a_complete_partial_pass_is_no_full_verdict(self):
		found = reference_pass() | {"outcome": "partial_pass", "exit_status": 3}
		self.assertEqual(self.assert_counted(twophase_full(reference=run(found)))[0], twophase_line("no", 7, 4, "partial_pass"))

	def test_a_faulty_violation_that_names_no_property_is_no_full_verdict(self):
		report = self.assert_counted(twophase_full(faulty=run(violation("twophase", "faulty", []))))
		self.assertEqual(report[0], twophase_line("no", 7, 4))
		self.assert_cells("twophase", "faulty", violated="-", properties="0", full_verdict="no")

	def test_the_last_line_adds_the_reference_runs_only(self):
		found = passed("twophase", "faulty", 50) | {"outcome": "partial_pass", "exit_status": 3}
		report = self.assert_counted(twophase_full(faulty=run(found)))
		self.assertEqual(report[-1], "0 of 6 models with a full verdict, 7 of 37 called operations, 4 of 39 reference properties")
		self.assert_cells("twophase", "faulty", operations="6", reference_operations="6")

	def test_a_partial_pass_with_a_removed_calling_process_reaches_only_the_other_operations(self):
		found = reference_pass() | {"outcome": "partial_pass", "exit_status": 3}
		entry(found, "ResourceManager::run")["status"] = "removed"
		self.assertEqual(self.assert_counted(twophase_full(reference=run(found)))[0], twophase_line("no", 3, 4, "partial_pass"))

	def test_a_never_enabled_action_of_a_partial_pass_is_no_contradiction(self):
		found = reference_pass() | {"outcome": "partial_pass", "exit_status": 3, "never_enabled": ["ResourceManager::prepare"]}
		self.assertEqual(self.assert_counted(twophase_full(reference=run(found)))[0], twophase_line("no", 6, 4, "partial_pass"))

	def test_a_refusal_with_no_slice_is_judged(self):
		found = refused("twophase", "reference")
		del found["slice"]
		report = self.assert_counted(twophase_full(reference=run(found)))
		self.assertEqual(report[0], twophase_line("no", 0, 0, "refused"))
		self.assert_cells("twophase", "reference", operations="0", properties="0", postconditions="-", all_postconditions="-")

	def test_an_unlisted_operation_of_the_faulty_version_is_not_reached(self):
		found = passed("twophase", "faulty", 50) | {"outcome": "partial_pass", "exit_status": 3}
		found["slice"].remove(entry(found, "ResourceManager::prepare"))
		self.assert_counted(twophase_full(faulty=run(found)))
		self.assert_cells("twophase", "faulty", operations="5", reference_operations="6")

	def test_a_timeout_is_no_contradiction(self):
		report = self.assert_counted(twophase_full(reference=(None, None)))
		self.assertEqual(report[0], twophase_line("no", 0, 0, "timeout"))
		self.assert_cells("twophase", "reference", outcome="timeout", exit="-", codes="-", distinct="-", violated="-", full_verdict="no")


class Contradictions(BenchTest):
	def test_a_wrong_state_count(self):
		found = reference_pass() | {"distinct_states": 287}
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "287")
		self.assertIn(twophase_line("no", 7, 0), lines)

	def test_a_changed_distinct_count_in_the_reference(self):
		self.commit(twophase_full())
		self.replace("reference\tstates\tdistinct\t288", "reference\tstates\tdistinct\t289", "references", "twophase", "expected.tsv")
		lines = self.assert_contradiction(twophase_full(), "reference", "289")
		self.assertIn(twophase_line("no", 7, 0), lines)

	def test_a_pass_with_refusals(self):
		found = reference_pass() | {"refusals": [{"code": "ENUM_TYPE"}]}
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "refus")
		self.assertIn(twophase_line("no", 7, 4), lines)

	def test_a_pass_with_exit_status_4(self):
		found = reference_pass() | {"exit_status": 4}
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "exit")
		self.assertIn(twophase_line("no", 7, 4), lines)

	def test_a_refusal_with_exit_status_0(self):
		found = refused("twophase", "reference") | {"exit_status": 0}
		self.assert_contradiction(twophase_full(reference=run(found)), "reference", "exit")

	def test_a_refusal_with_exit_status_12(self):
		found = refused("twophase", "reference") | {"exit_status": 12}
		self.assert_contradiction(twophase_full(reference=run(found)), "reference", "exit")

	def test_an_unknown_outcome(self):
		found = refused("twophase", "reference") | {"outcome": "out_of_memory"}
		self.assert_contradiction(twophase_full(reference=run(found)), "reference", "out_of_memory")

	def test_a_pass_that_names_a_violated_property(self):
		found = reference_pass() | {"violated": ["TPTypeOK"]}
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "violated")
		self.assertIn(twophase_line("no", 7, 4), lines)

	def test_a_partial_pass_that_names_a_violated_property(self):
		found = reference_pass() | {"outcome": "partial_pass", "exit_status": 3, "violated": ["TPTypeOK"]}
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "violated")
		self.assertIn(twophase_line("no", 7, 4, "partial_pass"), lines)

	def test_a_pass_with_no_slice(self):
		found = reference_pass()
		del found["slice"]
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "slice")
		self.assertIn(twophase_line("no", 0, 0), lines)

	def test_a_process_exit_that_differs_from_the_verdict_file(self):
		lines = self.assert_contradiction(twophase_full(reference=run(reference_pass(), 139)), "reference", "139")
		self.assertIn(twophase_line("no", 7, 4), lines)

	def test_a_pass_that_explored_only_the_initial_states(self):
		found = reference_pass() | {"initial_states": 288}
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "initial")
		self.assertIn(twophase_line("no", 0, 0), lines)

	def test_a_partial_pass_that_explored_only_the_initial_states(self):
		found = reference_pass() | {"outcome": "partial_pass", "exit_status": 3, "initial_states": 288}
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "initial")
		self.assertIn(twophase_line("no", 0, 0, "partial_pass"), lines)

	def test_a_pass_with_no_state_count(self):
		found = reference_pass()
		del found["distinct_states"]
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "distinct")
		self.assertIn(twophase_line("no", 0, 0), lines)

	def test_a_violated_invariant_that_holds_in_the_reference(self):
		found = violation("twophase", "reference", ["TPTypeOK"])
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "TPTypeOK")
		self.assertIn(twophase_line("no", 0, 0, "invariant_violated"), lines)

	def test_a_deadlock_of_the_reference_version(self):
		found = verdict("twophase", "deadlock", 11, steps=4, slice=slice_of("twophase", "reference", "translated"))
		self.assert_contradiction(twophase_full(reference=run(found)), "reference", "NoDeadlock")

	def test_a_violated_property_that_holds_in_the_faulty_reference(self):
		found = violation("twophase", "faulty", ["Consistent"], "property_violated", 13)
		lines = self.assert_contradiction(twophase_full(faulty=run(found)), "faulty", "Consistent")
		self.assertIn(twophase_line("no", 7, 4, faulty="property_violated"), lines)

	def test_a_violated_name_that_is_no_reference_property(self):
		found = violation("twophase", "faulty", ["Bogus"])
		lines = self.assert_contradiction(twophase_full(faulty=run(found)), "faulty", "Bogus")
		self.assertIn(twophase_line("no", 7, 4), lines)

	def test_a_faulty_version_that_passes(self):
		found = passed("twophase", "faulty", FAULTY_DISTINCT)
		found["never_enabled"] = ["ResourceManager::rcvAbortMsg"]
		lines = self.assert_contradiction(twophase_full(faulty=run(found)), "faulty", "NoDeadlock")
		self.assertIn(twophase_line("no", 7, 4, faulty="pass"), lines)
		self.assertEqual([x for x in lines if x.startswith("CONTRADICTION") and "RMRcvAbortMsg" in x], [])
		self.assertIn("measured " + tsv("twophase faulty pass 0 - 72 72 5 6 3 4 6 6 - NoDeadlock no"), lines)

	def test_a_reached_action_that_the_reference_never_takes(self):
		found = passed("twophase", "faulty", FAULTY_DISTINCT)
		self.assert_contradiction(twophase_full(faulty=run(found)), "faulty", "RMRcvAbortMsg")

	def test_a_never_enabled_action_that_the_reference_takes(self):
		found = reference_pass() | {"never_enabled": ["ResourceManager::prepare"]}
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "RMPrepare")
		self.assertIn(twophase_line("no", 6, 4), lines)

	def test_a_pass_with_a_removed_calling_process(self):
		found = reference_pass()
		entry(found, "ResourceManager::run")["status"] = "removed"
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "removed")
		self.assertIn(twophase_line("no", 3, 4), lines)

	def test_a_pass_with_a_removed_invariant(self):
		found = reference_pass()
		entry(found, "ResourceManager::Consistent")["status"] = "removed"
		lines = self.assert_contradiction(twophase_full(reference=run(found)), "reference", "removed")
		self.assertIn(twophase_line("no", 7, 3), lines)

	def test_a_missing_verdict_file(self):
		lines = self.assert_contradiction(twophase_full(reference=(None, 0)), "reference", "verdict")
		self.assertEqual(lines[-1], "0 of 6 models with a full verdict, 0 of 37 called operations, 0 of 39 reference properties")

	def test_an_unreadable_verdict_file(self):
		self.assert_contradiction(twophase_full(reference=('{"schema": 1, "outc', 0)), "reference", "verdict")


class CannotRun(BenchTest):
	def setUp(self):
		super().setUp()
		self.commit(twophase_full())

	def test_a_toml_element_that_the_slice_does_not_list(self):
		found = reference_pass()
		found["slice"].remove(entry(found, "TransactionManager::abort"))
		self.assert_cannot_run(twophase_full(reference=run(found)), "TransactionManager::abort")

	def test_a_reference_action_with_no_toml_line(self):
		line = 'TMAbort = ["TransactionManager::abort", "TransactionManager::run"]\n'
		self.replace(line, "", "targets.toml")
		self.assert_cannot_run(twophase_full(), "TMAbort")

	def test_a_toml_line_with_no_reference_action(self):
		self.replace("[twophase.operations]\n", '[twophase.operations]\nBogus = ["TransactionManager::run"]\n', "targets.toml")
		self.assert_cannot_run(twophase_full(), "Bogus")

	def test_a_missing_reference(self):
		os.remove(self.path("references", "order", "expected.tsv"))
		self.assert_cannot_run(twophase_full(), "expected.tsv")

	def test_a_missing_run_folder_is_not_a_timeout(self):
		runs = twophase_full()
		del runs["order", "faulty"]
		self.assert_cannot_run(runs, "order-faulty")

	def test_a_missing_committed_table(self):
		os.remove(self.path("targets.tsv"))
		done = self.bench(twophase_full())
		self.assertEqual(done.returncode, 2, done.stdout + done.stderr)
		self.assertIn("targets.tsv", done.stderr)


if __name__ == "__main__":
	unittest.main()
