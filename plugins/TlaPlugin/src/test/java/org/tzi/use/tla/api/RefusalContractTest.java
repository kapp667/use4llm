package org.tzi.use.tla.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** R12: a refusal is its code, its site and its arguments, and its message is the code's template filled in. */
class RefusalContractTest {
	private static int slots(RefusalCode code) {
		return code.format().split("\\{}", -1).length - 1;
	}

	@Test
	void P17_theMessageOfEveryCodeIsItsTemplateWithEachSlotFilledInOrder() {
		for (RefusalCode code : RefusalCode.values()) {
			String[] args = new String[slots(code)];
			StringBuilder expected = new StringBuilder();
			String[] pieces = code.format().split("\\{}", -1);
			for (int i = 0; i < pieces.length; i++) {
				expected.append(pieces[i]);
				if (i < args.length) {
					args[i] = "arg" + i;
					expected.append(args[i]);
				}
			}
			assertEquals(expected.toString(), Refusal.of(code, Site.none(), (Object[]) args).message(), code.name());
		}
	}

	@Test
	void P18_aRefusalWithTooFewArgumentsIsAPluginError() {
		RuntimeException e = assertThrows(RuntimeException.class, () -> Refusal.of(RefusalCode.CONSTANTS_UNSET, Site.none()));
		assertEquals("org.tzi.use.tla.api.PluginError", e.getClass().getName());
		assertEquals("CONSTANTS_UNSET takes 1 arguments, got 0", e.getMessage());
	}

	@Test
	void P18b_aRefusalWithTooManyArgumentsIsAPluginError() {
		RuntimeException e = assertThrows(RuntimeException.class, () -> Refusal.of(RefusalCode.NO_MODEL, Site.none(), "extra"));
		assertEquals("org.tzi.use.tla.api.PluginError", e.getClass().getName());
		assertEquals("NO_MODEL takes 0 arguments, got 1", e.getMessage());
	}

	@Test
	void P19_aRefusalHoldsACodeASiteAndArgumentsAndNoMessageComponent() {
		List<String> names = Arrays.stream(Refusal.class.getRecordComponents()).map(RecordComponent::getName).toList();
		assertEquals(List.of("code", "site", "args"), names);
		assertTrue(!names.contains("message"));
	}
}
