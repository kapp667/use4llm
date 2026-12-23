"""What an import brings in: the models and the judge of the scopes `elements`, `twice` and `names`.

`imports_check.py` runs this module. A case is a main model that imports. Its reference is one file that declares the
same elements and imports nothing. The real USE shell gives both the same objects and the same commands. The answers
must be equal, after the invariants of classes that cannot have an instance are taken out of the reference. A case can
also be a model that USE must refuse, with the text of the refusal.

The library `Lib` has two constants K and L, and two classes A and B. Each combination of these relations is one library:
    A < B or not            A creates B in an operation, or not
    an association R, whose end at B is mandatory, or not
    A has no invariant, one that reads no constant, or one that reads K
    B has no invariant, one that reads no constant, or one that reads K
    an assume that reads K and L, or not
The scope `elements` imports the library in each form. In `twice`, two imports reach it. In `names`, two files declare
an enumeration, a data type, a class, an association or a constant of one name.
"""

import collections
import itertools
import os
import re

Library = collections.namedtuple("Library", "sub makes linked inv_a inv_b assume")
LIBRARIES = [Library(*c) for c in itertools.product(
	(False, True), (False, True), (False, True), ("none", "plain", "constant"), ("none", "plain", "constant"), (False, True))]

# One case. `files` maps a file name to its text, and `main` is the file to open. `steps` is a list of (key, command).
# `want` is None when the model loads, else a pattern that the refusal must match. `reference` is the key of the
# reference case, None for a reference. `alive` holds the classes that can have an instance, None for all. `known` holds
# the constants that came in, None when the case does not check them.
Case = collections.namedtuple("Case", "what files main steps want reference alive known")


def describe(lib):
	parts = ["A < B" if lib.sub else "", "A creates B" if lib.makes else "", "R" if lib.linked else "",
		"" if lib.inv_a == "none" else "%s invariant of A" % lib.inv_a,
		"" if lib.inv_b == "none" else "%s invariant of B" % lib.inv_b, "assume" if lib.assume else ""]
	return ", ".join(p for p in parts if p) or "two plain classes"


def declarations(lib):
	"""The library after its `model` line, in two parts: a class can stand between them."""
	link = "    insert (self, b) into R;\n" if lib.linked else ""
	head = "constants\n  K : Integer\n  L : Integer\nclass B\nattributes\n  m : Integer\nend\n"
	head += "class A%s\nattributes\n  n : Integer\noperations\n" % (" < B" if lib.sub else "")
	head += "  put(b : B, m : Integer)\n  begin\n    b.m := m;\n  end\n"
	if lib.linked:
		head += "  links() : Integer = self.b->size()\n  tie(b : B)\n  begin\n%s  end\n" % link
	if lib.makes:
		head += "  mk(m : Integer)\n  begin\n    declare b : B;\n    b := new B;\n    b.m := m;\n%s  end\n" % link
	head += "end\n"
	tail = "association R between\n  A[*] role a\n  B[1..*] role b\nend\n" if lib.linked else ""
	tail += "assume small: K < L\n" if lib.assume else ""
	bound = {"plain": "0", "constant": "K"}
	invariants = ["context %s inv %s: self.%s > %s\n" % (c, i, a, bound[kind]) for c, i, a, kind in
		(("A", "big", "n", lib.inv_a), ("B", "pos", "m", lib.inv_b)) if kind != "none"]
	return head, tail + ("constraints\n" + "".join(invariants) if invariants else "")


def can_live(lib, named):
	"""The classes that can have an instance: the named ones, their superclasses and what their operations create."""
	return set(named) | ({"B"} if "A" in named and (lib.sub or lib.makes) else set())


def constants_in(lib, alive, everything):
	"""The constants that must come in: those that a live class reads, and those that share an assume with one."""
	read = everything or "constant" in [k for c, k in (("A", lib.inv_a), ("B", lib.inv_b)) if c in alive]
	return (["K", "L"] if everything or lib.assume else ["K"]) if read else []


