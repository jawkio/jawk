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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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
import io.jawk.util.AwkSettings;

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

		GlobalVariableLayout layout = expression.getGlobalVariableLayout();

		assertSame(layout, expression.getGlobalVariableLayout());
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

		GlobalVariableLayout layout = program.getGlobalVariableLayout();

		assertSame(layout, program.getGlobalVariableLayout());
		assertTrue(layout.getOffsetsByName().containsKey("total"));
	}

	@Test
	public void concurrentFirstUsesGetTheSameLayout() throws Exception {
		int threads = 8;
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		try {
			for (int round = 0; round < 50; round++) {
				AwkExpression expression = new Awk().compileExpression("total + count");
				CountDownLatch start = new CountDownLatch(1);
				List<Future<GlobalVariableLayout>> results = new ArrayList<Future<GlobalVariableLayout>>();
				for (int i = 0; i < threads; i++) {
					results.add(executor.submit(() -> {
						start.await();
						return expression.getGlobalVariableLayout();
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
	public void unfrozenTuplesDoNotCacheTheirLayout() {
		AwkTuples tuples = new AwkTuples();
		tuples.addGlobalVariableNameToOffsetMapping("a", 0, false);
		GlobalVariableLayout before = tuples.getGlobalVariableLayout();
		tuples.addGlobalVariableNameToOffsetMapping("b", 1, false);

		GlobalVariableLayout after = tuples.getGlobalVariableLayout();

		assertEquals(Collections.singletonList("a"), before.getNamesByOffset());
		assertEquals(Arrays.asList("a", "b"), after.getNamesByOffset());
	}

	@Test
	public void frozenTuplesWithoutNumberOfGlobalsHaveTheLayoutOfTheirOffsets() {
		AwkTuples tuples = new AwkTuples();
		tuples.addGlobalVariableNameToOffsetMapping("ENVIRON", 0, true);
		tuples.addGlobalVariableNameToOffsetMapping("far", 3, false);
		tuples.freezeMetadata();

		GlobalVariableLayout layout = tuples.getGlobalVariableLayout();

		assertSame(layout, tuples.getGlobalVariableLayout());
		assertEquals(Arrays.asList("ENVIRON", null, null, "far"), layout.getNamesByOffset());
		assertEquals(Collections.singletonList("far"), userGlobalNames(layout));
		assertEquals(Collections.singletonList(0), runtimeGlobalOffsets(layout));
	}

	@Test
	public void expressionWithoutVariableHasLayoutWithoutUserGlobal() throws Exception {
		AwkExpression expression = new Awk().compileExpression("$1 + 1");

		GlobalVariableLayout layout = expression.getGlobalVariableLayout();

		assertSame(layout, expression.getGlobalVariableLayout());
		assertEquals(0, layout.getUserGlobalCount());
		assertEquals(expression.getGlobalVariableOffsetMap(), layout.getOffsetsByName());
	}

	@Test
	public void ofTellsUserDefinedGlobalsFromRuntimeGlobals() {
		Map<String, Integer> offsets = new LinkedHashMap<String, Integer>();
		offsets.put("total", 4);
		offsets.put("ARGV", 0);
		offsets.put("ENVIRON", 1);
		offsets.put("count", 2);
		offsets.put("SYMTAB", 5);

		GlobalVariableLayout layout = GlobalVariableLayout.of(7, offsets);

		// in offset order; the slots 3 and 6, without a name, are of neither kind
		assertEquals(Arrays.asList("count", "total"), userGlobalNames(layout));
		assertEquals(2, layout.getUserGlobalOffset(0));
		assertEquals(4, layout.getUserGlobalOffset(1));
		assertEquals(Arrays.asList(0, 1, 5), runtimeGlobalOffsets(layout));
	}

	@Test
	public void gawkOnlySpecialVariablesAreUserDefinedInPosixMode() {
		Map<String, Integer> offsets = new LinkedHashMap<String, Integer>();
		offsets.put("ERRNO", 0);
		offsets.put("ARGIND", 1);
		offsets.put("ARGC", 2);

		GlobalVariableLayout gawk = GlobalVariableLayout.of(3, offsets, false);
		GlobalVariableLayout posix = GlobalVariableLayout.of(3, offsets, true);

		assertEquals(0, gawk.getUserGlobalCount());
		assertEquals(Arrays.asList(0, 1, 2), runtimeGlobalOffsets(gawk));
		assertEquals(Arrays.asList("ERRNO", "ARGIND"), userGlobalNames(posix));
		assertEquals(Collections.singletonList(2), runtimeGlobalOffsets(posix));
	}

	@Test
	public void isUserDefinedGlobalLeavesOutSpecialAndRuntimeVariables() {
		assertTrue(GlobalVariableLayout.isUserDefinedGlobal("total", false));
		assertTrue(GlobalVariableLayout.isUserDefinedGlobal("total", true));
		assertFalse(GlobalVariableLayout.isUserDefinedGlobal(null, false));
		for (String name : Arrays
				.asList("NR", "FS", "ARGV", "ARGC", "ENVIRON", "RSTART", "RLENGTH", "IGNORECASE", "SYMTAB", "FUNCTAB")) {
			assertFalse(name, GlobalVariableLayout.isUserDefinedGlobal(name, false));
			assertFalse(name, GlobalVariableLayout.isUserDefinedGlobal(name, true));
		}
		assertFalse(GlobalVariableLayout.isUserDefinedGlobal("ERRNO", false));
		assertTrue(GlobalVariableLayout.isUserDefinedGlobal("ERRNO", true));
		assertFalse(GlobalVariableLayout.isUserDefinedGlobal("ARGIND", false));
		assertTrue(GlobalVariableLayout.isUserDefinedGlobal("ARGIND", true));
	}

	@Test
	public void layoutsOfTheSameSlotsAreEqualAndShared() {
		Map<String, Integer> offsets = new LinkedHashMap<String, Integer>();
		offsets.put("ENVIRON", 0);
		offsets.put("total", 1);
		Map<String, Integer> sameOffsets = new LinkedHashMap<String, Integer>();
		sameOffsets.put("total", 1);
		sameOffsets.put("ENVIRON", 0);

		GlobalVariableLayout layout = GlobalVariableLayout.of(2, offsets);
		GlobalVariableLayout same = GlobalVariableLayout.of(2, sameOffsets);

		assertSame(layout, same);
		assertEquals(layout, same);
		assertEquals(layout.hashCode(), same.hashCode());
	}

	@Test
	public void layoutsOfOtherSlotsAreNotEqual() {
		Map<String, Integer> offsets = new LinkedHashMap<String, Integer>();
		offsets.put("ERRNO", 0);
		offsets.put("total", 1);
		GlobalVariableLayout layout = GlobalVariableLayout.of(2, offsets);

		// another size, another name, another offset, another mode
		assertNotEquals(layout, GlobalVariableLayout.of(3, offsets));
		assertNotEquals(layout, GlobalVariableLayout.of(2, Collections.singletonMap("total", 1)));
		Map<String, Integer> swapped = new LinkedHashMap<String, Integer>();
		swapped.put("ERRNO", 1);
		swapped.put("total", 0);
		assertNotEquals(layout, GlobalVariableLayout.of(2, swapped));
		// ERRNO is a user-defined global in POSIX mode only
		assertNotEquals(layout, GlobalVariableLayout.of(2, offsets, true));
		assertNotEquals(layout, "layout");
		assertNotEquals(layout, null);
	}

	@Test
	public void compiledExpressionsWithTheSameGlobalsShareTheirLayout() throws Exception {
		Awk awk = new Awk();
		GlobalVariableLayout fieldOnly = awk.compileExpression("$1").getGlobalVariableLayout();

		assertSame(fieldOnly, awk.compileExpression("$2 / $3 * 100").getGlobalVariableLayout());
		assertSame(fieldOnly, new Awk().compileExpression("1 + 2").getGlobalVariableLayout());
		assertNotEquals(fieldOnly, awk.compileExpression("$1 * factor").getGlobalVariableLayout());
		assertNotEquals(
				awk.compileExpression("$1 * factor").getGlobalVariableLayout(),
				awk.compileExpression("$1 * ratio").getGlobalVariableLayout());
		assertSame(
				awk.compileExpression("$1 * factor").getGlobalVariableLayout(),
				awk.compileExpression("factor \" \" $2").getGlobalVariableLayout());
	}

	@Test
	public void compiledProgramKnowsItsUserDefinedGlobals() throws Exception {
		AwkProgram program = new Awk().compile("{ total += $1; n = ARGC } END { print total, ENVIRON[\"HOME\"] }");

		GlobalVariableLayout layout = program.getGlobalVariableLayout();

		List<String> userGlobals = userGlobalNames(layout);
		assertTrue(userGlobals.contains("total"));
		assertTrue(userGlobals.contains("n"));
		assertFalse(userGlobals.contains("ENVIRON"));
		assertFalse(userGlobals.contains("ARGC"));
		for (int i = 0; i < layout.getUserGlobalCount(); i++) {
			assertEquals(
					Integer.valueOf(layout.getUserGlobalOffset(i)),
					layout.getOffsetsByName().get(layout.getUserGlobalName(i)));
		}
		assertTrue(runtimeGlobalOffsets(layout).contains(layout.getOffsetsByName().get("ENVIRON")));
	}

	@Test
	public void programCompiledInPosixModeHasErrnoAsUserDefinedGlobal() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.setPosix(true);
		AwkProgram posix = new Awk(settings).compile("BEGIN { ERRNO = 1 }");

		assertEquals(Collections.singletonList("ERRNO"), userGlobalNames(posix.getGlobalVariableLayout()));
		assertFalse(userGlobalNames(new Awk().compile("BEGIN { ERRNO = 1 }").getGlobalVariableLayout()).contains("ERRNO"));
	}

	@Test
	public void deserializedProgramRebuildsItsLayout() throws Exception {
		AwkProgram program = new Awk().compile("{ total += $1 } END { print total }");
		GlobalVariableLayout layout = program.getGlobalVariableLayout();

		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
			out.writeObject(program);
		}
		AwkProgram reloaded;
		try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
			reloaded = (AwkProgram) in.readObject();
		}

		GlobalVariableLayout reloadedLayout = reloaded.getGlobalVariableLayout();
		assertNotSame(program, reloaded);
		// rebuilt, and shared with the program that has the same globals
		assertSame(layout, reloadedLayout);
		assertSame(reloadedLayout, reloaded.getGlobalVariableLayout());
		assertEquals(layout.getNamesByOffset(), reloadedLayout.getNamesByOffset());
		assertEquals(layout.getOffsetsByName(), reloadedLayout.getOffsetsByName());
		assertEquals(userGlobalNames(layout), userGlobalNames(reloadedLayout));
		assertEquals(runtimeGlobalOffsets(layout), runtimeGlobalOffsets(reloadedLayout));
	}

	private static List<String> userGlobalNames(GlobalVariableLayout layout) {
		List<String> names = new ArrayList<String>();
		for (int i = 0; i < layout.getUserGlobalCount(); i++) {
			names.add(layout.getUserGlobalName(i));
		}
		return names;
	}

	private static List<Integer> runtimeGlobalOffsets(GlobalVariableLayout layout) {
		List<Integer> offsets = new ArrayList<Integer>();
		for (int i = 0; i < layout.getRuntimeGlobalCount(); i++) {
			offsets.add(layout.getRuntimeGlobalOffset(i));
		}
		return offsets;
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
