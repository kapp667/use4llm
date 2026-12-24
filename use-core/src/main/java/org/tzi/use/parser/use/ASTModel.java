/*
 * USE - UML based specification environment
 * Copyright (C) 1999-2004 Mark Richters, University of Bremen
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.tzi.use.parser.use;

import java.util.LinkedHashMap;
import java.util.Map;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.parser.Symtable;
import org.antlr.runtime.Token;
import org.tzi.use.parser.Context;
import org.tzi.use.parser.ImportContext;
import org.tzi.use.parser.SemanticException;
import org.tzi.use.parser.ocl.ASTEnumTypeDefinition;
import org.tzi.use.parser.use.statemachines.ASTSignal;
import org.tzi.use.uml.mm.*;
import org.tzi.use.uml.mm.commonbehavior.communications.MSignal;
import org.tzi.use.uml.ocl.type.EnumType;

import org.tzi.use.parser.ocl.ASTExpression;
import org.tzi.use.parser.ocl.ASTType;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.type.CollectionType;
import org.tzi.use.uml.ocl.type.Type;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Node of the abstract syntax tree constructed by the parser.
 *
 * @author Mark Richters
 * @author Lars Hamann
 * @author Stefan Schoon
 * @author Matthias Marschalk
 */
public class ASTModel extends ASTAnnotatable {
    private final Token fName;
    private final List<ASTImportStatement> importStatements;
    private final List<ASTEnumTypeDefinition> fEnumTypeDefs;
    private final List<ASTDataType> fDataTypes;
    private final List<ASTClass> fClasses;
    private final List<ASTAssociationClass> fAssociationClasses;
    private final List<ASTAssociation> fAssociations;
    private final List<ASTSignal> signals;
    private final List<ASTConstraintDefinition> fConstraints;
    private final List<ASTPrePost> fPrePosts;

    public ASTModel(Token name) {
        fName = name;
        fEnumTypeDefs = new ArrayList<>();
        fDataTypes = new ArrayList<>();
        fClasses = new ArrayList<>();
        fAssociationClasses = new ArrayList<>();
        fAssociations = new ArrayList<>();
        fConstraints = new ArrayList<>();
        fPrePosts = new ArrayList<>();
        signals = new ArrayList<>();
        importStatements = new ArrayList<>();
    }

    public void addImportStatement(ASTImportStatement imps) {
        this.importStatements.add(imps);
    }

    private record ConstantDecl(Token name, ASTType type) {}
    private record AssumptionDecl(Token name, ASTExpression expr) {}
    private final List<ConstantDecl> fConstants = new ArrayList<>();
    private final List<AssumptionDecl> fAssumptions = new ArrayList<>();

    public void addConstant(Token name, ASTType type) {
        fConstants.add(new ConstantDecl(name, type));
    }

    private record RefinementMap(Token cls, Token attr, ASTExpression expr) {}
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

    public void addAssumption(Token name, ASTExpression expr) {
        fAssumptions.add(new AssumptionDecl(name, expr));
    }

    private static boolean isConstantType(Type t) {
        if (t.isTypeOfSet()) {
            t = ((CollectionType) t).elemType();
        }
        return t.isTypeOfInteger() || t.isTypeOfBoolean() || t.isTypeOfString();
    }

    private void genConstants(Context ctx, MModel model) {
        Set<String> imported = new HashSet<>(model.constants().keySet());
        for (ConstantDecl c : fConstants) {
            String name = c.name().getText();
            try {
                Type t = c.type().gen(ctx);
                if (!isConstantType(t)) {
                    throw new SemanticException(c.name(), "Constant `" + name + "' has type `" + t
                            + "'. A constant has type Integer, Boolean, String, or a Set of one of them.");
                }
                if (model.constantType(name) != null) {
                    throw new SemanticException(c.name(), "Constant `" + name + "' is already declared"
                            + (imported.contains(name) ? " in an imported model." : "."));
                }
                model.addConstant(name, t);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            }
        }
    }

    /** A constant hides an attribute or role of the same name in an expression, so the model cannot have both. */
    private static void checkConstantName(Context ctx, MModel model, Token position, String kind, String name) {
        for (MClass cls : model.getClassesIncludingImports()) {
            if (cls.attribute(name, true) != null || cls.navigableEnd(name) != null) {
                ctx.reportError(position, kind + " `" + name + "' has the name of an attribute or role of class `"
                        + cls.name() + "'.");
            }
        }
    }