def constant_steps(lib, known):
	steps = [("unset", "?1")]
	if lib.assume and known:
		steps.append(("false assume", "constants K = 12, L = 10"))
	values = {"K": "K = 3", "L": "L = 10"}
	return steps + [("values", "constants " + ", ".join(values[k] for k in known or ["K"]))]


def numbered(steps):
	return [("%d" % i, step) for i, step in enumerate(steps)]


def bad(kind):
	"""A value that breaks an invariant of this kind. Only an invariant that reads K = 3 refuses 2."""
	return 2 if kind == "constant" else -5


# --- the scope `elements`: one library, each form of import

def element_steps(lib, named, prefix, link_by_name):
	a, b = "A" in named, "B" in named
	steps = []
	if a:
		steps += ["!create a : %sA" % prefix, "!a.n := 5"] + (["!a.m := 5"] if lib.sub else [])
	if b:
		steps += ["!create b : %sB" % prefix, "!b.m := 5"]
	steps.append("check")
	for var, attr, kind, there in (("a", "n", lib.inv_a, a), ("a", "m", lib.inv_b, a and lib.sub), ("b", "m", lib.inv_b, b)):
		if there:
			steps += ["!%s.%s := %d" % (var, attr, bad(kind)), "check", "!%s.%s := 5" % (var, attr)]
	if a and lib.linked:
		steps.append("?a.links()")
		if b:
			steps += ["!a.tie(b)", "?a.links()", "?a.b", "?b.a", "check"]
		if link_by_name:
			steps += ["!delete (a, b) from R", "?a.b", "?b.a", "check", "!insert (a, b) into R", "?a.b", "?b.a", "check"]
	elif b and lib.linked:
		steps.append("?b.a")
	if a and lib.makes:
		steps.append("!a.mk(%d)" % bad(lib.inv_b))
		steps += ["?a.links()"] if lib.linked else []
		steps.append("check")
	return numbered(steps)


def elements():
	for n, lib in enumerate(LIBRARIES):
		head, tail = declarations(lib)
		library = {"l%d/lib.use" % n: "model Lib\n" + head + tail}
		names = ["A", "B"] + (["R"] if lib.linked else [])
		subsets = [s for k in range(1, len(names) + 1) for s in itertools.combinations(names, k)]
		for named in (("A",), ("B",), ("A", "B")):
			for by_name in ((False, True) if lib.linked and len(named) == 2 else (False,)):
				yield (n, named, by_name), Case("%s; the reference" % describe(lib), library, "l%d/lib.use" % n,
					constant_steps(lib, ["K", "L"]) + element_steps(lib, named, "", by_name), None, None, None, ["K", "L"])
		for form in ("list", "qualified", "second level"):
			for s in subsets:
				yield from element_case(n, lib, library, form, s)
		yield from element_case(n, lib, library, "star", tuple(names))
		yield from element_case(n, lib, library, "second level star", tuple(names))


def element_case(n, lib, library, form, names):
	star, second = form.endswith("star"), form.startswith("second")
	symbols = "*" if star else "{%s}" % ", ".join("Lib#" + s if form == "qualified" else s for s in names)
	file = "l%d/%s-%s" % (n, form.replace(" ", "-"), "".join(names))
	what = '%s; import %s%s' % (describe(lib), symbols, " at the second level" if second else "")
	inner = 'import %s from "lib.use"\nmodel %s\nclass %s\nend\n' % ((symbols,) + (("Mid", "M") if second else ("Main", "Z")))
	files = {file + ".use": inner}
	if second:
		files = {file + "-mid.use": inner, file + ".use": 'import %s from "%s-mid.use"\nmodel Main\nclass Z\nend\n'
			% ("*" if star else "M", os.path.basename(file))}
	files.update(library)
	missing = [c for c in ("A", "B") if c not in names] if "R" in names else []
	if missing:
		want = r"Could not import `R' from model Lib: its association end `(%s)' is not imported\." % "|".join(missing)
		if second:
			want += r"[\s\S]*Could not import model at specified file path: \S+-mid\.use\. The imported model has errors\."
		yield None, Case(what, files, file + ".use", [], want, None, None, None)
		return
	classes = tuple(c for c in names if c != "R")
	by_name = "R" in names and not second  # the shell cannot write the name of an association with its model
	alive = can_live(lib, classes)
	known = constants_in(lib, alive, star)
	prefix = "Lib#" if second or form == "qualified" else ""
	yield None, Case(what, files, file + ".use", constant_steps(lib, known) + element_steps(lib, classes, prefix, by_name),
		None, (n, classes, by_name), alive, known)


