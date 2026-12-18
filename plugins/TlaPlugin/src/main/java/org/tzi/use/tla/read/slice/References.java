package org.tzi.use.tla.read.slice;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.tzi.use.tla.api.ActionConstraint;
import org.tzi.use.tla.api.Always;
import org.tzi.use.tla.api.AssocRef;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.Eventually;
import org.tzi.use.tla.api.InfinitelyOften;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LeadsTo;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.StateConstraint;
import org.tzi.use.tla.api.StateReduction;
import org.tzi.use.tla.api.TemporalProperty;
import org.tzi.use.tla.api.TypeRef;
import org.tzi.use.tla.api.View;

/**
 * The reference set of each lowered element. Pure. Every switch covers its sealed type with no default branch, so a
 * new Ir variant fails the compile until it has its references. bodies: the body of each operation that a call can
 * reach, for the transitive reads and writes of a call. transitive: a call adds the callee's references, and a process
 * set adds those of its procedures. Without it a call adds the callee only, so the walk names the callee as the cause.
 */
final class References {
	private final Map<OpRef, Ir.Body> bodies;
	private final boolean transitive;

	References(Map<OpRef, Ir.Body> bodies, boolean transitive) {
		this.bodies = Map.copyOf(bodies);
		this.transitive = transitive;
	}

	/** Preconditions, parameter domains and body, with the writes of the body. */
	Refs of(Ir.Action a) {
		Acc acc = new Acc();
		switch (a) {
			case Ir.CreateStep c -> acc.classes.add(c.cls());
			case Ir.CallStep c -> {
				acc.classes.add(c.op().cls());
				c.pres().forEach(acc::expr);
				c.params().values().forEach(acc::expr);
				acc.body(c.body(), true);
			}
			case Ir.CallRecords c -> {
				acc.classes.add(c.op().cls());
				c.pres().forEach(acc::expr);
				c.params().values().forEach(acc::expr);
				acc.body(c.body(), true);
			}
			case Ir.Processes p -> {
				acc.classes.add(p.op().cls());
				acc.body(p.body(), true);
				if (transitive) {
					p.procedures().forEach(q -> acc.body(q.body(), true));
				}
			}
		}
		return acc.refs();
	}

	/** The body and its frame locals. */
	Refs of(Ir.Procedure p) {
		Acc acc = new Acc();
		acc.classes.add(p.op().cls());
		acc.body(p.body(), true);
		return acc.refs();
	}

	/** The context class and the formula, EnabledOf included. */
	Refs of(Ir.Invariant i) {
		Acc acc = new Acc();
		acc.classes.add(i.context());
		acc.formula(i.body());
		return acc.refs();
	}

	Refs of(Ir.Query q) {
		Acc acc = new Acc();
		acc.classes.add(q.op().cls());
		acc.expr(q.body());
		return acc.refs();
	}

	/** The owning class, the type and the init: expression. */
	Refs of(Ir.AttrVar a) {
		Acc acc = new Acc();
		acc.classes.add(a.attr().cls());
		acc.type(a.type());
		a.init().ifPresent(acc::expr);
		return acc.refs();
	}

	/** The classes of both ends. */
	Refs of(Ir.AssocVar a) {
		Acc acc = new Acc();
		acc.classes.add(a.first().cls());
		acc.classes.add(a.second().cls());
		return acc.refs();
	}

	Refs of(TemporalProperty t) {
		Acc acc = new Acc();
		switch (t) {
			case Always x -> acc.ops.add(x.query());
			case Eventually x -> acc.ops.add(x.query());
			case InfinitelyOften x -> acc.ops.add(x.query());
			case LeadsTo x -> {
				acc.ops.add(x.from());
				acc.ops.add(x.to());
			}
		}
		return acc.refs();
	}

	Refs of(StateReduction r) {
		Acc acc = new Acc();
		switch (r) {
			case View x -> acc.ops.add(x.query());
			case ActionConstraint x -> acc.ops.add(x.query());
			case StateConstraint x -> acc.ops.add(x.query());
		}
		return acc.refs();
	}

	/** Each mapped attribute and each mapped expression. */
	Refs of(Ir.Refinement m) {
		Acc acc = new Acc();
		for (Ir.Mapped x : m.maps()) {
			acc.attrs.add(x.attr());
			acc.expr(x.value());
		}
		return acc.refs();
	}