    private void genAssumptions(Context ctx, MModel model) {
        Set<String> imported = new LinkedHashSet<>(model.constants().keySet());
        for (ConstantDecl c : fConstants) {
            checkConstantName(ctx, model, c.name(), "Constant", c.name().getText());
            imported.remove(c.name().getText());
        }
        for (String name : imported) {
            checkConstantName(ctx, model, fName, "Imported constant", name);
        }
        for (AssumptionDecl a : fAssumptions) {
            String name = a.name().getText();
            try {
                Expression e = a.expr().gen(ctx);
                if (!e.type().isTypeOfBoolean()) {
                    throw new SemanticException(a.name(), "Assumption `" + name + "' has type `" + e.type()
                            + "'. An assumption must be of type Boolean.");
                }
                if (!model.addAssumption(name, e)) {
                    throw new SemanticException(a.name(), "Assumption `" + name + "' is already declared.");
                }
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            }
        }
    }

    public void addEnumTypeDef(ASTEnumTypeDefinition etd) {
        fEnumTypeDefs.add(etd);
    }

    public void addDataType(ASTDataType dtp) {
        fDataTypes.add(dtp);
    }

    public void addClass(ASTClass cls) {
        fClasses.add(cls);
    }

    public void addAssociationClass(ASTAssociationClass assocCls) {
        fAssociationClasses.add(assocCls);
    }

    public void addAssociation(ASTAssociation assoc) {
        fAssociations.add(assoc);
    }

    public void addConstraint(ASTConstraintDefinition cons) {
        fConstraints.add(cons);
    }

    public void addPrePost(ASTPrePost ppc) {
        fPrePosts.add(ppc);
    }

    public void addSignal(ASTSignal s) {
        this.signals.add(s);
    }

    public List<ASTDataType> getfDataTypes() {
        return fDataTypes;
    }

    public MModel gen(Context ctx) {
        MModel model = ctx.modelFactory().createModel(fName.getText());
        model.setFilename(ctx.filename());
        ctx.setModel(model);

        this.genAnnotations(model);

        // (0) import external models
        Set<String> modelsWithErrors = new HashSet<>();
        for (ASTImportStatement imp : importStatements) {
            if (imp != null) {
                try {
                    ImportContext importContext = new ImportContext(ctx.getfFileUri().toString(), modelsWithErrors);
                    imp.resolveAndImport(importContext, ctx, model);
                } catch (SemanticException ex) {
                    ctx.reportError(ex);
                } catch (MInvalidModelException | IOException e) {
                    ctx.reportError(fName, e);
                }
            }
        }

        genModelElements(ctx, model);

        return model;
    }

    public MModel genImported(ImportContext importContext, Context localContext) {
        MModel model = localContext.modelFactory().createModel(fName.getText());
        model.setFilename(localContext.filename());
        localContext.setModel(model);

        this.genAnnotations(model);

        // (0) import external models
        for (ASTImportStatement imp : importStatements) {
            if (imp != null) {
                try {
                    imp.resolveAndImport(importContext, localContext, model);
                } catch (SemanticException e) {
                    localContext.reportError(e);
                } catch (MInvalidModelException | IOException e) {
                    localContext.reportError(fName, e);
                }
            }
        }

        genModelElements(localContext, model);

        return model;
    }

