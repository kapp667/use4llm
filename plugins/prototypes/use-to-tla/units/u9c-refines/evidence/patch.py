#!/usr/bin/env python3
"""Tried change of U9c on a copy of the fork: python3 -I patch.py <fork copy>."""
import sys, pathlib
root = pathlib.Path(sys.argv[1])
def edit(rel, old, new, count=1):
    p = root / rel; s = p.read_text()
    assert s.count(old) == count, (rel, old[:60], s.count(old))
    p.write_text(s.replace(old, new))

G = "use-core/src/main/resources/grammars/base/USEBase.gpart"
edit(G, "      | constantOrAssumption[$n]\n    )*\n    EOF",
        "      | constantOrAssumption[$n]\n      | refinesDefinition[$n]\n    )*\n    EOF")
edit(G, "constantOrAssumption[ASTModel model]\n",
"""/* ------------------------------------
  refinesDefinition ::= "refines" id { "map" id "::" id "=" expression }
*/
refinesDefinition[ASTModel model]
:
    keyRefines target=IDENT { $model.addRefines($target); }
    ( keyMap cls=IDENT COLON_COLON attr=IDENT EQUAL e=expression { $model.addRefinementMap($cls, $attr, $e.n); } )*
    ;

constantOrAssumption[ASTModel model]
""")
edit(G, "keyAssume:\n", "keyRefines:\n  {input.LT(1).getText().equals(\"refines\")}? IDENT ;\n\nkeyMap:\n  {input.LT(1).getText().equals(\"map\")}? IDENT ;\n\nkeyAssume:\n")

A = "use-core/src/main/java/org/tzi/use/parser/use/ASTModel.java"
edit(A, "    public void addAssumption(Token name, ASTExpression expr) {",
"""    private record RefinementMap(Token cls, Token attr, ASTExpression expr) {}
    private final List<Token> fRefines = new ArrayList<>();
    private final List<RefinementMap> fRefinementMaps = new ArrayList<>();

    public void addRefines(Token target) {
        fRefines.add(target);
    }

    public void addRefinementMap(Token cls, Token attr, ASTExpression expr) {
        fRefinementMaps.add(new RefinementMap(cls, attr, expr));
    }

    /** Checks `refines atomic' and its maps, and gives them to the model. */
    private void genRefinement(Context ctx, MModel model) {
        if (fRefines.isEmpty()) {
            return;
        }
        Token t = fRefines.get(0);
        if (fRefines.size() > 1) {
            ctx.reportError(fRefines.get(1), "The model declares `refines' more than once.");
        }
        if (!t.getText().equals("atomic")) {
            ctx.reportError(t, "`refines " + t.getText() + "': only `refines atomic', the atomic reading of this model, is supported.");
            return;
        }
        boolean hasProcess = model.classes().stream().anyMatch(c -> c.operations().stream().anyMatch(MOperation::isProcess));
        if (!hasProcess) {
            ctx.reportError(t, "`refines atomic' needs a process operation; the model has none.");
        }
        if (!model.associations().isEmpty()) {
            ctx.reportError(t, "`refines atomic' does not map links; the model has associations.");
        }
        for (MClass c : model.classes()) {
            for (MOperation op : c.operations()) {
                if (op.isProcess() && (!op.preConditions().isEmpty() || !op.postConditions().isEmpty())) {
                    ctx.reportError(t, "`refines atomic' does not read pre- or postconditions; process operation `"
                            + c.name() + "::" + op.name() + "' has one.");
                }
            }
        }
        Map<MAttribute, Expression> map = new LinkedHashMap<>();
        for (RefinementMap m : fRefinementMaps) {
            MClass cls = model.getClass(m.cls().getText());
            if (cls == null) {
                ctx.reportError(m.cls(), "`refines atomic' maps an attribute of `" + m.cls().getText() + "', which is not a class.");
                continue;
            }
            MAttribute a = cls.attribute(m.attr().getText(), false);
            if (a == null) {
                ctx.reportError(m.attr(), "`refines atomic' maps `" + cls.name() + "::" + m.attr().getText() + "', which is not an attribute of `" + cls.name() + "'.");
                continue;
            }
            if (map.containsKey(a)) {
                ctx.reportError(m.attr(), "`refines atomic' maps `" + cls.name() + "::" + a.name() + "' more than once.");
                continue;
            }
            Symtable vars = ctx.varTable();
            vars.enterScope();
            try {
                vars.add("self", cls, null);
                ctx.exprContext().push("self", cls);
                Expression e = m.expr().gen(ctx);
                if (!e.type().conformsTo(a.type())) {
                    ctx.reportError(m.attr(), "The map of `" + cls.name() + "::" + a.name() + "' has type `" + e.type()
                            + "', which does not conform to the attribute's type `" + a.type() + "'.");
                } else {
                    map.put(a, e);
                }
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            } finally {
                ctx.exprContext().pop();
                vars.exitScope();
            }
        }
        model.setRefinement(map);
    }

    public void addAssumption(Token name, ASTExpression expr) {""")
