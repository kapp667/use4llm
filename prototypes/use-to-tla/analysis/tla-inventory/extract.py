"""List the TLA+ and PlusCal modeling constructs that tla2tools.jar itself defines.

Usage: python3 -I extract.py <tla2tools.jar> <out.tsv>

The script reads the jar as a zip file and runs none of its code. It takes the names from six
places in the jar:

  builtin  SANY's built-in operators, the string constants of tla2sany/semantic/BuiltInOperators
  token    SANY's token images, tla2sany/parser/TLAplusParserConstants.tokenImage
  module   the operators each standard module defines, tla2sany/StandardModules/*.tla
  pcalkw   the PlusCal keywords that pcal/ParseAlgorithm compares tokens with
  pcalast  the PlusCal statement kinds, one class pcal/AST$<Kind> each
  cfg      the keywords of a TLC configuration file, tlc2/tool/impl/ModelConfig

Each name gets a construct from GROUPS, or a scope from SCOPES (proof, lexical, tool). The script
exits 1 if a name of the jar has neither, or if a name in GROUPS is not in the jar, so the
grouping covers the jar exactly. The output has one row per name: source, name, construct, scope.
"""

import re
import struct
import sys
import zipfile


def utf8_constants(data):
	"""The UTF-8 entries of a class file's constant pool, in pool order."""
	count = struct.unpack(">H", data[8:10])[0]
	i, k, out = 10, 1, []
	while k < count:
		tag = data[i]
		if tag == 1:
			n = struct.unpack(">H", data[i + 1:i + 3])[0]
			out.append(data[i + 3:i + 3 + n].decode("utf-8", "replace"))
			i += 3 + n
		elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
			i += 5
		elif tag in (5, 6):
			i += 9
			k += 1
		elif tag in (7, 8, 16, 19, 20):
			i += 3
		elif tag == 15:
			i += 4
		else:
			raise ValueError("unknown constant pool tag %d" % tag)
		k += 1
	return out


def builtins(jar):
	pool = utf8_constants(jar.read("tla2sany/semantic/BuiltInOperators.class"))
	ops = re.compile(r"\$[A-Za-z]+|[A-Z]+|\\[a-z]+|[^A-Za-z0-9]+")
	return [s for s in pool if ops.fullmatch(s) and s not in ("()V",)]


def tokens(jar):
	pool = utf8_constants(jar.read("tla2sany/parser/TLAplusParserConstants.class"))
	end = pool.index("tla2sany/parser/TLAplusParserConstants")
	return [s for s in pool[1:end] if s != "java/lang/String"]


def modules(jar):
	out = []
	for path in sorted(jar.namelist()):
		if not (path.startswith("tla2sany/StandardModules/") and path.endswith(".tla")):
			continue
		mod = path.rsplit("/", 1)[1][:-4]
		for line in jar.read(path).decode("utf-8", "replace").splitlines():
			if not line or line[0] in " \t" or line.startswith(("----", "====", "(*", "\\*")) or "==" not in line:
				continue
			lhs = re.sub(r"^RECURSIVE\s+", "", line.split("==", 1)[0].strip())
			if lhs.startswith("LOCAL"):
				continue
			named = re.fullmatch(r"([A-Za-z_][A-Za-z0-9_]*)\s*(\(.*\)|\[.*\])?", lhs)
			infix = re.fullmatch(r"\w+\s*(\S+?)\s*\w+", lhs)
			prefix = re.fullmatch(r"(\S+?)\s*\w+", lhs)
			name = named.group(1) if named else infix.group(1) if infix else prefix.group(1) if prefix else None
			if name is None:
				raise ValueError("%s: cannot read the definition %r" % (path, lhs))
			out.append("%s.%s" % (mod, name))
	return out


PCAL_KEYWORDS = ["algorithm", "variables", "define", "macro", "procedure", "fair", "process", "+",
	"wf", "sf", "while", "if", "either", "with", "when", "await", "print", "assert", "skip", "call",
	"return", "goto"]


