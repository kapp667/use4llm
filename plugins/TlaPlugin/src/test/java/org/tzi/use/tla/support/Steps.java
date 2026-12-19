package org.tzi.use.tla.support;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.List;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.RemovedByCode;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.read.ConstantValues;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.read.ReadTestPort;
import org.tzi.use.tla.read.Valued;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.ocl.type.TypeFactory;
import org.tzi.use.uml.ocl.value.IntegerValue;
import org.tzi.use.uml.ocl.value.SetValue;
import org.tzi.use.uml.ocl.value.Value;

/** Reads and refuses models for the tests of the settings steps (U3). */
public final class Steps {
	private Steps() {
	}

	/** A refusal code that U3 adds. Looked up by name so that a missing code fails at run time, not at compile time. */
	public static RefusalCode code(String name) {
		return RefusalCode.valueOf(name);
	}

	public static Value ints(int... values) {
		Value[] vs = new Value[values.length];
		for (int i = 0; i < values.length; i++) {
			vs[i] = IntegerValue.valueOf(values[i]);
		}
		return new SetValue(TypeFactory.mkInteger(), vs);
	}

	/** The constants of probe-constants.use: N and the set K. */
	public static Valued constProbe(int n, int... k) {
		return new Valued(Map.of("N", IntegerValue.valueOf(n), "K", ints(k)));
	}

	public static Outcome<LoweredModel> read(MModel model, ConstantValues constants, Set<RefusalCode> disabled) {
		return ReadTestPort.read(Optional.of(model), constants, disabled);
	}

	public static Outcome<LoweredModel> read(String useText) {
		return read(Models.compile(useText), new NoConstants(), Set.of());
	}

	public static Outcome<LoweredModel> readFile(String handoverRelative) {
		return read(Models.compile(Env.model(handoverRelative)), new NoConstants(), Set.of());
	}

	/** The refusal with this code, or null: a refusal of the whole model, or a cause of an element that the slice removed. */
	public static Refusal find(Outcome<LoweredModel> outcome, RefusalCode code, String element) {
		List<Refusal> all = outcome instanceof Ok<LoweredModel> ok
				? ok.value().slice().entries().stream().filter(e -> e.status() instanceof RemovedByCode)
						.flatMap(e -> ((RemovedByCode) e.status()).causes().toList().stream()).toList()
				: outcome instanceof Refused<LoweredModel> refused ? refused.refusals().toList() : List.<Refusal>of();
		return all.stream().filter(r -> r.code() == code && r.site().element().equals(element)).findFirst().orElse(null);
	}

	/** A one-class model whose body is the given operation text. */
	public static String withOp(String ops) {
		return "model R\n\n@tla(objects=\"1\", step=\"new\")\nclass C\nattributes\n  n : Integer init: 0\n  b : Boolean init: true\n"
				+ "  q : Sequence(Integer) init: Sequence{1}\n  st : Set(Integer) init: Set{1}\noperations\n" + ops + "end\n\n"
				+ "@tla(objects=\"2\")\nclass D\nend\n";
	}

	public static String stepOp(String name, String body) {
		return "  @tla(step=\"call\")\n  " + name + "()\n  begin\n    " + body + "\n  end\n";
	}
}
