package io.jawk.intermediate;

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
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.Test;
import io.jawk.Awk;
import io.jawk.AwkExpression;
import io.jawk.AwkProgram;

/**
 * Tests for {@link GlobalVariableLayout} and its caching by {@link AwkTuples}.
 */
public class GlobalVariableLayoutTest {

	@Test
	public void ofOrdersNamesAndOffsetsByOffset() {
		Map<String, Integer> offsets = new LinkedHashMap<String, Integer>();
		offsets.put("c", 3);
		offsets.put("a", 0);
		offsets.put("b", 1);

		GlobalVariableLayout layout = GlobalVariableLayout.of(4, offsets);

		assertEquals(4, layout.size());
		assertEquals(Arrays.asList("a", "b", null, "c"), layout.getNamesByOffset());
		assertEquals(Arrays.asList("a", "b", "c"), new ArrayList<String>(layout.getOffsetsByName().keySet()));
		assertEquals(Integer.valueOf(3), layout.getOffsetsByName().get("c"));
	}

	@Test
	public void ofIgnoresOffsetsOutsideTheLayout() {
		Map<String, Integer> offsets = new LinkedHashMap<String, Integer>();
		offsets.put("negative", -1);
		offsets.put("kept", 0);
		offsets.put("beyond", 1);

		GlobalVariableLayout layout = GlobalVariableLayout.of(1, offsets);

		assertEquals(Collections.singletonList("kept"), layout.getNamesByOffset());
		assertEquals(Collections.singletonMap("kept", 0), layout.getOffsetsByName());
	}

	@Test
	public void ofAcceptsMissingOffsetMap() {
		GlobalVariableLayout layout = GlobalVariableLayout.of(2, null);

		assertEquals(Arrays.asList(null, null), layout.getNamesByOffset());
		assertTrue(layout.getOffsetsByName().isEmpty());
	}

	@Test
	public void layoutIsReadOnly() {
		GlobalVariableLayout layout = GlobalVariableLayout.of(1, Collections.singletonMap("a", 0));

		assertThrows(UnsupportedOperationException.class, () -> layout.getNamesByOffset().set(0, "b"));
		assertThrows(UnsupportedOperationException.class, () -> layout.getOffsetsByName().put("b", 0));
	}

	@Test
	public void compiledExpressionBuildsItsLayoutOnce() throws Exception {
		AwkExpression expression = new Awk().compileExpression("(total = total + $1) count");
		int numGlobals = numGlobals(expression);

		GlobalVariableLayout layout = expression.getGlobalVariableLayout(numGlobals);

		assertSame(layout, expression.getGlobalVariableLayout(numGlobals));
		assertEquals(numGlobals, layout.size());
		for (Map.Entry<String, Integer> entry : expression.getGlobalVariableOffsetMap().entrySet()) {
			assertEquals(entry.getKey(), layout.getNamesByOffset().get(entry.getValue()));
			assertEquals(entry.getValue(), layout.getOffsetsByName().get(entry.getKey()));
		}
		assertTrue(layout.getOffsetsByName().containsKey("total"));
		assertTrue(layout.getOffsetsByName().containsKey("count"));
	}

	@Test
	public void compiledProgramBuildsItsLayoutOnce() throws Exception {
		AwkProgram program = new Awk().compile("{ total += $1 } END { print total }");
		int numGlobals = numGlobals(program);

		GlobalVariableLayout layout = program.getGlobalVariableLayout(numGlobals);

		assertSame(layout, program.getGlobalVariableLayout(numGlobals));
		assertTrue(layout.getOffsetsByName().containsKey("total"));
	}

	@Test
	public void concurrentFirstUsesGetTheSameLayout() throws Exception {
		int threads = 8;
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		try {
			for (int round = 0; round < 50; round++) {
				AwkExpression expression = new Awk().compileExpression("total + count");
				int numGlobals = numGlobals(expression);
				CountDownLatch start = new CountDownLatch(1);
				List<Future<GlobalVariableLayout>> results = new ArrayList<Future<GlobalVariableLayout>>();
				for (int i = 0; i < threads; i++) {
					results.add(executor.submit(() -> {
						start.await();
						return expression.getGlobalVariableLayout(numGlobals);
					}));
				}
				start.countDown();
				GlobalVariableLayout expected = results.get(0).get();
				for (Future<GlobalVariableLayout> result : results) {
					assertSame(expected, result.get());
				}
			}
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	public void layoutIsRebuiltForAnotherNumberOfGlobals() throws Exception {
		AwkExpression expression = new Awk().compileExpression("total + 1");
		int numGlobals = numGlobals(expression);
		GlobalVariableLayout layout = expression.getGlobalVariableLayout(numGlobals);

		GlobalVariableLayout larger = expression.getGlobalVariableLayout(numGlobals + 1);

		assertNotSame(layout, larger);
		assertEquals(numGlobals + 1, larger.size());
	}

	@Test
	public void unfrozenTuplesDoNotCacheTheirLayout() {
		AwkTuples tuples = new AwkTuples();
		tuples.addGlobalVariableNameToOffsetMapping("a", 0, false);
		GlobalVariableLayout before = tuples.getGlobalVariableLayout(2);
		tuples.addGlobalVariableNameToOffsetMapping("b", 1, false);

		GlobalVariableLayout after = tuples.getGlobalVariableLayout(2);

		assertEquals(Arrays.asList("a", null), before.getNamesByOffset());
		assertEquals(Arrays.asList("a", "b"), after.getNamesByOffset());
	}

	@Test
	public void deserializedProgramRebuildsItsLayout() throws Exception {
		AwkProgram program = new Awk().compile("{ total += $1 } END { print total }");
		int numGlobals = numGlobals(program);
		GlobalVariableLayout layout = program.getGlobalVariableLayout(numGlobals);

		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
			out.writeObject(program);
		}
		AwkProgram reloaded;
		try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
			reloaded = (AwkProgram) in.readObject();
		}

		GlobalVariableLayout reloadedLayout = reloaded.getGlobalVariableLayout(numGlobals);
		assertNotSame(layout, reloadedLayout);
		assertSame(reloadedLayout, reloaded.getGlobalVariableLayout(numGlobals));
		assertEquals(layout.getNamesByOffset(), reloadedLayout.getNamesByOffset());
		assertEquals(layout.getOffsetsByName(), reloadedLayout.getOffsetsByName());
	}

	private static int numGlobals(AwkTuples tuples) {
		PositionTracker position = tuples.top();
		while (!position.isEOF()) {
			if (position.opcode() == Opcode.SET_NUM_GLOBALS) {
				return (int) ((Tuple.CountTuple) position.current()).getCount();
			}
			position.next();
		}
		throw new AssertionError("No SET_NUM_GLOBALS tuple");
	}
}
