package org.tzi.use.plugin.tla;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.tzi.use.config.Options;
import org.tzi.use.main.shell.runtime.IPluginShellCmd;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.mm.ModelFactory;
import org.tzi.use.runtime.shell.IPluginShellCmdDelegate;
import org.tzi.use.uml.sys.soil.*;
import org.tzi.use.util.Log;

/**
 * Shell command "tlaops (settings file | model | default) outdir [module]": translates the loaded
 * model's operations under the settings into outdir/module.tla and .cfg (module defaults to
 * UseOps). The settings are the file merged with the model's @tla annotations, or with model the
 * annotations alone, or with default Settings.defaults(). It
 * writes ops.tsv (what was translated or refused, and why), checks.tsv (TLC invariant -> what it
 * checks), types.tsv (the pools and the types of the state's values and of the operations'
 * parameters, which a trace tool reads) and settings.txt (the settings used).
 */
public class TlaOpsCommand implements IPluginShellCmdDelegate {

	@Override
	public void performCommand(IPluginShellCmd cmd) {
		PrintStream out = Log.out();
		String[] args = cmd.getCmdArguments().trim().split("\\s+");
		if (args.length < 2 || !cmd.getSession().hasSystem()) {
			out.println("Usage: tlaops (settings file | model | default) outdir [module], with a model loaded");
			return;
		}
		String name = args.length > 2 ? args[2] : "UseOps";
		File dir = new File(args[1]);
		try {
			MModel model = cmd.getSession().system().model();
			Settings set = args[0].equals("default") ? Settings.defaults(model)
					: Settings.merge(args[0].equals("model") ? new Settings() : Settings.read(Paths.get(args[0])), Settings.annotations(model));
			MModel source = model;
			Settings given = set;
			dir.mkdirs();
			String split = "";
			// The segment model leaves out the model's refines clause: its processes become call classes, and the map is read from source.
			String text = Files.readString(source(model));
			if (model.refinement() != null) text = java.util.regex.Pattern.compile("(?m)^refines\\s+atomic\\b[^\\n]*(\\n[ \\t]*map\\b[^\\n]*)*")
					.matcher(text).replaceAll(r -> r.group().replaceAll("[^\\n]", ""));
			Split.Result sp = Split.run(model, text, set);
			if (sp != null) {
				String base = new File(model.filename()).getName().replaceFirst("\\.use$", "") + ".segments";
				File f = new File(dir, base + ".use");
				TlaCommand.write(dir, f.getName(), sp.model());
				TlaCommand.write(dir, base + ".settings", sp.settings().text());
				StringWriter err = new StringWriter();
				try (InputStream in = new FileInputStream(f)) {
					model = USECompiler.compileSpecification(in, f.getPath(), new PrintWriter(err), new ModelFactory());
				}
				if (model == null) throw new IllegalArgumentException("the segment model " + f + " does not compile: " + err);
				set = Settings.read(new File(dir, base + ".settings").toPath());
				split = sp.ops().size() + " labelled operations split into " + f + ", ";
			} else if (set.steps.stream().anyMatch(s -> s.kind.equals("calls")))
				throw new IllegalArgumentException("a calls line names no operation with a SOIL body");
			Ops ops = new Ops(model, set);
			ops.constantValues = constantValues(cmd);
			if (sp != null) ops.callClasses = sp.ops().stream().map(Split.Labelled::callClass).toList();
			if (sp != null) ops.calledOps = sp.ops().stream().collect(java.util.stream.Collectors.toMap(Split.Labelled::callClass, Split.Labelled::op));
			String refines = "";
			// The model's own clause (refines atomic, map C::a = e): the atomic reading runs each process body as one step.
			java.util.Map<MAttribute, org.tzi.use.uml.ocl.expr.Expression> rmap = source.refinement();
			if (set.refines || rmap != null) {
				if (set.refines && rmap != null) throw new IllegalArgumentException("refines atomic is declared by the model and by settings: keep the model's clause");
				if (sp == null) throw new IllegalArgumentException(rmap != null ? "refines atomic needs a process operation" : "refines atomic needs a calls line");
				for (Split.Labelled l : sp.ops()) {
					String why = rmap != null ? (l.process() ? null : "is named by a calls line: the model's refines atomic reads process operations only")
							: unmapped(model, l);
					if (why != null) throw new IllegalArgumentException("refines atomic: " + l.cls().name() + "::" + l.op().name() + " " + why);
				}
				// USE checks the atomic reading on process steps only, so a step outside the processes must not widen Atomic!Next.
				if (rmap != null)
					for (Settings.Step st : given.steps)
						if (!st.kind.equals("calls"))
							throw new IllegalArgumentException("refines atomic: " + st + " is not a process operation: the model's refines atomic covers process steps only");
				if (rmap != null)
					for (org.tzi.use.uml.mm.MClass c : source.classes())
						for (MOperation op : c.operations())
							if (!op.isProcess() && op.hasStatement() && Split.hasLabel(op.getStatement()))
								throw new IllegalArgumentException("refines atomic: " + c.name() + "::" + op.name()
										+ " holds a label and is not a process operation: the model's refines atomic is translated for process bodies without procedures only");
				Settings abs = Settings.parse(given.text().lines().toList(), "settings");
				abs.steps.replaceAll(st -> st.kind.equals("calls") ? new Settings.Step("call", st.cls, st.op) : st);
				if (rmap != null) for (Split.Labelled l : sp.ops()) abs.steps.add(new Settings.Step("call", l.cls().name(), l.op().name()));
				ops.refineMap = rmap;
				Ops atomic = new Ops(source, abs);
				atomic.constantValues = ops.constantValues;
				atomic.atomic = true;
				atomic.refineMap = rmap;
				String am = atomic.module(name + "Atomic");
				for (String[] row : atomic.report)
					if (row[2].equals("refused")) throw new IllegalArgumentException("refines atomic: the atomic spec refuses " + row[1] + ": " + row[4]);
				TlaCommand.write(dir, name + "Atomic.tla", am);
				ops.refines = name + "Atomic";
				refines = ", refines " + name + "Atomic";
			}
			String m = ops.module(name);
			TlaCommand.write(dir, name + ".tla", m);
			TlaCommand.write(dir, name + ".cfg", ops.cfg);
			TlaCommand.write(dir, "settings.txt", set.text());
			StringBuilder r = new StringBuilder("kind\tname\tstatus\tconstruct\tdetail\n");
			int ok = 0, no = 0;
			for (String[] row : ops.report) {
				r.append(String.join("\t", row)).append('\n');
				if (row[0].equals("operation")) {
					if (row[2].equals("translated")) ok++;
					else no++;
				}
			}
			TlaCommand.write(dir, "ops.tsv", r.toString());
			StringBuilder c = new StringBuilder("operator\tchecks\n");
			for (java.util.Map.Entry<String, String> e : ops.checks.entrySet()) c.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
			TlaCommand.write(dir, "checks.tsv", c.toString());
			TlaCommand.write(dir, "types.tsv", ops.types());
			out.println("tlaops: " + split + ok + " operations translated, " + no + " refused, " + ops.checks.size() + " checks" + refines + ", written to " + dir
					+ (Ops.MUTANT.isEmpty() ? "" : ", mutant " + Ops.MUTANT + " applied " + ops.mutated + " times"));
		} catch (IOException ex) {
			out.println("tlaops: " + TlaCommand.io(ex));
		} catch (IllegalArgumentException ex) {
			out.println("tlaops: " + ex.getMessage());
		}
	}

