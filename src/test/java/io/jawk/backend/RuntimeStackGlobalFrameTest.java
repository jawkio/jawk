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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;
import io.jawk.intermediate.GlobalVariableLayout;

/**
 * Tests of the frame of globals that {@link RuntimeStack} binds for an
 * expression evaluated against the retained globals.
 */
public class RuntimeStackGlobalFrameTest {

	private static GlobalVariableLayout layout(String... names) {
		Map<String, Integer> offsets = new LinkedHashMap<String, Integer>();
		for (int i = 0; i < names.length; i++) {
			offsets.put(names[i], Integer.valueOf(i));
		}
		return GlobalVariableLayout.of(names.length, offsets);
	}

	private static RuntimeStack stackWith(String... names) {
		RuntimeStack stack = new RuntimeStack();
		stack.rebindGlobals(Arrays.asList(names));
		return stack;
	}

	@Test
	public void boundFrameIsAddressedByOffsetAndRetainedGlobalsByName() {
		RuntimeStack stack = stackWith("a", "b");
		stack.setGlobalVariable("a", "A");
		stack.setGlobalVariable("b", "B");
		Object[] retained = stack.getNumGlobals();
		Object[] frame = { "frame0" };

		assertFalse(stack.isGlobalFrameBound());
		stack.bindGlobalFrame(frame);

		assertTrue(stack.isGlobalFrameBound());
		assertSame(frame, stack.getNumGlobals());
		assertEquals("frame0", stack.getVariable(0, true));
		stack.setVariable(0, "changed", true);
		assertEquals("changed", frame[0]);
		// the names still stand for the globals kept aside
		assertTrue(stack.hasGlobalVariable("b"));
		assertEquals(Arrays.asList("a", "b"), Arrays.asList(stack.getGlobalNames().toArray()));
		assertEquals("B", stack.getGlobalVariable("b"));
		stack.setGlobalVariable("b", "B2");
		assertEquals("B2", stack.snapshotGlobalVariables().get("b"));
		assertEquals("A", stack.snapshotGlobalVariables().get("a"));

		assertSame(frame, stack.unbindGlobalFrame());
		assertFalse(stack.isGlobalFrameBound());
		assertSame(retained, stack.getNumGlobals());
		assertArrayEquals(new Object[] { "A", "B2" }, stack.getNumGlobals());
	}

	@Test
	public void bindingTwiceIsRefused() {
		RuntimeStack stack = stackWith("a");
		stack.bindGlobalFrame(new Object[1]);

		assertThrows(IllegalStateException.class, () -> stack.bindGlobalFrame(new Object[1]));
	}

	@Test
	public void unbindWithoutFrameReturnsNull() {
		RuntimeStack stack = stackWith("a");

		assertNull(stack.unbindGlobalFrame());
		assertEquals(1, stack.getNumGlobals().length);
	}

	@Test
	public void clearGlobalsDropsFrameAndRetainedGlobals() {
		RuntimeStack stack = stackWith("a");
		stack.bindGlobalFrame(new Object[1]);

		stack.clearGlobals();

		assertFalse(stack.isGlobalFrameBound());
		assertNull(stack.getNumGlobals());
		assertNull(stack.unbindGlobalFrame());
		assertNull(stack.getNumGlobals());
		assertFalse(stack.hasGlobalVariable("a"));
	}

	@Test
	public void clearGlobalsWithBoundFrameKeepsArrayOfCompiledLayoutForReuse() {
		GlobalVariableLayout layout = layout("a", "b");
		RuntimeStack stack = new RuntimeStack();
		stack.setNumGlobals(layout);
		Object[] laidOut = stack.getNumGlobals();
		stack.setGlobalVariable("a", "A");
		stack.bindGlobalFrame(new Object[] { "frame0" });

		stack.clearGlobals();
		stack.setNumGlobals(layout);

		// the array of the layout is reused, cleared: never the frame
		assertSame(laidOut, stack.getNumGlobals());
		assertArrayEquals(new Object[] { null, null }, stack.getNumGlobals());
	}

	@Test
	public void globalsGrownByRetainedNameAreNotReusedForCompiledLayout() {
		GlobalVariableLayout layout = layout("a");
		RuntimeStack stack = new RuntimeStack();
		stack.setNumGlobals(layout);
		stack.retainGlobalVariable("extra", "E");
		assertEquals(2, stack.getNumGlobals().length);

		stack.clearGlobals();
		stack.setNumGlobals(layout);

		assertEquals(1, stack.getNumGlobals().length);
		assertFalse(stack.hasGlobalVariable("extra"));
	}

	@Test
	public void retainGlobalVariableStoresInExistingSlot() {
		RuntimeStack stack = stackWith("a", "b");
		Object[] globals = stack.getNumGlobals();

		stack.retainGlobalVariable("b", "B");
		stack.retainGlobalVariable("b", null);
		stack.retainGlobalVariable("a", "A");

		assertSame(globals, stack.getNumGlobals());
		assertArrayEquals(new Object[] { "A", null }, globals);
	}

	@Test
	public void retainGlobalVariableAddsMissingNameOnlyForValue() {
		RuntimeStack stack = stackWith("a");
		stack.setGlobalVariable("a", "A");

		stack.retainGlobalVariable("unassigned", null);
		assertFalse(stack.hasGlobalVariable("unassigned"));
		assertEquals(1, stack.getNumGlobals().length);

		stack.retainGlobalVariable("b", "B");
		// an uninitialized value may have been assigned: it gets a slot
		stack.retainGlobalVariable("c", RuntimeStack.BLANK);
		stack.retainGlobalVariable("c", "C");

		assertArrayEquals(new Object[] { "A", "B", "C" }, stack.getNumGlobals());
		assertEquals("b", stack.getGlobalName(1));
		assertEquals("C", stack.getGlobalVariable("c"));
		Map<String, Object> snapshot = stack.snapshotGlobalVariables();
		assertEquals(Arrays.asList("a", "b", "c"), Arrays.asList(snapshot.keySet().toArray()));
	}

	@Test
	public void retainGlobalVariableStartsFromNoGlobals() {
		RuntimeStack stack = new RuntimeStack();

		stack.retainGlobalVariable("a", "A");

		assertArrayEquals(new Object[] { "A" }, stack.getNumGlobals());
		assertEquals("A", stack.getGlobalVariable("a"));
	}

	@Test
	public void retainGlobalVariableGrowsRetainedGlobalsWhileFrameIsBound() {
		RuntimeStack stack = stackWith("a");
		Object[] frame = { "frame0" };
		stack.bindGlobalFrame(frame);

		stack.retainGlobalVariable("b", "B");

		assertSame(frame, stack.getNumGlobals());
		assertEquals("B", stack.getGlobalVariable("b"));
		stack.unbindGlobalFrame();
		assertArrayEquals(new Object[] { null, "B" }, stack.getNumGlobals());
	}
}