    public void genModelElements(Context ctx, MModel model) {
        // (1a) add user-defined types to model
        for (ASTEnumTypeDefinition e : fEnumTypeDefs) {
            EnumType enm;
            try {
                enm = e.gen(ctx);
                model.addEnumType(enm);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            } catch (MInvalidModelException ex) {
                ctx.reportError(fName, ex);
            }
        }

        // (1a') add model constants. Their types are built-in types.
        genConstants(ctx, model);

        // (1b) add empty data types to model
        Iterator<ASTDataType> dIt = fDataTypes.iterator();
        while (dIt.hasNext()) {
            ASTDataType d = dIt.next();
            try {
                MDataType dtp = d.genEmptyDataType(ctx);
                model.addDataType(dtp);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
                dIt.remove();
            } catch (MInvalidModelException ex) {
                ctx.reportError(fName, ex);
                dIt.remove();
            }
        }

        // (1b) add empty classes to model
        Iterator<ASTClass> cIt = fClasses.iterator();
        while (cIt.hasNext()) {
            ASTClass c = cIt.next();

            try {
                MClass cls = c.genEmptyClass(ctx);
                model.addClass(cls);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
                cIt.remove();
            } catch (MInvalidModelException ex) {
                ctx.reportError(fName, ex);
                cIt.remove();
            }
        }

        // (1c) add empty association classes to model
        Iterator<ASTAssociationClass> acIt = fAssociationClasses.iterator();
        while (acIt.hasNext()) {
            ASTAssociationClass ac = acIt.next();
            try {
                // The association class can just be added as a class so far,
                // because to keep the order of generating a model.
                // The association class will be added as an association in step 3b.
                MAssociationClass assocCls = ac.genEmptyAssocClass(ctx);
                model.addClass(assocCls);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
                acIt.remove();
            } catch (MInvalidModelException ex) {
                ctx.reportError(fName, ex);
                acIt.remove();
            }
        }

        // (1c) add empty signals to model
        {
            Iterator<ASTSignal> iter = this.signals.iterator();
            while (iter.hasNext()) {
                ASTSignal s = iter.next();

                try {
                    MSignal signal = s.genEmptySignal(ctx);
                    model.addSignal(signal);
                } catch (SemanticException ex) {
                    ctx.reportError(ex);
                    iter.remove();
                } catch (MInvalidModelException e1) {
                    ctx.reportError(s.getName(), e1);
                    iter.remove();
                }
            }
        }

        // (2a) add attributes and set generalization
        // relationships. The names of all data types are known at this
        // point
        for (ASTDataType d : fDataTypes) {
            d.genAttributesOperationSignaturesAndGenSpec(ctx);
        }

        // (2a) add attributes and set generalization
        // relationships. The names of all classes are known at this
        // point
        for (ASTClass c : fClasses) {
            c.genAttributesOperationSignaturesAndGenSpec(ctx);
        }

        // (2b) add attributes and set generalization
        // relationships of the association classes.
        // The names of all classes are known at this point
        for (ASTAssociationClass ac : fAssociationClasses) {
            ac.genAttributesOperationSignaturesAndGenSpec(ctx);
        }

        // (2c) add attributes and set generalization relationships
        // of signals
        for (ASTSignal s : signals) {
            s.genAttributesAndGenSpec(ctx);
        }

        // (3a) add associations. Classes are known and can be
        // referenced by role names.
        for (ASTAssociation a : fAssociations) {
            try {
                a.gen(ctx, model);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            }
        }

        for (ASTClass c : fClasses) {
            c.genStateMachinesAndStates(ctx);
        }

        for (ASTAssociationClass ac : fAssociationClasses) {
            ac.genStateMachinesAndStates(ctx);
        }

        // (3b) add association classes as associations.
        // Classes are known and can be referenced by role names.
        for (ASTAssociationClass ac : fAssociationClasses) {
            try {
                // The association class is now added as an association.
                // It is added here to keep the order of generating a model.
                // The association class is already added as a class in step 1c.
                MAssociationClass assocClass = ac.genAssociation(ctx);
                model.addAssociation(assocClass);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            } catch (MInvalidModelException ex) {
                ctx.reportError(fName, ex);
            }
        }

        // (3c) Generalization of association classes might leave out new
        // rolenames. Add them from parent.
        for (ASTAssociationClass ac : fAssociationClasses) {
            try {
                ac.genAssociationFinal(ctx);
            } catch (MInvalidModelException ex) {
                ctx.reportError(fName, ex);
            }
        }

        // (3c) add associationEnd specific constraints, e. g. subsets
        // Role names are known and can be subset
        for (ASTAssociation a : fAssociations) {
            try {
                a.genEndConstraints(ctx);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            }
        }

        // (3c) add associationEnd specific constraints, e. g. subsets
        // Role names are known and can be subset
        for (ASTAssociationClass a : fAssociationClasses) {
            try {
                a.genEndConstraints(ctx);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            }
        }

        // (4a) generate bodies of data types
        for (ASTDataType d : fDataTypes) {
            d.genOperationBodiesAndDerivedAttributes(ctx);
        }

        // (4a) generate bodies of association and non-association classes
        // All class interfaces are known and association features
        // are available for expressions.
        for (ASTClass c : fClasses) {
            c.genOperationBodiesAndDerivedAttributes(ctx);
        }

        for (ASTAssociationClass ac : fAssociationClasses) {
            ac.genOperationBodiesAndDerivedAttributes(ctx);
        }

        // (4b) generate constraints of association and non-association data types
        // All data type interfaces are known and association features
        // are available for expressions.
        for (ASTDataType d : fDataTypes) {
            d.genConstraints(ctx);
        }

        // (4b) generate constraints of association and non-association classes
        // All class interfaces are known and association features
        // are available for expressions.
        for (ASTClass c : fClasses) {
            c.genConstraints(ctx);
        }

        for (ASTAssociationClass ac : fAssociationClasses) {
            ac.genConstraints(ctx);
        }

        // (5a) generate global constraints. All class interfaces are
        // known and association features are available for
        // expressions.
        for (ASTConstraintDefinition c : fConstraints) {
            c.gen(ctx);
        }

        // (5a') check constant names and generate assumptions
        genAssumptions(ctx, model);

        // (5b) generate pre-/postconditions.
        for (ASTPrePost ppc : fPrePosts) {
            try {
                ppc.gen(ctx);
            } catch (SemanticException ex) {
                ctx.reportError(ex);
            }
        }

        // (5c) check refines atomic, once every pre- and postcondition is known
        genRefinement(ctx, model);

        // Gen transitions
        for (ASTClass c : fClasses) {
            c.genStateMachineTransitions(ctx);
        }

        for (ASTAssociationClass ac : fAssociationClasses) {
            ac.genStateMachineTransitions(ctx);
        }
    }

    public String toString() {
        return "(" + fName + ")";
    }
}