edit(A, "                ppc.gen(ctx);\n            } catch (SemanticException ex) {\n                ctx.reportError(ex);\n            }\n        }\n\n        // Gen transitions",
        "                ppc.gen(ctx);\n            } catch (SemanticException ex) {\n                ctx.reportError(ex);\n            }\n        }\n\n        // (5c) check refines atomic, once every pre- and postcondition is known\n        genRefinement(ctx, model);\n\n        // Gen transitions")

M = "use-core/src/main/java/org/tzi/use/uml/mm/MModel.java"
edit(M, "	/** @return <code>false</code> if an assumption of this name exists. */",
"""	private Map<MAttribute, org.tzi.use.uml.ocl.expr.Expression> fRefinement = null;

	/**
	 * @return the maps of `refines atomic' by attribute (an attribute without a map maps to itself),
	 *         or null when the model declares no refinement
	 */
	public Map<MAttribute, org.tzi.use.uml.ocl.expr.Expression> refinement() {
		return fRefinement;
	}

	public void setRefinement(Map<MAttribute, org.tzi.use.uml.ocl.expr.Expression> map) {
		fRefinement = Collections.unmodifiableMap(map);
	}

	/** @return <code>false</code> if an assumption of this name exists. */""")

S = "use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java"
edit(S, "		if (fCallStack.isEmpty() || !fCallStack.peekLast().getOperation().isProcess()) {",
        "		if (fAtomicRun || fCallStack.isEmpty() || !fCallStack.peekLast().getOperation().isProcess()) {")
edit(S, "	public boolean inProcessStep() {",
"""	/** True while {@link #atomicRun} runs a process body as one step of the atomic reading. */
	private boolean fAtomicRun = false;

	public boolean inProcessStep() {""")