def pcal_keywords(jar):
	pool = set(utf8_constants(jar.read("pcal/ParseAlgorithm.class")))
	missing = [k for k in PCAL_KEYWORDS if k not in pool]
	if missing:
		raise ValueError("PlusCal keywords not in pcal/ParseAlgorithm: %s" % missing)
	return list(PCAL_KEYWORDS)


def pcal_ast(jar):
	return sorted(n[len("pcal/AST$"):-len(".class")] for n in jar.namelist()
		if re.fullmatch(r"pcal/AST\$[A-Za-z]+\.class", n))


def cfg(jar):
	pool = utf8_constants(jar.read("tlc2/tool/impl/ModelConfig.class"))
	return sorted({s for s in pool if re.fullmatch(r"_?[A-Z][A-Z_]{3,}", s)})


# construct -> the names of the jar that show it, as "source:name".
GROUPS = {
	"module and EXTENDS": ["token:\"MODULE\"", "token:\"EXTENDS\"", "token:<BEGIN_MODULE>", "token:<END_MODULE>"],
	"CONSTANT declaration": ["token:<CONSTANT>", "cfg:CONSTANT", "cfg:CONSTANTS"],
	"model values": ["module:TLCExt.TLCModelValue"],
	"ASSUME on constants": ["token:\"ASSUME\"", "token:<ASSUMPTION>"],
	"VARIABLE declaration": ["token:<VARIABLE>"],
	"operator definition": ["token:<DEF>", "token:<DF>"],
	"RECURSIVE operator": ["token:\"RECURSIVE\""],
	"recursive function definition": ["builtin:$RecursiveFcnSpec", "builtin:$NonRecursiveFcnSpec"],
	"higher-order operator parameter": ["token:\"_\""],
	"LAMBDA": ["token:\"LAMBDA\""],
	"LOCAL": ["token:\"LOCAL\""],
	"INSTANCE ... WITH": ["token:\"INSTANCE\"", "token:\"WITH\"", "token:<SUBSTITUTE>", "token:\"!\""],
	"user-definable operator symbols": [],
	"LET ... IN": ["token:\"LET\"", "token:\"IN\""],
	"IF THEN ELSE": ["builtin:$IfThenElse", "token:\"IF\"", "token:\"THEN\"", "token:\"ELSE\""],
	"CASE and OTHER": ["builtin:$Case", "token:\"CASE\"", "token:\"OTHER\"", "token:<CASESEP>"],
	"Boolean connectives": ["builtin:TRUE", "builtin:FALSE", "builtin:BOOLEAN", "builtin:\\land", "builtin:\\lor",
		"builtin:\\lnot", "builtin:\\neg", "builtin:=>", "builtin:\\equiv", "builtin:$ConjList", "builtin:$DisjList",
		"token:<AND>", "token:<OR>", "token:<BAND>", "token:<BOR>", "token:\"~\"", "token:\"\\\\neg\"",
		"token:\"\\\\land\"", "token:\"\\\\lor\"", "token:\"=>\"", "token:\"<=>\"", "token:\"\\\\equiv\""],
	"equality": ["builtin:=", "builtin:/=", "token:\"=\"", "token:\"/=\"", "token:\"#\""],
	"bounded quantifiers": ["builtin:$BoundedForall", "builtin:$BoundedExists", "token:<FORALL>", "token:<EXISTS>"],
	"unbounded quantifiers": ["builtin:$UnboundedForall", "builtin:$UnboundedExists"],
	"CHOOSE x \\in S": ["builtin:$BoundedChoose", "token:\"CHOOSE\""],
	"unbounded CHOOSE": ["builtin:$UnboundedChoose"],
	"set enumeration": ["builtin:$SetEnumerate"],
	"set membership": ["builtin:\\in", "builtin:\\notin", "token:<IN>", "token:\"\\\\notin\""],
	"union, intersection, difference, subset": ["builtin:\\union", "builtin:\\intersect", "builtin:\\",
		"builtin:\\subseteq", "token:\"\\\\cup\"", "token:\"\\\\cap\"", "token:\"\\\\union\"",
		"token:\"\\\\intersect\"", "token:\"\\\\\"", "token:\"\\\\subseteq\""],
	"set filter {x \\in S : P}": ["builtin:$SubsetOf"],
	"set map {e : x \\in S}": ["builtin:$SetOfAll"],
	"SUBSET (powerset)": ["builtin:SUBSET", "token:\"SUBSET\""],
	"UNION (flatten)": ["builtin:UNION", "token:\"UNION\""],
	"Cartesian product": ["builtin:\\times", "builtin:$CartesianProd", "token:\"\\\\X\"", "token:\"\\\\times\""],
	"function construction": ["builtin:$FcnConstructor", "token:<MAPTO>"],
	"function application": ["builtin:$FcnApply"],
	"DOMAIN": ["builtin:DOMAIN", "token:\"DOMAIN\""],
	"function set [S -> T]": ["builtin:$SetOfFcns", "token:<ARROW>"],
	"EXCEPT and @": ["builtin:$Except", "token:\"EXCEPT\""],
	"records": ["builtin:$RcdConstructor", "builtin:$RcdSelect"],
	"record set [a : S]": ["builtin:$SetOfRcds"],
	"tuples": ["builtin:$Tuple", "builtin:$Pair", "builtin:$Seq", "token:<LAB>", "token:<RAB>"],
	"strings": ["builtin:STRING", "token:<STRING_LITERAL>"],
	"natural arithmetic": ["module:Naturals.Nat", "module:Naturals.+", "module:Naturals.-", "module:Naturals.*",
		"module:Naturals.^", "module:Naturals.<", "module:Naturals.>", "module:Naturals.\\leq",
		"module:Naturals.\\geq", "module:Naturals.%", "module:Naturals.\\div", "token:<NUMBER_LITERAL>"],
	"integer range a..b": ["module:Naturals..."],
	"integers": ["module:Integers.Int", "module:Integers.-."],
	"reals": ["module:Reals.Real", "module:Reals./", "module:Reals.Infinity"],
	"Seq(S)": ["module:Sequences.Seq"],
	"Len, Append, Head, Tail, \\o": ["module:Sequences.Len", "module:Sequences.Append", "module:Sequences.Head",
		"module:Sequences.Tail", "module:Sequences.\\o"],
	"SubSeq and SelectSeq": ["module:Sequences.SubSeq", "module:Sequences.SelectSeq"],
	"Cardinality": ["module:FiniteSets.Cardinality"],
	"IsFiniteSet": ["module:FiniteSets.IsFiniteSet"],
	"Bags": ["module:Bags.IsABag", "module:Bags.BagToSet", "module:Bags.SetToBag", "module:Bags.BagIn",
		"module:Bags.EmptyBag", "module:Bags.(+)", "module:Bags.(-)", "module:Bags.BagUnion",
		"module:Bags.\\sqsubseteq", "module:Bags.SubBag", "module:Bags.BagOfAll", "module:Bags.BagCardinality",
		"module:Bags.CopiesIn"],
	"function literals :> and @@": ["module:TLC.:>", "module:TLC.@@"],
	"SortSeq": ["module:TLC.SortSeq"],
	"TLC Print and Assert": ["module:TLC.Print", "module:TLC.PrintT", "module:TLC.Assert"],
	"Permutations and SYMMETRY": ["module:TLC.Permutations", "cfg:SYMMETRY"],
	"real-time bounds": ["module:RealTime.RTBound", "module:RealTime.RTnow"],
	"primed variable": ["builtin:'", "token:\"\\'\""],
	"UNCHANGED": ["builtin:UNCHANGED", "token:\"UNCHANGED\""],
	"[A]_v": ["builtin:$SquareAct", "token:\"]_\""],
	"<<A>>_v": ["builtin:$AngleAct", "token:<ARAB>"],
	"ENABLED": ["builtin:ENABLED", "token:\"ENABLED\""],
	"action composition \\cdot": ["builtin:\\cdot", "token:\"\\\\cdot\""],
	"always []": ["builtin:[]"],
	"eventually <>": ["builtin:<>"],
	"leads-to ~>": ["builtin:~>", "token:\"~>\""],
	"WF and SF": ["builtin:$WF", "builtin:$SF", "token:\"WF_\"", "token:\"SF_\""],
	"\\EE and \\AA hiding": ["builtin:$TemporalExists", "builtin:$TemporalForall", "token:\"\\\\EE\"", "token:\"\\\\AA\""],
	"-+-> composition": ["builtin:-+->", "builtin:$TemporalWhile", "token:\"-+->\""],
	"INIT and NEXT or SPECIFICATION": ["cfg:INIT", "cfg:NEXT", "cfg:SPECIFICATION"],
	"INVARIANT": ["cfg:INVARIANT", "cfg:INVARIANTS"],
	"PROPERTY": ["cfg:PROPERTY", "cfg:PROPERTIES"],
	"CONSTRAINT": ["cfg:CONSTRAINT", "cfg:CONSTRAINTS"],
	"ACTION_CONSTRAINT": ["cfg:ACTION_CONSTRAINT", "cfg:ACTION_CONSTRAINTS"],
	"CHECK_DEADLOCK": ["cfg:CHECK_DEADLOCK"],
	"VIEW": ["cfg:VIEW"],
	"PlusCal algorithm": ["pcalkw:algorithm", "pcalast:Uniprocess"],
	"PlusCal variables": ["pcalkw:variables", "pcalast:VarDecl"],
	"PlusCal define": ["pcalkw:define"],
	"PlusCal label": ["pcalast:LabeledStmt"],
	"PlusCal assignment": ["pcalast:Assign", "pcalast:SingleAssign", "pcalast:Lhs"],
	"PlusCal if": ["pcalkw:if", "pcalast:If", "pcalast:LabelIf"],
	"PlusCal while": ["pcalkw:while", "pcalast:While"],
	"PlusCal either/or": ["pcalkw:either", "pcalast:Either", "pcalast:LabelEither", "pcalast:Clause"],
	"PlusCal with": ["pcalkw:with", "pcalast:With"],
	"PlusCal await/when": ["pcalkw:await", "pcalkw:when", "pcalast:When"],
	"PlusCal goto": ["pcalkw:goto", "pcalast:Goto"],
	"PlusCal process": ["pcalkw:process", "pcalast:Process", "pcalast:Multiprocess", "pcalast:PVarDecl"],
	"PlusCal fair process": ["pcalkw:fair", "pcalkw:+", "pcalkw:wf", "pcalkw:sf"],
	"PlusCal procedure/call/return": ["pcalkw:procedure", "pcalkw:call", "pcalkw:return", "pcalast:Procedure",
		"pcalast:Call", "pcalast:Return", "pcalast:CallReturn", "pcalast:CallGoto"],
	"PlusCal macro": ["pcalkw:macro", "pcalast:Macro", "pcalast:MacroCall"],
	"PlusCal assert": ["pcalkw:assert", "pcalast:Assert"],
	"PlusCal print": ["pcalkw:print", "pcalast:PrintS"],
	"PlusCal skip": ["pcalkw:skip", "pcalast:Skip"],
}

