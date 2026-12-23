"""Checks every reserved word of the pinned tla2tools.jar as the name of each kind of element of a model.

Usage: python3 -I words_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR]

The words are read from the classes of the jar: the words of TLC's configuration file, and the words that SANY's lexer
does not read as an identifier or that SANY does not let a module define. For each kind of element, one model gives every
word to an element of that kind. SKILL.md has the table of the kinds that keep a word and of those that refuse it.
  kept     USE's `check` judges every invariant after the init operation and after the operations, and TLC judges the
           same invariants of the generated spec in the first and in the last state
  refused  `tla` refuses each element by name, and no other element
  model    `tla` refuses the name of a model when SANY of the same jar does not parse a module with that name, and
           for the two words that begin a fairness condition
A failure is one of:
  DIFFERS  TLC does not give USE's verdict in one of the two states
  REFUSED  the plugin refuses or leaves out an element whose name it has to keep
  ACCEPTED the plugin does not refuse an element whose name it cannot write
  STOPPED  TLC does not run the spec to its end
  NO RUN   USE does not run the model, or the plugin writes no spec
On a failure the check prints a model with one word only, when one word is enough to fail.
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor

# The words that begin a fairness condition of TLA+. The plugin refuses them as the name of a model, and no parameter
# takes them, see Known gaps in SKILL.md.
FAIRNESS = ("SF_", "WF_")
# Floors of the words read from the pinned jar: 22 configuration words and 59 words of TLA+.
FLOOR_CFG = 22
FLOOR_TLA = 55

# Prints "cfg W" for a word of the configuration file and "tla W" or "identifier W" for a word of the two tables of
# TLA+, by what SANY's lexer reads inside a specification.
PROBE = """
import java.io.StringReader;
import java.util.*;

public class Words {
	public static void main(String[] args) throws Exception {
		for (String w : (String[]) Class.forName("tlc2.tool.impl.ModelConfig").getField("ALL_KEYWORDS").get(null)) System.out.println("cfg " + w);
		TreeSet<String> words = new TreeSet<>();
		Class<?> constants = Class.forName("tla2sany.parser.TLAplusParserConstants");
		for (String image : (String[]) constants.getField("tokenImage").get(null))
			if (image.matches("\\"\\\\w+\\"")) words.add(image.substring(1, image.length() - 1));
		Class<?> symbols = Class.forName("tla2tex.BuiltInSymbols");
		symbols.getMethod("Initialize").invoke(null);
		var table = symbols.getDeclaredField("builtInHashTable");
		table.setAccessible(true);
		for (Object key : ((Map<?, ?>) table.get(null)).keySet()) if (key.toString().matches("\\\\w+")) words.add(key.toString());
		Class<?> stream = Class.forName("tla2sany.parser.SimpleCharStream");
		Class<?> lexer = Class.forName("tla2sany.parser.TLAplusParserTokenManager");
		int state = List.of((String[]) lexer.getField("lexStateNames").get(null)).indexOf("SPEC");
		for (String word : words) {
			Object chars = stream.getConstructor(java.io.Reader.class).newInstance(new StringReader(word));
			Object token = lexer.getMethod("getNextToken").invoke(lexer.getConstructor(stream, int.class).newInstance(chars, state));
			boolean identifier = token.getClass().getField("kind").getInt(token) == constants.getField("IDENTIFIER").getInt(null)
					&& word.equals(token.getClass().getField("image").get(token));
			System.out.println((identifier ? "identifier " : "tla ") + word);
		}
	}
}
"""


class Env:
    def __init__(self, home, tlc_jar, work):
        self.home, self.jar, self.work = home, tlc_jar, work

    def folder(self, name):
        path = os.path.join(self.work, name)
        shutil.rmtree(path, ignore_errors=True)
        os.makedirs(path)
        return path

    def java(self, args, cwd, timeout=200):
        r = subprocess.run(["java", "-XX:TieredStopAtLevel=1", "-Djava.io.tmpdir=" + cwd] + args, cwd=cwd,
                           stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, stdin=subprocess.DEVNULL,
                           timeout=timeout)
        return re.sub(r"Picked up.*\n", "", r.stdout)

    def use(self, folder, commands, model=None):
        with open(os.path.join(folder, "cmds"), "w", encoding="utf-8") as fh:
            fh.write(commands)
        args = ["-Xss64m", "-jar", os.path.join(self.home, "lib", "use-gui.jar"), "-H=" + self.home, "-nogui", "-nr"]
        args += [os.path.join(folder, model)] if model else []
        return self.java(args + [os.path.join(folder, "cmds")], folder)

    def sany(self, name, definition):
        """Whether SANY parses a module with this name and this one definition."""
        folder = self.folder(f"sany-{name}-{len(definition)}")
        with open(os.path.join(folder, name + ".tla"), "w", encoding="utf-8") as fh:
            fh.write(f"---- MODULE {name} ----\n{definition}\n====\n")
        r = subprocess.run(["java", "-XX:TieredStopAtLevel=1", "-cp", self.jar, "tla2sany.SANY", "-error-codes",
                            name + ".tla"], cwd=folder, capture_output=True, timeout=120)
        return r.returncode == 0


def read_words(env):
    """(the words of the configuration file, the words of TLA+ that no module can declare)."""
    folder = env.folder("words")
    with open(os.path.join(folder, "Words.java"), "w", encoding="utf-8") as fh:
        fh.write(PROBE)
    lines = [line.split() for line in env.java(["-cp", env.jar, "Words.java"], folder).splitlines()]
    cfg = sorted(w for k, w in lines if k == "cfg")
    tla = [w for k, w in lines if k == "tla"]
    # A built-in name reads as an identifier, and SANY still lets no module define it.
    tla += [w for k, w in lines if k == "identifier" and not env.sany("Defines", w + " == 1")]
    # `_` has no letter and is an operator of TLA+, not a word.
    return cfg, sorted(w for w in tla if re.search("[A-Za-z]", w))


def model_text(head="", attributes="", operations="", setup="", classes="", assocs="", invariants=(), name="M", tail=""):
    invs = "\n".join(f"context {cls} inv {inv}: {text}" for cls, inv, text in invariants)
    return f"""@tla(init="C::setup", invariants="every-state")