	/** The await of a step. */
	Refs of(Ir.Step s) {
		Acc acc = new Acc();
		s.await().ifPresent(acc::expr);
		return acc.refs();
	}

	/** Reads, for the init projection. A call reads its arguments and the callee's transitive reads. */
	Refs of(Ir.Stmt s) {
		Acc acc = new Acc();
		acc.stmt(s, false);
		return acc.refs();
	}

	/** Writes, for the init projection. A call writes the callee's transitive writes. */
	Refs writes(Ir.Stmt s) {
		Acc acc = new Acc();
		acc.writes(s, new HashSet<>());
		return acc.refs();
	}

	private final class Acc {
		final Set<TypeRef> types = new LinkedHashSet<>();
		final Set<ClassRef> classes = new LinkedHashSet<>();
		final Set<Ir.AttrRef> attrs = new LinkedHashSet<>();
		final Set<AssocRef> assocs = new LinkedHashSet<>();
		final Set<OpRef> ops = new LinkedHashSet<>();
		final Set<String> locals = new LinkedHashSet<>();
		private final Set<OpRef> entered = new HashSet<>();

		Refs refs() {
			return new Refs(types, classes, attrs, assocs, ops, locals);
		}

		/** Reads, and the writes too when withWrites holds, of every step of the body. */
		void body(Ir.Body b, boolean withWrites) {
			for (Ir.Step s : b.steps()) {
				s.await().ifPresent(this::expr);
				s.stmts().forEach(x -> stmt(x, withWrites));
			}
		}

		void stmts(List<Ir.Stmt> xs, boolean withWrites) {
			xs.forEach(x -> stmt(x, withWrites));
		}

		void stmt(Ir.Stmt s, boolean withWrites) {
			switch (s) {
				case Ir.AssignAttr x -> {
					expr(x.receiver());
					expr(x.value());
					if (withWrites) {
						attrs.add(x.attr());
					}
				}
				case Ir.AssignLocal x -> {
					expr(x.value());
					if (withWrites) {
						locals.add(x.v().name());
					}
				}
				case Ir.If x -> {
					expr(x.cond());
					stmts(x.then(), withWrites);
					stmts(x.otherwise(), withWrites);
				}
				case Ir.Assert x -> expr(x.cond());
				case Ir.Skip x -> {
				}
				case Ir.Create x -> {
					if (withWrites) {
						classes.add(x.cls());
						locals.add(x.target().name());
					}
				}
				case Ir.LinkInsert x -> {
					expr(x.first());
					expr(x.second());
					if (withWrites) {
						assocs.add(new AssocRef(x.assoc()));
					}
				}
				case Ir.Goto x -> {
				}
				case Ir.Either x -> x.branches().forEach(b -> {
					b.await().ifPresent(this::expr);
					stmts(b.stmts(), withWrites);
				});
				case Ir.With x -> {
					expr(x.range());
					x.await().ifPresent(this::expr);
					stmts(x.stmts(), withWrites);
				}
				case Ir.ProcCall x -> {
					ops.add(x.callee());
					expr(x.receiver());
					x.args().forEach(this::expr);
					Ir.Body callee = bodies.get(x.callee());
					if (transitive && callee != null && entered.add(x.callee())) {
						body(callee, withWrites);
					}
				}
			}
		}

		/** The writes of a statement, with the callee's transitive writes for a call. */
		void writes(Ir.Stmt s, Set<OpRef> seen) {
			switch (s) {
				case Ir.AssignAttr x -> attrs.add(x.attr());
				case Ir.AssignLocal x -> locals.add(x.v().name());
				case Ir.If x -> {
					x.then().forEach(y -> writes(y, seen));
					x.otherwise().forEach(y -> writes(y, seen));
				}
				case Ir.Assert x -> {
				}
				case Ir.Skip x -> {
				}
				case Ir.Create x -> {
					classes.add(x.cls());
					locals.add(x.target().name());
				}
				case Ir.LinkInsert x -> assocs.add(new AssocRef(x.assoc()));
				case Ir.Goto x -> {
				}
				case Ir.Either x -> x.branches().forEach(b -> b.stmts().forEach(y -> writes(y, seen)));
				case Ir.With x -> x.stmts().forEach(y -> writes(y, seen));
				case Ir.ProcCall x -> {
					Ir.Body callee = bodies.get(x.callee());
					if (callee != null && seen.add(x.callee())) {
						callee.steps().forEach(st -> st.stmts().forEach(y -> writes(y, seen)));
					}
				}
			}
		}