# Names that are not modeling constructs, by why they are left out.
SCOPES = {
	"proof": re.compile(r"token:(\"(THEOREM|PROOF|BY|QED|OBVIOUS|OMITTED|USE|HIDE|HAVE|TAKE|PICK|WITNESS|SUFFICES|"
		r"DEFINE|ONLY|PROVE|\[\]PROVE|\[\]ASSUME|NEW|STATE)\"|<(PROPOSITION|ACTION|TEMPORAL|COLONCOLON|Proof\w+|"
		r"BareLevelLexeme|UnnumberedStepLexeme)>)|builtin:\$(Nop|Qed|Pfcase|Have|Take|Pick|Witness|Suffices)"),
	# A \\uXXXX token is the Unicode spelling of an ASCII token, so it is lexical.
	"lexical": re.compile(r"token:(<(EOF|_BM\d|token of kind \d+|CASE\w*|LETTER|DIGIT|NUMBER_SET|NUMBER|SEPARATOR|"
		r"IDENTIFIER|ARSB|DEFBREAK|BEGIN_PRAGMA|LETIN|T_EXISTS|T_FORALL)>|\"(---->|--->| |\\t|\\n|\\r|\\\\\*|\*\)|,|:|\.|"
		r"\(|\)|\[|\]|\{|\}|-\|-|\\u[0-9a-f]{4})\")|builtin:\.|module:Toolbox\..*|module:_\w+\..*"),
	"tool": re.compile(r"module:(TLC\.(JavaTime|TLCGet|TLCSet|RandomElement|Any|ToString|TLCEval)|TLCExt\.(?!TLCModelValue).*|"
		r"Json\..*|Randomization\..*)|cfg:(ALIAS|ALL_KEYWORDS|POSTCONDITIONS?|TRUE|FALSE|_\w+)"),
}