model {name}
{head}
@tla(objects="1")
class C
attributes
  total : Integer init: 0
{attributes}operations
  setup()
  begin
    self.total := 0{setup}
  end

{operations}end

{classes}{assocs}
constraints
{invs or "context C inv I0: true"}
{tail}"""


def once(body, params="", annotation="", declare=""):
    """One call of an operation, which runs once."""
    return (f'  @tla(calls="1"{annotation})\n  main({params})\n  begin\n{declare}    {body}\n  end\n'
            "    pre first: self.total = 0\n")


class Case:
    """One model: its text, the commands that bring USE to the two states, the action of TLC (None: the next-state
    action of the module)."""

    def __init__(self, text, calls=(), constants="", args="", action="C_main", ends=()):
        # ends holds (association, operator of its multiplicity invariant).
        self.text, self.constants, self.ends = text, constants, list(ends)
        self.calls = list(calls) if calls else [f"!c.main({args})"]
        self.action = action


# The kinds that keep a word: each builder gives every word of the list to one element of its kind.
def attribute(words):
    invs = [("C", f"I{i}a", f"self.{w} = {i}") for i, w in enumerate(words)]
    invs += [("C", f"I{i}b", f"self.{w} = {i + 1}") for i, w in enumerate(words)]
    body = ";\n    ".join(["self.total := 1"] + [f"self.{w} := self.{w} + 1" for w in words])
    return Case(model_text(attributes="".join(f"  {w} : Integer init: {i}\n" for i, w in enumerate(words)),
                           operations=once(body), invariants=invs))


def operation(words):
    """Each operation is one step, and its precondition orders the steps."""
    ops = "".join(f'  @tla(step="call")\n  {w}()\n  begin\n    self.total := self.total + 1\n  end\n'
                  f"    pre p{i}: self.total = {i}\n" for i, w in enumerate(words))
    invs = [("C", "I0", "self.total = 0"), ("C", "I1", f"self.total = {len(words)}")]
    return Case(model_text(operations=ops, invariants=invs), [f"!c.{w}()" for w in words], action=None)


def query(words):
    ops = "".join(f"  {w}(n : Integer) : Integer = n + {i}\n" for i, w in enumerate(words))
    invs = [("C", f"I{i}", f"self.{w}(self.total) = {i}") for i, w in enumerate(words)]
    return Case(model_text(operations=ops + once("self.total := 1"), invariants=invs))


def summed(words, term):
    """A body that adds one term for each word, and the invariants that read the sum before and after the call. The body
    is one assignment: TLC takes a time that doubles with each assignment that reads the attribute that it writes."""
    body = "self.total := " + " + ".join(term(i, w) for i, w in enumerate(words, 1))
    total = sum(i * i for i in range(1, len(words) + 1))
    return body, [("C", "Before", "self.total = 0"), ("C", "After", f"self.total = {total}")]


def parameter(words):
    body, invs = summed(words, lambda i, w: f"{w} * {i}")
    annotation = "".join(f', param_{w}="{i}"' for i, w in enumerate(words, 1))
    return Case(model_text(operations=once(body, ", ".join(f"{w} : Integer" for w in words), annotation),
                           invariants=invs), args=", ".join(str(i) for i in range(1, len(words) + 1)))


def local(words):
    body, invs = summed(words, lambda i, w: f"{w} * {i}")
    sets = ";\n    ".join(f"{w} := {i}" for i, w in enumerate(words, 1))
    declare = "    declare " + ", ".join(f"{w} : Integer" for w in words) + ";\n"
    return Case(model_text(operations=once(sets + ";\n    " + body, declare=declare), invariants=invs))


def iterator(words):
    body, invs = summed(words, lambda i, w: f"Set{{{i}}}->select({w} | {w} = {i})->size() * {i * i}")
    invs += [("C", f"I{i}", f"Set{{{i}, 0}}->exists({w} | {w} + self.total = {i})") for i, w in enumerate(words)]
    return Case(model_text(operations=once(body), invariants=invs))


def label(words):
    body = ";\n    ".join(f"label {w}: self.total := self.total + {i * i}" for i, w in enumerate(words, 1))
    total = sum(i * i for i in range(1, len(words) + 1))
    invs = [("C", "Before", "self.total = 0"), ("C", "After", f"self.total = {total}")]
    return Case(model_text(operations=once(body), invariants=invs))


def part(words):
    body, invs = summed(words, lambda i, w: f"Tuple{{{w} = {i}, other = 0}}.{w} * {i}")
    invs += [("C", f"I{i}", f"Tuple{{{w} = self.total}}.{w} = {i}") for i, w in enumerate(words)]
    return Case(model_text(operations=once(body), invariants=invs))


def linked(names):
    """Associations from C to one object of D, with one link for every other one, so that the multiplicity invariant of
    half of the ends fails. The plugin names that invariant after the association and the role. names holds, for each,
    (association, role of C, role of D)."""
    assocs = "".join(f"association {a} between\n  C[*] role {c}\n  D[1] role {d}\nend\n" for a, c, d in names)
    setup = ";\n    d := new D" + "".join(f";\n    insert (self, d) into {a}" for a, _, _ in names[::2])
    text = model_text(operations=once("self.total := 1"), classes='@tla(objects="1")\nclass D\nend\n', setup=setup,
                      assocs=assocs, invariants=[("C", "After", "self.total = 1")])
    return Case(text.replace("    self.total := 0;", "    declare d : D;\n    self.total := 0;"),
                ends=[(a, f"{a}_{d}_mult") for a, _, d in names])


def role(words):
    return linked([(f"A{i}", f"c{i}", w) for i, w in enumerate(words)])


def association(words):
    return linked([(w, f"c{i}", f"d{i}") for i, w in enumerate(words)])


def constant(words):
    head = "".join(f"constants {w} : Integer\n" for w in words)
    invs = [("C", f"I{i}a", f"{w} = {i}") for i, w in enumerate(words)]
    invs += [("C", f"I{i}b", f"self.total < {w}") for i, w in enumerate(words)]
    given = "constants " + ", ".join(f"{w} = {i}" for i, w in enumerate(words)) + "\n"
    return Case(model_text(head=head, operations=once("self.total := 1"), invariants=invs), constants=given)


def assume(words):
    head = "".join(f"assume {w}: 1 < 2\n" for w in words)
    return Case(model_text(head=head, operations=once("self.total := 1"), invariants=[("C", "I0", "self.total = 0")]))


def class_(words):
    classes = "".join(f'@tla(objects="1")\nclass {w}\nattributes\n  v : Integer init: {i}\nend\n' for i, w in enumerate(words))
    setup = "".join(f";\n    o{i} := new {w}" for i, w in enumerate(words))
    declare = "    declare " + ", ".join(f"o{i} : {w}" for i, w in enumerate(words)) + ";\n"
    invs = [(w, f"I{i}", f"self.v = {i}") for i, w in enumerate(words)]
    invs += [("C", "After", "self.total = 1")]
    return Case(model_text(operations=once("self.total := 1"), classes=classes, setup=setup, invariants=invs)
                .replace("    self.total := 0;", declare + "    self.total := 0;"))


# kind -> (builder, which words: "all" for every word, "cfg" for the configuration words that are no word of TLA+)
KEPT = {"attribute": (attribute, "all"), "operation": (operation, "all"), "query": (query, "all"),
        "parameter": (parameter, "parameter"), "local": (local, "all"), "iterator": (iterator, "all"), "label": (label, "all"),
        "tuple part": (part, "all"), "role": (role, "all"), "constant": (constant, "cfg"), "assume": (assume, "cfg"), "class": (class_, "cfg"),
        "association": (association, "cfg")}


def refused_invariant(words):
    return (model_text(invariants=[("C", w, "true") for w in words]), "", [f"C::{w}" for w in words])


def refused_constant(words):
    return (model_text(head="".join(f"constants {w} : Integer\n" for w in words)),
            "constants " + ", ".join(f"{w} = 1" for w in words) + "\n", list(words))


def refused_assume(words):
    return model_text(head="".join(f"assume {w}: 1 < 2\n" for w in words)), "", list(words)


def refused_class(words):
    classes = "".join(f'@tla(objects="1")\nclass {w}\nend\n' for w in words)
    return model_text(classes=classes), "", list(words)


def refused_association(words):
    assocs = "".join(f"association {w} between\n  C[*] role a{i}\n  C[*] role b{i}\nend\n" for i, w in enumerate(words))
    return model_text(assocs=assocs), "", list(words)


# kind -> (builder, which words: "all", or "tla" for the words of TLA+ alone)
REFUSED = {"invariant": (refused_invariant, "all"), "constant": (refused_constant, "tla"),
           "assume": (refused_assume, "tla"), "class": (refused_class, "tla"), "association": (refused_association, "tla")}


def verdicts(part_of_output):
    return {(c, i): v == "OK" for c, i, v in
            re.findall(r"checking invariant \(\d+\) `(\w+)::(\w+)':[^`]*?(OK|FAILED|N/A)", part_of_output)}


def judge_kept(env, kind, words):
    """(finding or None, invariants compared)."""
    case = KEPT[kind][0](words)
    folder = env.folder("kept-" + kind.replace(" ", "-"))
    with open(os.path.join(folder, "m.use"), "w", encoding="utf-8") as fh:
        fh.write(case.text)
    setup = f"{case.constants}!new C('c')\n!c.setup()\ncheck\n"
    used = env.use(folder, setup + "".join(c + "\n" for c in case.calls) + "check\n", "m.use")
    states = used.split("checking invariants...")[1:]
    if len(states) != 2 or not verdicts(states[0]) or "precondition" in used:
        return ("NO RUN", f"USE does not run the model: {used[-500:]}"), 0
    first, last = verdicts(states[0]), verdicts(states[1])
    for state, verdict in zip(used.split("checking structure...")[1:], (first, last)):
        broken = set(re.findall(r"association `(\w+)'", state.split("checking invariants...")[0]))
        verdict.update({("", operator): assoc not in broken for assoc, operator in case.ends})
    said = env.use(folder, f"{case.constants}tla {folder}/out\n", "m.use")
    module = os.path.join(folder, "out", "M.tla")
    if not os.path.exists(module) or "removed=none" not in said:
        lines = " | ".join(re.findall(r"tla: (?:slice )?(.*)", said))
        return ("REFUSED", lines[:400] or said[-400:]), 0
    with open(module, encoding="utf-8") as fh:
        spec = fh.read()
    with open(os.path.join(folder, "out", "M.cfg"), encoding="utf-8") as fh:
        cfg = re.split(r"\n(?=(?:SPECIFICATION|INIT|INVARIANT))", fh.read())[0]
    action = "Next"
    if case.action:
        found = re.search(rf"^((?:\d+_)?{case.action}_next) ==", spec, re.M)
        action = found.group(1) if found else "Next"
    names = [k for k in first if re.search(rf"^{k[1]} ==", spec, re.M)]
    if len(names) != len(first):
        return ("REFUSED", f"the spec has no operator for {sorted(set(first) - set(names))[:5]}"), 0
    row = ", ".join(inv for _, inv in names)
    with open(os.path.join(folder, "out", "Probe.tla"), "w", encoding="utf-8") as fh:
        fh.write(f'---- MODULE Probe ----\nEXTENDS M\nRow == PrintT(<<"ROW", TLCGet("level"), ENABLED {action}, {row}>>)\n'
                 "====\n")
    with open(os.path.join(folder, "out", "Probe.cfg"), "w", encoding="utf-8") as fh:
        fh.write(cfg + f"\nINIT Init\nNEXT {action}\nCHECK_DEADLOCK FALSE\nINVARIANT Row\n")
    out = env.java(["-Xss64m", "-XX:+UseSerialGC", "-cp", env.jar, "tlc2.TLC", "-workers", "1", "-metadir",
                    os.path.join(folder, "md"), "-config", "Probe.cfg", "Probe.tla"], os.path.join(folder, "out"))
    out = re.sub(r"\n[ \t]+", " ", out)
    if "No error has been found" not in out:
        why = " ".join(re.findall(r"(?:Error|\*\*\*): ?(.*(?:\n(?!Error).*){0,3})", out))
        return ("STOPPED", why[:500].replace("\n", " ") or out[-500:]), 0
    rows = [[x.strip() for x in r.split(",")] for r in re.findall(r'<<\s*"ROW",\s*(.*?)\s*>>', out)]
    begin = [r for r in rows if r[0] == "1"]
    end = [r for r in rows if r[1] == "FALSE"]
    if len(begin) != 1 or len(end) != 1:
        return ("DIFFERS", f"TLC has {len(begin)} first and {len(end)} last states, USE one of each"), 0
    for where, use_side, tlc_side in (("first", first, begin[0]), ("last", last, end[0])):
        wrong = [f"{c}::{i} USE {use_side[c, i]} TLC {v}" for (c, i), v in zip(names, tlc_side[2:])
                 if v != ("TRUE" if use_side[c, i] else "FALSE")]
        if wrong:
            return ("DIFFERS", f"{where} state: " + "; ".join(wrong[:5])), 0
    return None, 2 * len(names)


def judge_refused(env, kind, words):
    """(finding or None, elements refused)."""
    text, constants, elements = REFUSED[kind][0](words)
    folder = env.folder("refused-" + kind)
    with open(os.path.join(folder, "m.use"), "w", encoding="utf-8") as fh:
        fh.write(text)
    said = env.use(folder, f"{constants}tla {folder}/out\n", "m.use")
    got = set(re.findall(r"Error: tla: .*", said))
    want = {f"Error: tla: NAME_RESERVED {e}: {e} has the reserved name {w} is not supported." for e, w in zip(elements, words)}
    if "tla: " not in said:
        return ("NO RUN", said[-500:]), 0
    if want - got:
        return ("ACCEPTED", "no refusal for " + ", ".join(sorted(want - got))[:500]), 0
    # A refused class can bring the refusals of its pool with it, whose names are made from its name.
    pools = [line for line in got - want if re.match(r"Error: tla: NAME_RESERVED pool (value \d+ )?of ", line)
             and line.split(" of ", 1)[1].split(":")[0] in elements]
    if got - want - set(pools):
        return ("REFUSED", " | ".join(sorted(got - want - set(pools)))[:500]), 0
    return None, len(words)


def judge_models(env, words, jobs):
    """(findings by word, names compared)."""
    with ThreadPoolExecutor(max_workers=jobs) as pool:
        parses = dict(zip(words, pool.map(lambda w: env.sany(w, "X == 1"), words)))
    folder = env.folder("models")
    commands = ""
    for w in words:
        with open(os.path.join(folder, w + ".use"), "w", encoding="utf-8") as fh:
            fh.write(model_text(name=w))
        commands += f"open {folder}/{w}.use\n?'MARK {w}'\ntla {folder}/out_{w}\n"
    with open(os.path.join(folder, "m.use"), "w", encoding="utf-8") as fh:
        fh.write(model_text())
    said = env.use(folder, commands, "m.use")
    parts = dict(zip(*[iter(re.split(r"-> 'MARK (\w+)' : String", said)[1:])] * 2))
    findings = {}
    for w in words:
        part_of = parts.get(w, "")
        errors = re.findall(r"Error: .*", part_of)
        refusal = f"Error: tla: NAME_RESERVED model {w}: model {w} has the reserved name {w} is not supported."
        written = os.path.exists(os.path.join(folder, f"out_{w}", f"{w}.tla"))
        if w not in parts:
            findings[w] = ("NO RUN", said[-400:])
        elif parses[w] and w not in FAIRNESS and (errors or not written):
            findings[w] = ("REFUSED", "SANY parses a module of this name: " + " | ".join(errors))
        elif (not parses[w] or w in FAIRNESS) and errors != [refusal]:
            findings[w] = ("ACCEPTED", f"the name has to be refused, and tla says {errors}")
    return findings, len(words), sum(not p or w in FAIRNESS for w, p in parses.items())


def scratch_home(use_home, plugin_jar, work):
    home = os.path.join(work, "home")
    shutil.rmtree(home, ignore_errors=True)
    os.makedirs(os.path.join(home, "lib", "plugins"))
    for entry in os.listdir(use_home):
        if entry != "lib":
            os.symlink(os.path.join(use_home, entry), os.path.join(home, entry))
    for entry in os.listdir(os.path.join(use_home, "lib")):
        if entry != "plugins":
            os.symlink(os.path.join(use_home, "lib", entry), os.path.join(home, "lib", entry))
    os.symlink(plugin_jar, os.path.join(home, "lib", "plugins", "TlaPlugin.jar"))
    return home


def one_word(judge, env, kind, words):
    """The first word that fails alone, with its finding, or None."""
    for w in words:
        finding, _ = judge(env, kind, [w])
        if finding:
            return w, finding
    return None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("use_home")
    ap.add_argument("plugin_jar")
    ap.add_argument("tlc_jar")
    ap.add_argument("--jobs", type=int, default=2)
    ap.add_argument("--keep")
    args = ap.parse_args()
    for path in (args.use_home, args.plugin_jar, args.tlc_jar):
        if not os.path.exists(path):
            print(f"missing input: {path}")
            return 2
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="words-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work)
    env = Env(home, os.path.abspath(args.tlc_jar), work)
    try:
        cfg, tla = read_words(env)
        every = sorted(set(cfg) | set(tla))
        groups = {"all": every, "tla": tla, "cfg": sorted(set(cfg) - set(tla)),
                  "parameter": [w for w in every if w not in FAIRNESS]}
        print(f"words of the jar: {len(cfg)} of the configuration file, {len(tla)} of TLA+, {len(every)} in all")
        if len(cfg) < FLOOR_CFG or len(tla) < FLOOR_TLA:
            print(f"FAIL below the floor of {FLOOR_CFG} configuration words and {FLOOR_TLA} words of TLA+")
            return 1
        tasks = [(judge_kept, k, groups[g]) for k, (_, g) in KEPT.items()]
        tasks += [(judge_refused, k, groups[g]) for k, (_, g) in REFUSED.items()]
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            results = list(pool.map(lambda t: (t, t[0](env, t[1], t[2])), tasks))
        models, named, unparsed = judge_models(env, every, args.jobs)
        compared = sum(n for (judge, _, _), (_, n) in results if judge is judge_kept)
        refused = sum(n for (judge, _, _), (_, n) in results if judge is judge_refused)
        failing = [(judge, kind, words, finding) for (judge, kind, words), (finding, _) in results if finding]
        for judge, kind, _, (what, detail) in failing:
            print(f"{'kept' if judge is judge_kept else 'refused'} {kind} {what}: {detail}")
        for w, (what, detail) in sorted(models.items())[:10]:
            print(f"model {w} {what}: {detail[:400]}")
        print(f"{len(KEPT)} kinds that keep a word: {compared} verdicts equal. {len(REFUSED)} kinds that refuse one: "
              f"{refused} elements refused by name. {named} model names, {unparsed} of them refused")
        if failing:
            judge, kind, words, _ = failing[0]
            found = one_word(judge, env, kind, words)
            if found:
                w, (what, detail) = found
                built = KEPT[kind][0]([w]).text if judge is judge_kept else REFUSED[kind][0]([w])[0]
                print(f"smallest failing model, {kind} named {w}, {what}: {detail[:400]}\n{built}")
            else:
                print(f"no single word of {kind} fails alone: the failure needs several")
        if models and not failing:
            w = sorted(models)[0]
            print(f"smallest failing model, model named {w}:\n{model_text(name=w)}")
        if failing or models:
            print(f"FAIL {len(failing) + len(models)} findings")
            return 1
        print(f"PASS {len(every)} words")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