# --- the scope `twice`: two imports reach one file

def holder(name, cls):
	"""A class whose attribute v holds an object of class cls, and code that is compiled with its file."""
	return ("class %s\nattributes\n  v : %s\noperations\n  mk()\n  begin\n    self.v := new %s;\n  end\n"
		"  knows(o : OclAny) : Boolean = o.oclIsTypeOf(%s)\n  count() : Integer = %s.allInstances()->size()\nend\n"
		% (name, cls, cls, cls, cls))


def twice_steps(lib, x, y):
	steps = ["!create x : X", "!create y : Y", "!x.mk()", "!y.mk()"]
	kinds = {"n": lib.inv_a, "m": lib.inv_b}
	held = [(v, attr) for v, cls in (("x", x), ("y", y)) for attr in (["n"] + (["m"] if lib.sub else []) if cls == "A" else ["m"])]
	steps += ["!%s.v.%s := 5" % h for h in held] + ["check"]
	for v, attr in held:
		steps += ["!%s.v.%s := %d" % (v, attr, bad(kinds[attr])), "check", "!%s.v.%s := 5" % (v, attr)]
	steps += ["?x.knows(y.v)", "?y.knows(x.v)", "?x.count()", "?y.count()", "?x.v = y.v"]
	for p, q, p_cls, q_cls in (("x", "y", x, y), ("y", "x", y, x)):
		if p_cls == "A" and (q_cls == "B" or lib.sub):
			steps += ["!%s.v.put(%s.v, %d)" % (p, q, bad(lib.inv_b)), "?%s.v.m" % q, "check", "!%s.v.put(%s.v, 5)" % (p, q)]
			if lib.linked:
				steps += ["!%s.v.tie(%s.v)" % (p, q), "?%s.v.links()" % p, "?%s.v.b" % p, "?%s.v.a" % q, "check"]
		if p_cls == "A" and lib.makes:
			steps += ["!%s.v.mk(%d)" % (p, bad(lib.inv_b)), "check"]
	return numbered(steps)


def twice():
	pairs = [("A", "A"), ("A", "B"), ("B", "A"), ("AB", "AB"), ("*", "*")]
	for n, lib in enumerate(LIBRARIES):
		head, tail = declarations(lib)
		library = {"t%d/lib.use" % n: "model Lib\n" + head + tail}
		seen = set()
		for one, two in pairs:
			x, y = ("B" if s == "B" else "A" for s in (one, two))
			if (x, y) not in seen:
				seen.add((x, y))
				yield (n, x, y), Case("%s; the reference" % describe(lib), {"t%d/one-%s%s.use" % (n, x, y): "model One\n" + head + holder("X", x)
					+ holder("Y", y) + tail}, "t%d/one-%s%s.use" % (n, x, y), constant_steps(lib, ["K", "L"]) + twice_steps(lib, x, y),
					None, None, None, ["K", "L"])
			alive = can_live(lib, {"A", "B"} if "*" in (one, two) else set(one + two))
			lists = [s if s == "*" else "{%s}" % ", ".join(s) for s in (one, two)]
			for direct in (False, True):
				file = "t%d/%s-%s%s" % (n, "direct" if direct else "both", one, two)
				file = file.replace("*", "s")
				base = os.path.basename(file)
				# The second import writes the path of the library in another way.
				files = {file + "-y.use": 'import %s from "../t%d/lib"\nmodel Fy\n%s' % (lists[1], n, holder("Y", y))}
				if direct:
					main = 'import %s from "lib.use"\nimport Y from "%s-y.use"\nmodel Main\n%s' % (lists[0], base, holder("X", x))
				else:
					files[file + "-x.use"] = 'import %s from "lib.use"\nmodel Fx\n%s' % (lists[0], holder("X", x))
					main = 'import X from "%s-x.use"\nimport Y from "%s-y.use"\nmodel Main\nclass Z\nend\n' % (base, base)
				files[file + ".use"] = main
				files.update(library)
				known = constants_in(lib, alive, direct and one == "*")
				what = "%s; %s: X imports %s, Y imports %s" % (describe(lib), "the main model holds X" if direct else "X and Y in two files", *lists)
				yield None, Case(what, files, file + ".use", constant_steps(lib, known) + twice_steps(lib, x, y), None, (n, x, y), alive, known)