		void formula(Ir.Formula f) {
			switch (f) {
				case Ir.Holds x -> expr(x.expr());
				case Ir.Not x -> formula(x.f());
				case Ir.And x -> {
					formula(x.a());
					formula(x.b());
				}
				case Ir.Or x -> {
					formula(x.a());
					formula(x.b());
				}
				case Ir.Implies x -> {
					formula(x.a());
					formula(x.b());
				}
				case Ir.ForAllObj x -> {
					classes.add(x.cls());
					formula(x.body());
				}
				case Ir.ExistsObj x -> {
					classes.add(x.cls());
					formula(x.body());
				}
				case Ir.EnabledOf x -> {
					expr(x.receiver());
					ops.add(x.process());
				}
			}
		}

		void type(Ir.TypeTag t) {
			switch (t) {
				case Ir.IntT x -> {
				}
				case Ir.BoolT x -> {
				}
				case Ir.StrT x -> {
				}
				case Ir.ObjT x -> classes.add(x.cls());
				case Ir.SetT x -> type(x.elem());
				case Ir.SeqT x -> type(x.elem());
				case Ir.MapT x -> {
					type(x.key());
					type(x.value());
				}
				case Ir.TupleT x -> x.parts().forEach(p -> type(p.value()));
			}
		}

		void exprs(List<Ir.Expr> xs) {
			xs.forEach(this::expr);
		}

		void expr(Ir.Expr e) {
			switch (e) {
				case Ir.IntLit x -> {
				}
				case Ir.BoolLit x -> {
				}
				case Ir.StrLit x -> {
				}
				case Ir.UndefLit x -> {
				}
				case Ir.SetLit x -> exprs(x.elements());
				case Ir.SeqLit x -> exprs(x.elements());
				case Ir.VarRead x -> locals.add(x.name());
				case Ir.AttrRead x -> {
					expr(x.receiver());
					attrs.add(x.attr());
				}
				case Ir.ConstRef x -> {
				}
				case Ir.Arith x -> exprs(List.of(x.a(), x.b()));
				case Ir.Compare x -> exprs(List.of(x.a(), x.b()));
				case Ir.BoolOp x -> exprs(x.args());
				case Ir.IsUndef x -> expr(x.e());
				case Ir.SetOp x -> exprs(List.of(x.x(), x.s()));
				case Ir.Quant x -> exprs(List.of(x.s(), x.body()));
				case Ir.AnyOf x -> exprs(List.of(x.s(), x.body()));
				case Ir.IfThen x -> exprs(List.of(x.cond(), x.then(), x.otherwise()));
				case Ir.Let x -> exprs(List.of(x.value(), x.body()));
				case Ir.Unary x -> expr(x.e());
				case Ir.Binary x -> exprs(List.of(x.a(), x.b()));
				case Ir.Range x -> exprs(List.of(x.lo(), x.hi()));
				case Ir.Filter x -> exprs(List.of(x.s(), x.body()));
				case Ir.SetMap x -> exprs(List.of(x.s(), x.body()));
				case Ir.FirstMatch x -> exprs(List.of(x.s(), x.body()));
				case Ir.QueryCall x -> {
					ops.add(x.op());
					expr(x.receiver());
					exprs(x.args());
				}
				case Ir.AllOf x -> classes.add(x.cls());
				case Ir.SubSeq x -> exprs(List.of(x.s(), x.lo(), x.hi()));
				case Ir.SortBy x -> exprs(List.of(x.s(), x.key()));
				case Ir.RecordLit x -> x.parts().forEach(p -> expr(p.value()));
				case Ir.FieldRead x -> expr(x.t());
				case Ir.MapLit x -> {
					exprs(x.keys());
					exprs(x.values());
				}
				case Ir.MapPut x -> exprs(List.of(x.m(), x.k(), x.v()));
			}
		}
	}
}
