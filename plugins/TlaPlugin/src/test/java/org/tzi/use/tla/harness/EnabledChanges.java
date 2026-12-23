package org.tzi.use.tla.harness;

import java.util.regex.Pattern;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.Module;

/** The broken variant of the U10 claim b-60. An edit that leaves the text unchanged fails and names the mutation. */
public final class EnabledChanges {
	private EnabledChanges() {
	}

	/** ENABLED of the process action becomes ENABLED of its first step: a worker past its first label reads as blocked. */
	public static SpecChange firstStepOnly() {
		return new SpecChange(spec -> {
			String edited = spec.main().tla().replace("ENABLED W_run_can(", "ENABLED W_run_can_Acq(");
			if (edited.equals(spec.main().tla())) {
				throw new IllegalStateException("mutation EnabledFirstStepOnly leaves the spec unchanged: no text " + Pattern.quote("ENABLED W_run_can("));
			}
			return new GeneratedSpec(new Module(spec.main().name(), edited), spec.atomic(), spec.cfg(), spec.actions());
		});
	}
}