# --- the scope `names`: two files declare one name

# A kind is its declaration, what follows the classes, the type of an attribute that holds a value, and a value.
KINDS = {
	"enumeration": ("enum Hue { red, blue }\n", "", "Hue", "Hue::red"),
	"data type": ("dataType Hue\noperations\n  Hue(x : Integer)\nend\n", "", "Hue", "Hue(4)"),
	"class": ("class Hue\nattributes\n  n : Integer init: 1\nend\n",
		"association HasHue between\n  Hue[*] role user\n  Hue[1] role used\nend\nconstraints\ncontext Hue inv big: self.n > 5\n", "Hue", "new Hue"),
	"constant": ("constants\n  Hue : Integer\n", "", "Integer", "Hue"),
}
# How the main model reaches the file of P and the file of Q: the import names the class, or the class and Hue, or is
# `*`, or an import of an import names the class. In "own" the main model declares the class and Hue itself.
REACHES = [("class", "class"), ("class and Hue", "class"), ("*", "class"), ("second level", "second level"), ("class", "second level"),
	("class", "own"), ("second level", "own")]


def named_part(cls, kind, name):
	head, tail, typ, value = KINDS[kind]
	text = head + "class %s\nattributes\n  v : %s\noperations\n  mk()\n  begin\n    self.v := %s;\n  end\n" % (cls, typ, value)
	text += "  has(o : OclAny) : Boolean = o.oclIsTypeOf(%s)\nend\n%s" % (typ, tail)
	return text.replace("Hue", name)


def two_files(folder, parts, lists, reach):
	"""The files of a main model that reaches part k with the import list `lists[k]`, and the prefix of its names there."""
	files, imports, own, prefixes = {}, "", "class Z\nend\n", []
	for m, part, symbols, how in zip("ab", parts, lists, reach):
		prefixes.append("L%s#" % m if how != "own" and (how == "second level" or "#" in symbols) else "")
		if how == "own":
			own = part
			continue
		files["%s/%s.use" % (folder, m)] = "model L%s\n%s" % (m, part)
		line = 'import %s from "%s.use"\n' % (symbols, m)
		if how == "second level":
			files["%s/m%s.use" % (folder, m)] = "%smodel M%s\nclass Y%s\nend\n" % (line, m, m)
			line = 'import Y%s from "m%s.use"\n' % (m, m)
		imports += line
	files[folder + "/main.use"] = imports + "model Main\n" + own
	return files, prefixes


