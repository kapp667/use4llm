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
package org.tzi.use.uml.mm;

import org.tzi.use.analysis.coverage.AbstractCoverageVisitor;
import org.tzi.use.uml.mm.statemachines.MProtocolTransition;
import org.tzi.use.uml.mm.statemachines.MRegion;
import org.tzi.use.uml.mm.statemachines.MState;
import org.tzi.use.uml.mm.statemachines.MStateMachine;
import org.tzi.use.uml.mm.statemachines.MTransition;
import org.tzi.use.uml.mm.statemachines.MVertex;
import org.tzi.use.uml.ocl.expr.*;
import org.tzi.use.uml.sys.soil.*;

import java.util.*;

/**
 * The classes and data types that can have instances in a model because of one of its imports, and the
 * constants that their code reads.
 * <p>
 * A model can create instances of what it imports by name, directly or through an imported model. An operation
 * of such a class can create instances of further classes, which the import does not name. An instance also
 * belongs to each superclass. The code is every expression and statement of these classifiers: attributes,
 * operations, pre- and postconditions, state machines, invariants and derived association ends.
 */
final class ImportedInstances extends AbstractCoverageVisitor {
    private final Set<MClassifier> classifiers = new LinkedHashSet<>();
    private final Set<String> constants = new LinkedHashSet<>();
    private final Deque<MClassifier> unread = new ArrayDeque<>();

    ImportedInstances(Collection<? extends MClassifier> creatable) {
        super(false);
        creatable.forEach(this::add);
        while (!unread.isEmpty()) {
            read(unread.remove());
        }
    }

    /** @return the names of the constants that <code>e</code> reads */
    static Set<String> constantsReadBy(Expression e) {
        ImportedInstances reads = new ImportedInstances(List.of());
        reads.read(e);
        return reads.constants;
    }

    Set<MClassifier> classifiers() {
        return classifiers;
    }

    Set<String> constants() {
        return constants;
    }

    private void add(MClassifier c) {
        if (classifiers.add(c)) {
            unread.add(c);
        }
    }

    private void read(MClassifier c) {
        c.parents().forEach(this::add);
        for (MAttribute a : c.attributes()) {
            read(a.getDeriveExpression());
            read(a.getInitExpression().orNull());
        }
        for (MOperation op : c.operations()) {
            read(op.expression());
            read(op.getStatement());
            op.preConditions().forEach(p -> read(p.expression()));
            op.postConditions().forEach(p -> read(p.expression()));
        }
        for (MClassInvariant inv : c.model().classInvariants()) {
            if (inv.cls().equals(c)) {
                read(inv.bodyExpression());
            }
        }
        if (c instanceof MClass cls) {
            for (MAssociation assoc : cls.associations()) {
                assoc.associationEnds().forEach(end -> read(end.getDeriveExpression()));
            }
            cls.getOwnedProtocolStateMachines().forEach(this::read);
        }
    }

    private void read(MStateMachine machine) {
        for (MRegion region : machine.getRegions()) {
            for (MVertex v : region.getSubvertices()) {
                if (v instanceof MState s) {
                    read(s.getStateInvariant());
                }
            }
            for (MTransition t : region.getTransitions()) {
                read(t.getGuard());
                if (t instanceof MProtocolTransition p) {
                    read(p.getPreCondition());
                    read(p.getPostCondition());
                }
            }
        }
    }

    private void read(Expression e) {
        if (e != null) {
            e.processWithVisitor(this);
        }
    }

    private void read(MStatement statement) {
        switch (statement) {
            case null -> { }
            case MSequenceStatement s -> s.getStatements().forEach(this::read);
            case MBlockStatement s -> read(s.getBody());
            case MLabelledStatement s -> read(s.getStatement());
            case MEitherStatement s -> s.getBranches().forEach(this::read);
            case MWithStatement s -> {
                read(s.getRange());
                read(s.getBody());
            }
            case MIterationStatement s -> {
                read(s.getRange());
                read(s.getBody());
            }
            case MWhileStatement s -> {
                read(s.getCondition());
                read(s.getBody());
            }
            case MConditionalExecutionStatement s -> {
                read(s.getCondition());
                read(s.getThenStatement());
                read(s.getElseStatement());
            }
            case MAssertStatement s -> {
                read(s.getCondition());
                read(s.getMessage());
            }
            case MAwaitStatement s -> read(s.getCondition());
            case MVariableAssignmentStatement s -> read(s.getValue());
            case MAttributeAssignmentStatement s -> {
                read(s.getObject());
                read(s.getRValue());
            }
            case MObjectOperationCallStatement s -> {
                read(s.getObject());
                Arrays.asList(s.getArguments()).forEach(this::read);
            }
            case MLibraryOperationCallStatement s -> Arrays.asList(s.getArguments()).forEach(this::read);
            case MNewObjectStatement s -> {
                add(s.getObjectClass());
                read(s.getObjectName());
            }
            case MNewLinkObjectStatement s -> {
                add(s.getAssociationClass());
                read(s.getObjectName());
                readLink(s.getParticipants(), s.getQualifiers());
            }
            case MLinkInsertionStatement s -> {
                if (s.getAssociation() instanceof MAssociationClass linkObjects) {
                    add(linkObjects);
                }
                readLink(s.getParticipants(), s.getQualifiers());
            }
            case MLinkDeletionStatement s -> readLink(s.getParticipants(), s.getQualifiers());
            case MObjectDestructionStatement s -> read(s.getToDelete());
            case MEmptyStatement s -> { }
            case MGotoStatement s -> { }
            default -> throw new IllegalArgumentException("An operation body cannot hold " + statement.getClass());
        }
    }

    private void readLink(List<MRValue> participants, List<List<MRValue>> qualifiers) {
        participants.forEach(this::read);
        if (qualifiers != null) {
            qualifiers.stream().filter(Objects::nonNull).flatMap(List::stream).forEach(this::read);
        }
    }

    private void read(MRValue value) {
        switch (value) {
            case MRValueExpression v -> read(v.getExpression());
            case MRValueNewObject v -> read(v.getNewObjectStatement());
            case MRValueNewLinkObject v -> read(v.getNewLinkObjectStatement());
            case MRValueOperationCall v -> read(v.getOperationCallStatement());
            default -> throw new IllegalArgumentException("Unknown value " + value.getClass());
        }
    }

    @Override
    public void visitConstant(ExpConstant exp) {
        constants.add(exp.getName());
    }

    @Override
    protected void addOperationCoverage(MClassifier sourceClassifier, MOperation op) {
        if (op.isConstructor()) {
            add(op.cls());
        }
    }

    // The coverage visitor leaves out the parts below.

    @Override
    public void visitAsType(ExpAsType exp) {
        read(exp.getSourceExpr());
    }

    @Override
    public void visitTupleSelectOp(ExpTupleSelectOp exp) {
        read(exp.getTupleExp());
    }

    @Override
    public void visitIterate(ExpIterate exp) {
        read(exp.getAccuInitializer().initExpr());
        super.visitIterate(exp);
    }

    @Override
    public void visitNavigation(ExpNavigation exp) {
        Arrays.asList(exp.getQualifierExpression()).forEach(this::read);
        super.visitNavigation(exp);
    }

    @Override
    protected void addDataTypeCoverage(MDataType cls) { }

    @Override
    protected void addClassCoverage(MClass cls) { }

    @Override
    protected void addAssociationEndCoverage(MNavigableElement dst) { }

    @Override
    protected void addAssociationCoverage(MAssociation assoc) { }

    @Override
    protected void addAttributeCoverage(MClassifier sourceClassifier, MAttribute att) { }
}