edit(S, "		HeldProcess held = fHeldProcesses.get(self);\n		MOperationCall call;\n",
"""		HeldProcess held = fHeldProcesses.get(self);
		MSystemState pre = fModel.refinement() == null ? null : new MSystemState("refines#pre", fCurrentState);
		MOperationCall call;
""")
edit(S, "		fWrittenHistory.addAll(getEvaluatedStatements());\n		fWrittenHistory.add(step);\n",
"""		String broken = pre == null ? null : brokenRefinement(pre, step);
		if (broken != null) {
			if (held != null) {
				fHeldProcesses.put(self, held);
			} else {
				fHeldProcesses.remove(self);
			}
			fDoneProcesses.remove(self);
			throw new EvaluationFailedException("Step of " + self.name() + " does not refine atomic: " + broken
					+ " The step of " + self.name() + " is undone.");
		}
		fWrittenHistory.addAll(getEvaluatedStatements());
		fWrittenHistory.add(step);
""")
edit(S, "	private String holdProcess(MObject self, MOperationCall call, String label, org.tzi.use.uml.sys.soil.MAwaitStatement await) {",
"""	/**
	 * The check of `refines atomic' on a step from pre to the current state: the mapped state is
	 * unchanged (a stutter), or it is the state that some process body, run atomically from the
	 * mapped state before the step, gives.
	 *
	 * @return null when the step refines atomic, else why not
	 */
	private String brokenRefinement(MSystemState pre, MStatement step) {
		Map<String, Value> before = abstractState(pre, true);
		Map<String, Value> after = abstractState(fCurrentState, true);
		if (before.equals(after)) {
			return null;
		}
		List<MObject> procs = new ArrayList<>();
		for (MObject q : pre.allObjects()) {
			if (processOperation(q.cls()) != null) {
				procs.add(q);
			}
		}
		procs.sort(Comparator.comparing(MObject::name));
		for (MObject q : procs) {
			if (after.equals(atomicRun(q, pre, step))) {
				return null;
			}
		}
		String key = after.keySet().stream().filter(k -> !after.get(k).equals(before.get(k))).findFirst().orElse("?");
		return "the mapped value of " + key + " goes from " + before.get(key) + " to " + after.get(key)
				+ ", and no process body run atomically from the mapped state before the step gives the mapped state after it.";
	}

	/** @return every attribute of every object of s, by "object.attribute", mapped by `refines atomic' when mapped is true */
	private Map<String, Value> abstractState(MSystemState s, boolean mapped) {
		Map<MAttribute, Expression> refinement = fModel.refinement();
		Map<String, Value> m = new TreeMap<>();
		for (MObject o : s.allObjects()) {
			for (MAttribute a : o.cls().allAttributes()) {
				Expression e = mapped ? refinement.get(a) : null;
				m.put(o.name() + "." + a.name(), e == null ? o.state(s).attributeValue(a) : mappedValue(e, o, s));
			}
		}
		return m;
	}

	private static Value mappedValue(Expression e, MObject self, MSystemState s) {
		VarBindings b = new VarBindings(s);
		b.push("self", self.value());
		return new Evaluator().eval(e, s, b);
	}

	/**
	 * Runs the body of q's process operation as one step, labels ignored, on a copy of pre whose
	 * mapped attributes hold their mapped values. The current state is left as it was.
	 *
	 * @return the attributes after the run, or null when the run is not enabled (an await false,
	 *         a runtime error)
	 */
	private Map<String, Value> atomicRun(MObject q, MSystemState pre, MStatement step) {
		MSystemState saved = fCurrentState;
		VariableEnvironment savedVars = fVariableEnvironment;
		fCurrentState = new MSystemState("refines#run", pre);
		fVariableEnvironment = new VariableEnvironment(fCurrentState);
		fAtomicRun = true;
		try {
			for (Map.Entry<MAttribute, Expression> e : fModel.refinement().entrySet()) {
				for (MObject o : pre.allObjects()) {
					if (o.cls().allAttributes().contains(e.getKey())) {
						o.state(fCurrentState).setAttributeValue(e.getKey(), mappedValue(e.getValue(), o, pre));
					}
				}
			}
			org.tzi.use.uml.mm.MOperation op = processOperation(q.cls());
			SoilEvaluationContext context = new SoilEvaluationContext(this);
			StatementEvaluationResult result = new StatementEvaluationResult(step);
			MOperationCall call = new MOperationCall(step, q, op, new Value[0]);
			call.setPreferredPPCHandler(org.tzi.use.uml.sys.ppcHandling.DoNothingPPCHandler.getInstance());
			enterNonQueryOperation(context, result, call, false);
			org.tzi.use.uml.sys.soil.MGotoStatement.runBody(op.getStatement(), context, result);
			exitNonQueryOperation(context, result, null);
			return abstractState(fCurrentState, false);
		} catch (EvaluationFailedException | MSystemException | RuntimeException e) {
			return null;
		} finally {
			fAtomicRun = false;
			fCallStack.clear();
			fCurrentState = saved;
			fVariableEnvironment = savedVars;
		}
	}

	private String holdProcess(MObject self, MOperationCall call, String label, org.tzi.use.uml.sys.soil.MAwaitStatement await) {""")

def imports(rel, names):
    p = root / rel; s = p.read_text()
    i = s.index("\nimport ")
    add = "".join(f"\nimport {n};" for n in names if f"import {n};" not in s)
    p.write_text(s[:i] + add + s[i:])
imports(S, ["java.util.Comparator", "java.util.TreeMap", "java.util.ArrayList", "java.util.List", "java.util.Map",
            "org.tzi.use.uml.mm.MAttribute", "org.tzi.use.uml.ocl.expr.Evaluator", "org.tzi.use.uml.ocl.expr.Expression",
            "org.tzi.use.uml.ocl.value.VarBindings", "org.tzi.use.uml.ocl.value.Value", "org.tzi.use.util.soil.VariableEnvironment"])
imports(A, ["java.util.LinkedHashMap", "java.util.Map", "org.tzi.use.uml.mm.MAttribute", "org.tzi.use.uml.mm.MOperation",
            "org.tzi.use.uml.mm.MClass", "org.tzi.use.parser.Symtable", "org.tzi.use.uml.ocl.expr.Expression"])