def names():
	pairs = list(itertools.product(("enumeration", "data type", "class"), repeat=2)) + [("constant", "constant")]
	for p, q in pairs:
		folder = "%s-%s" % (p.replace(" ", ""), q.replace(" ", ""))
		# Values of the two sides stay out of one set: a data type value and an object in one set stop USE, also in a
		# model of one file.
		steps = ["!create p : %sP", "!create q : %sQ", "!p.mk()", "!q.mk()", "?p.v = q.v", "?Set{p.v}->includes(q.v)",
			"?p.has(p.v)", "?p.has(q.v)", "?q.has(p.v)", "check", "!p.v := q.v", "check"]
		values = ["constants Hue = 3, Huf = 3"] if p == "constant" else []
		what = "%s and %s" % (p, q)
		yield (p, q), Case(what + "; the reference", {folder + "/one.use": "model One\n" + named_part("P", p, "Hue") + named_part("Q", q, "Huf")},
			folder + "/one.use", numbered(values + [s.replace("%s", "") for s in steps]), None, None, None, None)
		for r, reach in enumerate(REACHES):
			if p == "constant" and reach[0] == "class and Hue":
				continue  # no import list can name a constant
			here = "%s/%d" % (folder, r)
			first = {"class and Hue": "{P, Hue}", "*": "*"}.get(reach[0], "{P}")
			files, prefixes = two_files(here, (named_part("P", p, "Hue"), named_part("Q", q, "Hue")), (first, "{Q}"), reach)
			where = "%s; P by %s, Q by %s" % ((what,) + reach)
			if p != q or p == "class":
				given = [s % x if "%s" in s else s for s, x in zip(steps, prefixes + [""] * len(steps))]
				yield None, Case(where, files, here + "/main.use", numbered(given), None, (p, q), None, None)
				continue
			if p != "constant":
				want = r"Two models declare the type `Hue': La and %s\." % ("Main" if reach[1] == "own" else "Lb")
			elif reach[1] == "own":
				want = r"Constant `Hue' is already declared in an imported model\."
			else:
				want = r"Two imported models declare the constant `Hue': La and Lb\."
			yield None, Case(where, files, here + "/main.use", [], want, None, None, None)
	yield from linked_names()


def linked_part(m, name):
	"""Two classes and an association. `name` starts the name of each. m is the multiplicity at the second class."""
	return ("class {0}B\nend\nclass {0}A\noperations\n  tie(b : {0}B)\n  begin\n    insert (self, b) into {0}R;\n  end\nend\n"
		"association {0}R between\n  {0}A[*] role a\n  {0}B[{1}] role b\nend\n").format(name, m)


def linked_steps(prefixes):
	steps = ["!create %s%d : %s%s" % (v, i + 1, prefix, c) for i, prefix in enumerate(prefixes) for v, c in ("aA", "bB", "cB")] + ["check"]
	# The last two calls give an object of one file to the code of the other.
	for one, two in (("a1", "b1"), ("a2", "b2"), ("a2", "c2"), ("a1", "c1"), ("a1", "b2"), ("a2", "b1")):
		steps += ["!%s.tie(%s)" % (one, two), "check", "?a1.b", "?a2.b", "?b1.a", "?c1.a", "?b2.a", "?c2.a"]
	return numbered(steps)


def linked_names():
	"""Two files declare two classes and an association of the same names. The objects of both files get links."""
	reaches = [("qualified", "qualified"), ("second level", "second level"), ("qualified", "second level"), ("qualified", "own"), ("second level", "own")]
	lists = ["{L%s#HueA, L%s#HueB, L%s#HueR}" % (m, m, m) for m in "ab"]
	for m1, m2 in itertools.product(("0..1", "1", "2..*"), repeat=2):
		folder = "links-%s-%s" % (m1.replace("*", "n"), m2.replace("*", "n"))
		what = "associations with [%s] and [%s]" % (m1, m2)
		yield (m1, m2), Case(what + "; the reference", {folder + "/one.use": "model One\n" + linked_part(m1, "Hue") + linked_part(m2, "Huf")},
			folder + "/one.use", linked_steps(["Hue", "Huf"]), None, None, None, None)
		for r, reach in enumerate(reaches):
			here = "%s/%d" % (folder, r)
			files, prefixes = two_files(here, (linked_part(m1, "Hue"), linked_part(m2, "Hue")), lists, reach)
			yield None, Case("%s; the first %s, the second %s" % ((what,) + reach), files, here + "/main.use",
				linked_steps([x + "Hue" for x in prefixes]), None, (m1, m2), None, None)


SCOPES = {"elements": elements, "twice": twice, "names": names}


# --- the judge

def plain(answer):
	"""An answer without timings, positions and the names of the files that declare an element."""
	answer = re.sub(r"\b(Lib|La|Lb)#", "", answer.replace("Huf", "Hue"))
	answer = re.sub(r"(?<=Hue)\d+| in [0-9.,]+m?s|<input>:\S+", "", answer)
	return "\n".join(sorted(line for line in answer.split("\n") if line and not line.startswith("checked structure")))


