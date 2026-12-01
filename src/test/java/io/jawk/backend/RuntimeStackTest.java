package io.jawk.backend;

/*-
 * ╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲
 * Jawk
 * ჻჻჻჻჻჻
 * Copyright (C) 2006 - 2026 MetricsHub
 * ჻჻჻჻჻჻
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Lesser Public License for more details.
 *
 * You should have received a copy of the GNU General Lesser Public
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/lgpl-3.0.html>.
 * ╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱
 */

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;
import io.jawk.intermediate.GlobalVariableLayout;

/**
 * Tests for the global variable bank of {@link RuntimeStack}.
 */
public class RuntimeStackTest {

	private static GlobalVariableLayout layout(String... names) {
		Map<String, Integer> offsets = new LinkedHashMap<String, Integer>();
		for (int i = 0; i < names.length; i++) {
			offsets.put(names[i], i);
		}
		return GlobalVariableLayout.of(names.length, offsets);
	}

	@Test
	public void setNumGlobalsBindsTheLayout() {
		RuntimeStack stack = new RuntimeStack();

		stack.setNumGlobals(layout("a", "b"));
		stack.setVariable(1, "value", true);

		assertEquals(2, stack.getNumGlobals().length);
		assertTrue(stack.hasGlobalVariable("b"));
		assertFalse(stack.hasGlobalVariable("c"));
		assertEquals("value", stack.getGlobalVariable("b"));
		assertEquals("b", stack.getGlobalName(1));
		assertNull(stack.getGlobalName(2));
		Map<String, Object> expected = new LinkedHashMap<String, Object>();
		expected.put("a", null);
		expected.put("b", "value");
		assertEquals(expected, stack.snapshotGlobalVariables());
	}

	@Test
	public void clearGlobalsDropsTheLayout() {
		RuntimeStack stack = new RuntimeStack();
		stack.setNumGlobals(layout("a"));
		stack.setVariable(0, "value", true);

		stack.clearGlobals();

		assertNull(stack.getNumGlobals());
		assertFalse(stack.hasGlobalVariable("a"));
		assertNull(stack.getGlobalName(0));
		assertTrue(stack.snapshotGlobalVariables().isEmpty());
	}

	@Test
	public void sameLayoutReusesTheClearedGlobals() {
		RuntimeStack stack = new RuntimeStack();
		GlobalVariableLayout layout = layout("a", "b");
		stack.setNumGlobals(layout);
		Object[] first = stack.getNumGlobals();
		stack.setVariable(0, "left", true);
		stack.setVariable(1, "right", true);

		stack.clearGlobals();
		stack.setNumGlobals(layout);

		assertSame(first, stack.getNumGlobals());
		assertEquals(Arrays.asList(null, null), Arrays.asList(stack.getNumGlobals()));
		assertNull(stack.getGlobalVariable("a"));
		assertTrue(stack.hasGlobalVariable("b"));
	}

	@Test
	public void resetAlsoKeepsTheGlobalsForTheSameLayout() {
		RuntimeStack stack = new RuntimeStack();
		GlobalVariableLayout layout = layout("a");
		stack.setNumGlobals(layout);
		Object[] first = stack.getNumGlobals();
		stack.setVariable(0, "value", true);

		stack.reset();
		stack.setNumGlobals(layout);

		assertSame(first, stack.getNumGlobals());
		assertNull(stack.getGlobalVariable("a"));
	}

	@Test
	public void anotherLayoutAllocatesNewGlobals() {
		RuntimeStack stack = new RuntimeStack();
		GlobalVariableLayout layout = layout("a", "b");
		stack.setNumGlobals(layout);
		Object[] first = stack.getNumGlobals();
		stack.clearGlobals();

		// Equal layouts are one object: a layout of other names is another one.
		stack.setNumGlobals(layout("a", "c"));
		Object[] second = stack.getNumGlobals();
		stack.clearGlobals();
		stack.setNumGlobals(layout);

		assertNotSame(first, second);
		assertNotSame(first, stack.getNumGlobals());
		assertNotSame(second, stack.getNumGlobals());
	}

	@Test
	public void reboundGlobalsAreNeverReused() {
		RuntimeStack stack = new RuntimeStack();
		GlobalVariableLayout layout = layout("a");
		stack.setNumGlobals(layout);
		stack.clearGlobals();

		stack.rebindGlobals(Arrays.asList("a", "extra"));
		Object[] rebound = stack.getNumGlobals();
		stack.setGlobalVariable("extra", "kept");
		assertEquals("kept", stack.getGlobalVariable("extra"));
		assertEquals("extra", stack.getGlobalName(1));
		stack.clearGlobals();

		// The values of a merged, by-name layout are left untouched when cleared.
		assertEquals("kept", rebound[1]);
		stack.setNumGlobals(layout);
		assertNotSame(rebound, stack.getNumGlobals());
		assertEquals(1, stack.getNumGlobals().length);
	}

	@Test
	public void rebindGlobalsReplacesACompiledLayout() {
		RuntimeStack stack = new RuntimeStack();
		GlobalVariableLayout layout = layout("a");
		stack.setNumGlobals(layout);
		Object[] compiled = stack.getNumGlobals();

		stack.rebindGlobals(Collections.singletonList("b"));
		Object[] rebound = stack.getNumGlobals();
		stack.clearGlobals();
		stack.setNumGlobals(layout);

		assertNotSame(compiled, rebound);
		assertNotSame(rebound, stack.getNumGlobals());
		assertTrue(stack.hasGlobalVariable("a"));
		assertFalse(stack.hasGlobalVariable("b"));
	}
}