	/** The values the shell's constants command gave; empty until it succeeds. */
	private static java.util.Map<String, org.tzi.use.uml.ocl.value.Value> constantValues(IPluginShellCmd cmd) {
		java.util.Map<String, org.tzi.use.uml.ocl.value.Value> m = new java.util.HashMap<>();
		org.tzi.use.uml.sys.MSystem sys = cmd.getSession().system();
		for (String n : sys.model().constants().keySet()) if (sys.constantValue(n) != null) m.put(n, sys.constantValue(n));
		return m;
	}

	/**
	 * The file the loaded model was compiled from. MModel.filename() holds the name the model was
	 * compiled under: the path given to "open", or only the file name for a model given on USE's
	 * command line, whose path is then Options.specFilename.
	 */
	static Path source(MModel model) {
		Path p = Paths.get(model.filename());
		if (!Files.isRegularFile(p) && Options.specFilename != null && Paths.get(Options.specFilename).getFileName().equals(p.getFileName()))
			p = Paths.get(Options.specFilename);
		if (!Files.isRegularFile(p))
			throw new IllegalArgumentException("cannot find the source file of the loaded model, " + model.filename() + ", from " + Paths.get("").toAbsolutePath());
		return p;
	}

	/**
	 * Why the refinement mapping does not fit labelled operation l, or null. The mapping hides the
	 * call record, so the call must take effect in one step: one segment at most writes the
	 * objects of the model, and that segment ends the call (its last statement sets pc to done).
	 */
	private static String unmapped(MModel segments, Split.Labelled l) {
		String writer = null;
		for (Split.Segment s : l.segments()) {
			MOperation op = segments.getClass(l.callClass()).operation(l.opName(s), false);
			if (!writes(op.getStatement(), l.callClass())) continue;
			if (writer != null) return "writes objects in two segments, " + writer + " and " + s.label();
			writer = s.label();
			MStatement last = op.getStatement();
			while (last instanceof MBlockStatement b) last = b.getBody();
			if (last instanceof MSequenceStatement q) last = q.getStatements().get(q.getStatements().size() - 1);
			if (!(last instanceof MAttributeAssignmentStatement a && a.getAttribute().name().equals("pc") && a.getRValue().toString().contains("'" + Split.DONE + "'")))
				return "writes objects in segment " + s.label() + ", which does not end the call";
		}
		return null;
	}

	/** Whether s writes an object that is not a call record of callClass. */
	private static boolean writes(MStatement s, String callClass) {
		if (s instanceof MSequenceStatement q) return q.getStatements().stream().anyMatch(x -> writes(x, callClass));
		if (s instanceof MBlockStatement b) return writes(b.getBody(), callClass);
		if (s instanceof MConditionalExecutionStatement c) return writes(c.getThenStatement(), callClass) || writes(c.getElseStatement(), callClass);
		if (s instanceof MAttributeAssignmentStatement a) return !((MAttribute) a.getAttribute()).owner().name().equals(callClass);
		return !(s instanceof MEmptyStatement || s instanceof MVariableAssignmentStatement);
	}
}