def verdict(answer, alive):
	"""What `check` says: each invariant with its result, the structure violations, and the counts of the last line."""
	invariants = sorted(re.findall(r"^checking invariant \(\d+\) `(\S+)': (.*)$", answer, re.M))
	counted = re.search(r"^checked (\d+) invariants? in \S+ (\d+) failures?(?:, (\d+) structure violations?)?\.$", answer, re.M)
	if counted is None:
		return "no verdict: " + answer.strip()
	counts = [int(c or 0) for c in counted.groups()]
	if alive is not None:
		dead = [i for i in invariants if i[0].split("::")[0] not in alive]
		invariants = [i for i in invariants if i not in dead]
		counts[0] -= len(dead)
		counts[1] -= len([i for i in dead if i[1] != "OK."])
	structure = re.findall(r"^Multiplicity constraint violation in association `\S+':\n.*\n.*$", answer, re.M)
	return invariants, sorted(plain(s) for s in structure), counts


def judge(case, opened, answers, reference):
	"""The findings of one case. The reference is judged alone: it must load and give an answer to each command."""
	loads = re.search(r"^Model \w+ \(", opened, re.M) is not None
	if case.want is not None:
		if loads:
			return ["the model loads, expected a refusal: %s" % case.want]
		return [] if re.search(case.want, opened) else ["the refusal does not say what is missing: %s" % opened.strip()]
	if not loads:
		return ["the model is refused: %s" % opened.strip()]
	found = []
	if case.known is not None:
		want = "Error: The model constants %s have no values." % ", ".join(case.known) if case.known else "-> 1 : Integer"
		if want not in answers["unset"]:
			found.append("before `constants', `?1' prints %r, expected %r" % (answers["unset"].strip(), want))
		want = "" if case.known else "Error: The model declares no constants."
		if answers["values"].strip() != want:
			found.append("`constants' prints %r, expected %r" % (answers["values"].strip(), want))
	for key, command in case.steps:
		answer = answers[key]
		if "INTERNAL ERROR" in answer or "N/A" in answer:
			found.append("`%s' prints %s" % (command, answer.strip().split("\n")[0]))
		if key in ("unset", "values") or reference is None:
			continue
		if command == "check" and case.alive is not None:
			got, want = verdict(answer, None), verdict(reference[key], case.alive)
		else:
			got, want = plain(answer), plain(reference[key])
		if got != want:
			found.append("`%s' gives %s, expected %s" % (command, got or "nothing", want or "nothing"))
	return found


def run_scope(shell, folder, scope):
	"""The number of cases without the references, how many load, and the findings. A string when USE could not be run."""
	cases = list(SCOPES[scope]())
	script = []
	for _, case in cases:
		for name, text in case.files.items():
			path = os.path.join(folder, name)
			if not os.path.exists(path):
				os.makedirs(os.path.dirname(path), exist_ok=True)
				with open(path, "w", newline="\n") as f:
					f.write(text)
		script += ["open " + case.main] + [s for _, s in case.steps]
	text = shell(folder, script)
	if "USE version" not in text:
		return "USE did not start on scope %s: %s" % (scope, text[-500:])
	answers = re.split(r"^all\.cmd> .*\n", text, flags=re.MULTILINE)[1:]
	if len(answers) != len(script) + 1:
		return len(cases), 0, ["%s: USE answered %d of %d commands, then stopped" % (scope, len(answers), len(script))]
	references, found, count, loaded, at = {}, [], 0, 0, 0
	for key, case in cases:
		opened, given = answers[at], dict(zip((k for k, _ in case.steps), answers[at + 1:]))
		at += 1 + len(case.steps)
		if key is not None:
			references[key] = given
		else:
			count += 1
			loaded += re.search(r"^Model \w+ \(", opened, re.M) is not None
		reasons = judge(case, opened, given, references.get(case.reference))
		if reasons:
			found.append("%s/%s (%s): %s" % (scope, case.main, case.what, "; ".join(reasons[:2])))
	return count, loaded, found