# Token images that are operator symbols a module may define: user-definable unless GROUPS names them.
SYMBOL = re.compile(r"token:\"(\\\\[a-z]+|[^A-Za-z0-9\"]+|\(\\\\X\))\"|token:<op_\w+>")


def main(jar_path, out_path):
	jar = zipfile.ZipFile(jar_path)
	names = ([("builtin", n) for n in builtins(jar)] + [("token", n) for n in tokens(jar)]
		+ [("module", n) for n in modules(jar)] + [("pcalkw", n) for n in pcal_keywords(jar)]
		+ [("pcalast", n) for n in pcal_ast(jar)] + [("cfg", n) for n in cfg(jar)])
	seen = {"%s:%s" % sn for sn in names}
	construct_of = {}
	for construct, keys in GROUPS.items():
		for key in keys:
			if key not in seen:
				sys.exit("GROUPS names %s for %r, which the jar does not have" % (key, construct))
			construct_of[key] = construct
	rows, unplaced = [], []
	for source, name in names:
		key = "%s:%s" % (source, name)
		scope = next((s for s, rx in SCOPES.items() if rx.fullmatch(key)), None)
		if key in construct_of:
			rows.append((source, name, construct_of[key], "modeling"))
		elif scope:
			rows.append((source, name, "", scope))
		elif SYMBOL.fullmatch(key):
			rows.append((source, name, "user-definable operator symbols", "modeling"))
		else:
			unplaced.append(key)
	if unplaced:
		sys.exit("names of the jar with no construct and no scope: %s" % ", ".join(unplaced))
	with open(out_path, "w", encoding="utf-8", newline="\n") as f:
		f.write("source\tname\tconstruct\tscope\n")
		for r in rows:
			f.write("\t".join(x.replace("\t", "\\t") for x in r) + "\n")
	constructs = {r[2] for r in rows if r[2]}
	print("%d names from the jar, %d modeling constructs, %d proof-only, %d lexical, %d tool-only" % (len(rows),
		len(constructs), sum(r[3] == "proof" for r in rows), sum(r[3] == "lexical" for r in rows),
		sum(r[3] == "tool" for r in rows)))


if __name__ == "__main__":
	if len(sys.argv) != 3:
		sys.exit("usage: python3 -I extract.py <tla2tools.jar> <out.tsv>")
	main(sys.argv[1], sys.argv[2])
