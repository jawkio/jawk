package io.jawk;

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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.Test;
import io.jawk.backend.AVM;
import io.jawk.jrt.AppendableAwkSink;
import io.jawk.jrt.AwkRuntimeException;
import io.jawk.jrt.InputSource;
import io.jawk.jrt.JRT;
import io.jawk.util.AwkSettings;

/**
 * Tests of {@link AVM#evalPersistingGlobals(AwkExpression, InputSource)}:
 * expressions evaluated against the globals that a program left.
 */
public class AwkEvalPersistingGlobalsTest {

	private static final Awk AWK = new Awk();

	private static final String PREPARE_SCRIPT = "/^Name: / { name = $2 }\n/^T / { temp[$2] = $3 }";

	private static final String[] PREPARE_INPUT = { "Name: srv", "T cpu 40", "T disk 31" };

	@Test
	public void expressionReadsScalarsAndArraysLeftByProgram() throws Exception {
		AwkExpression label = AWK.compileExpression("name \" \" temp[$1]");
		AwkExpression doubled = AWK.compileExpression("temp[$1] * 2");

		try (AVM avm = preparedAvm()) {
			assertEquals("srv 40", avm.evalPersistingGlobals(label, record("cpu")));
			assertEquals(62L, avm.evalPersistingGlobals(doubled, record("disk")));
			// alternating expressions of different layouts
			assertEquals("srv 31", avm.evalPersistingGlobals(label, record("disk")));
			assertEquals(80L, avm.evalPersistingGlobals(doubled, record("cpu")));
		}
	}

	@Test
	public void nameThatNoRunHasSetIsUninitialized() throws Exception {
		AwkExpression unset = AWK.compileExpression("(missing == \"\") \":\" (missing == 0) \":\" length(nothing)");

		try (AVM avm = preparedAvm()) {
			assertEquals("1:1:0", avm.evalPersistingGlobals(unset, record("")));
			// a name that was only read is not added to the retained globals
			assertFalse(avm.snapshotPersistentMemory().containsKey("missing"));
			assertNull(avm.getVariable("missing"));
		}
	}

	@Test
	public void assignmentsOfExpressionStay() throws Exception {
		AwkExpression increment = AWK.compileExpression("count++");
		AwkExpression rename = AWK.compileExpression("(name = name \"-\" $1)");
		AwkExpression read = AWK.compileExpression("name \":\" count");
		AwkProgram print = AWK.compile("BEGIN { print name, count }");

		try (AVM avm = preparedAvm()) {
			assertEquals(0L, number(avm.evalPersistingGlobals(increment, record(""))));
			assertEquals(1L, number(avm.evalPersistingGlobals(increment, record(""))));
			assertEquals("srv-a", avm.evalPersistingGlobals(rename, record("a")));
			assertEquals("srv-a:2", avm.evalPersistingGlobals(read, record("")));
			// the next persisting execution sees them too
			StringBuilder out = new StringBuilder();
			avm.setAwkSink(new AppendableAwkSink(out, Locale.US));
			avm.executePersistingGlobals(print, records());
			assertEquals("srv-a 2\n", out.toString());
		}
	}

	@Test
	public void arrayIsSharedNotCopied() throws Exception {
		AwkExpression store = AWK.compileExpression("(temp[$1] = $2)");
		AwkExpression count = AWK.compileExpression("length(temp)");

		try (AVM avm = preparedAvm()) {
			Object array = avm.getVariable("temp");
			assertTrue(array instanceof Map);
			avm.evalPersistingGlobals(store, record("fan 3"));
			assertSame(array, avm.getVariable("temp"));
			assertEquals(3, ((Map<?, ?>) array).size());
			assertEquals(3L, number(avm.evalPersistingGlobals(count, record(""))));
		}
	}

	@Test
	public void arrayCreatedByExpressionIsRetained() throws Exception {
		AwkExpression seen = AWK.compileExpression("seen[$1]++");

		try (AVM avm = preparedAvm()) {
			assertEquals(0L, number(avm.evalPersistingGlobals(seen, record("a"))));
			assertEquals(1L, number(avm.evalPersistingGlobals(seen, record("a"))));
			assertEquals(0L, number(avm.evalPersistingGlobals(seen, record("b"))));
			assertTrue(avm.snapshotPersistentMemory().get("seen") instanceof Map);
		}
	}

	@Test
	public void getVariableReadsRetainedGlobalsByNameAfterwards() throws Exception {
		AwkExpression assign = AWK.compileExpression("(fresh = $1 * 2)");

		try (AVM avm = preparedAvm()) {
			assertEquals(42L, avm.evalPersistingGlobals(assign, record("21")));
			// globals of the program, which the expression does not use
			assertEquals("srv", String.valueOf(avm.getVariable("name")));
			assertTrue(avm.getVariable("temp") instanceof Map);
			// global that the expression added
			assertEquals(42L, number(avm.getVariable("fresh")));
			assertNull(avm.getVariable("unknown"));
			// the special variables still answer
			assertEquals(1L, number(avm.getVariable("ARGC")));
			assertEquals(1L, number(avm.getVariable("NR")));
		}
	}

	@Test
	public void snapshotHoldsWhatExpressionsAssigned() throws Exception {
		AwkExpression assign = AWK.compileExpression("(fresh = 7)");

		try (AVM avm = preparedAvm()) {
			avm.evalPersistingGlobals(assign, record(""));
			Map<String, Object> snapshot = avm.snapshotPersistentMemory();
			assertEquals(7L, number(snapshot.get("fresh")));
			assertEquals("srv", String.valueOf(snapshot.get("name")));
			assertFalse(snapshot.containsKey("NR"));
			assertFalse(snapshot.containsKey("ENVIRON"));
		}
	}

	@Test
	public void restoredSnapshotIsVisibleToExpression() throws Exception {
		AwkExpression label = AWK.compileExpression("name \" \" temp[$1]");
		Map<String, Object> snapshot;
		try (AVM writer = preparedAvm()) {
			snapshot = writer.snapshotPersistentMemory();
		}

		try (AVM reader = AWK.createAvm()) {
			reader.restorePersistentMemory(snapshot);
			assertEquals("srv", String.valueOf(reader.getVariable("name")));
			assertEquals("srv 40", reader.evalPersistingGlobals(label, record("cpu")));
		}
	}

	@Test
	public void clearPersistentGlobalsEndsIt() throws Exception {
		AwkExpression label = AWK.compileExpression("name \" \" temp[$1]");

		try (AVM avm = preparedAvm()) {
			assertEquals("srv 40", avm.evalPersistingGlobals(label, record("cpu")));
			avm.clearPersistentGlobals();
			assertNull(avm.getVariable("name"));
			assertEquals(" ", avm.evalPersistingGlobals(label, record("cpu")));
		}
	}

	@Test
	public void getVariableAnswersNullAfterClearPersistentGlobals() throws Exception {
		try (AVM avm = preparedAvm()) {
			assertEquals("srv", String.valueOf(avm.getVariable("name")));
			avm.clearPersistentGlobals();
			// the offsets of the program no longer address anything
			assertNull(avm.getVariable("name"));
			assertNull(avm.getVariable("temp"));
			assertEquals(1L, number(avm.getVariable("ARGC")));
		}
	}

	@Test
	public void getVariableReadsRestoredSnapshotByName() throws Exception {
		Map<String, Object> snapshot = new LinkedHashMap<String, Object>();
		snapshot.put("temp", Long.valueOf(30L));
		snapshot.put("other", Long.valueOf(5L));

		try (AVM avm = preparedAvm()) {
			avm.restorePersistentMemory(snapshot);
			// name was a global of the program, the snapshot replaced them all
			assertNull(avm.getVariable("name"));
			assertEquals(30L, number(avm.getVariable("temp")));
			assertEquals(5L, number(avm.getVariable("other")));
		}
	}

	@Test
	public void getVariableReadsRetainedGlobalThatLastProgramDoesNotUse() throws Exception {
		AwkProgram unrelated = AWK.compile("BEGIN { other = 1 }");

		try (AVM avm = preparedAvm()) {
			avm.executePersistingGlobals(unrelated, records());
			assertEquals(1L, number(avm.getVariable("other")));
			assertEquals("srv", String.valueOf(avm.getVariable("name")));
			assertTrue(avm.getVariable("temp") instanceof Map);
		}
	}

	@Test
	public void plainEvalStillStartsFromNoGlobals() throws Exception {
		AwkExpression label = AWK.compileExpression("name \" \" temp[$1]");

		try (AVM avm = preparedAvm()) {
			assertEquals("srv 40", avm.evalPersistingGlobals(label, record("cpu")));
			assertEquals(" ", avm.eval(label, record("cpu")));
			// eval() resets the runtime, the retained globals included
			assertEquals(" ", avm.evalPersistingGlobals(label, record("cpu")));
		}
	}

	@Test
	public void emptyRuntimeBehavesLikeEvalAndRetainsAssignments() throws Exception {
		AwkExpression total = AWK.compileExpression("(total += $1)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals(5L, number(avm.evalPersistingGlobals(total, record("5"))));
			assertEquals(12L, number(avm.evalPersistingGlobals(total, record("7"))));
			assertEquals(12L, number(avm.getVariable("total")));
		}
	}

	@Test
	public void specialVariablesStartFromTheirDefaults() throws Exception {
		AwkProgram program = AWK.compile("BEGIN { FS = \",\"; NR = 99; RSTART = 5 }");
		AwkExpression specials = AWK.compileExpression("NR \":\" NF \":\" RSTART \":\" $2");

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.executePersistingGlobals(program, records());
			assertEquals("1:2:0:b,c", avm.evalPersistingGlobals(specials, record("a b,c")));
		}
	}

	@Test
	public void runtimeManagedGlobalsAreNotBoundToRetainedOnes() throws Exception {
		AwkProgram program = AWK.compile("BEGIN { ARGV[1] = \"left\"; ENVIRON[\"JAWK_PROBE\"] = \"left\" }");
		AwkExpression managed = AWK.compileExpression("ARGC \":\" ARGV[1] \":\" ENVIRON[\"JAWK_PROBE\"]");

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.executePersistingGlobals(program, records());
			assertEquals("1::", avm.evalPersistingGlobals(managed, record("")));
		}
	}

	@Test
	public void fieldOnlyExpressionLeavesRetainedGlobalsAlone() throws Exception {
		AwkExpression field = AWK.compileExpression("$2");
		AwkExpression label = AWK.compileExpression("name \" \" temp[$1]");

		try (AVM avm = preparedAvm()) {
			assertEquals("b", avm.evalPersistingGlobals(field, record("a b")));
			assertEquals("srv", String.valueOf(avm.getVariable("name")));
			assertEquals("srv 31", avm.evalPersistingGlobals(label, record("disk")));
		}
	}

	@Test
	public void settingsVariablesAndOverridesReplaceRetainedValue() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("unit", "C");
		Awk awk = new Awk(settings);
		AwkProgram program = awk.compile("BEGIN { unit = \"F\"; name = \"srv\" }");
		AwkExpression read = awk.compileExpression("name \":\" unit");
		AwkExpression other = awk.compileExpression("unit");

		try (AVM avm = awk.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.executePersistingGlobals(program, records());
			// the settings-level variable is assigned again before each evaluation
			assertEquals("srv:C", avm.evalPersistingGlobals(read, record("")));
			// an override wins for its call, and stays like an assignment
			assertEquals(
					"db:C",
					avm.evalPersistingGlobals(read, record(""), Collections.<String, Object>singletonMap("name", "db")));
			assertEquals("db:C", avm.evalPersistingGlobals(read, record("")));
			// an override that the expression does not use is left alone
			assertEquals(
					"C",
					avm.evalPersistingGlobals(other, record(""), Collections.<String, Object>singletonMap("name", "x")));
			assertEquals("db:C", avm.evalPersistingGlobals(read, record("")));
		}
	}

	@Test
	public void overrideMayHoldAnArray() throws Exception {
		AwkExpression label = AWK.compileExpression("name \" \" temp[$1]");
		Map<String, Object> replacement = new LinkedHashMap<String, Object>();
		replacement.put("cpu", Long.valueOf(55L));

		try (AVM avm = preparedAvm()) {
			assertEquals(
					"srv 55",
					avm.evalPersistingGlobals(
							label,
							record("cpu"),
							Collections.<String, Object>singletonMap("temp", replacement)));
			// the map of the host is copied, never modified
			assertEquals(1, replacement.size());
			assertEquals("srv ", avm.evalPersistingGlobals(label, record("disk")));
		}
	}

	@Test
	public void rejectedOverrideLeavesRetainedGlobalsUntouched() throws Exception {
		AwkExpression label = AWK.compileExpression("name \" \" temp[$1]");

		try (AVM avm = preparedAvm()) {
			IllegalArgumentException refused = assertThrows(
					IllegalArgumentException.class,
					() -> avm
							.evalPersistingGlobals(label, record("cpu"), Collections.<String, Object>singletonMap("temp", "scalar")));
			assertTrue(refused.getMessage().contains("temp"));
			assertEquals("srv", String.valueOf(avm.getVariable("name")));
			assertEquals("srv 40", avm.evalPersistingGlobals(label, record("cpu")));
		}
	}

	@Test
	public void failedEvaluationKeepsEarlierAssignmentsAndRetainedGlobals() throws Exception {
		// temp is an array: using it as a scalar fails, after the assignment
		AwkExpression failing = AWK.compileExpression("(hits = hits + 1) + temp");
		AwkExpression asArray = AWK.compileExpression("name[1]");
		AwkExpression read = AWK.compileExpression("hits \":\" name \":\" temp[\"cpu\"]");

		try (AVM avm = preparedAvm()) {
			assertThrows(AwkRuntimeException.class, () -> avm.evalPersistingGlobals(failing, record("")));
			assertThrows(AwkRuntimeException.class, () -> avm.evalPersistingGlobals(asArray, record("")));
			assertEquals("1:srv:40", avm.evalPersistingGlobals(read, record("")));
		}
	}

	@Test
	public void globalsOfPlainExecuteAreImported() throws Exception {
		AwkProgram program = AWK.compile(PREPARE_SCRIPT);
		AwkExpression label = AWK.compileExpression("name \" \" temp[$1]");

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.execute(program, records(PREPARE_INPUT));
			assertEquals("srv 40", avm.evalPersistingGlobals(label, record("cpu")));
		}
	}

	@Test
	public void manyGlobalsAndManyExpressionsKeepTheirValues() throws Exception {
		StringBuilder script = new StringBuilder("BEGIN {");
		for (int i = 0; i < 50; i++) {
			script.append(" g").append(i).append(" = ").append(i).append(';');
		}
		script.append(" }");
		AwkProgram program = AWK.compile(script.toString());

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.executePersistingGlobals(program, records());
			for (int i = 49; i >= 0; i--) {
				AwkExpression expression = AWK
						.compileExpression("g" + i + " + g" + (49 - i) + " + (extra" + i + " = " + i + ")");
				assertEquals(Long.valueOf(49L + i), avm.evalPersistingGlobals(expression, record("")));
			}
			Map<String, Object> snapshot = avm.snapshotPersistentMemory();
			for (int i = 0; i < 50; i++) {
				assertEquals(i, number(snapshot.get("g" + i)));
				assertEquals(i, number(snapshot.get("extra" + i)));
			}
		}
	}

	@Test
	public void nullArgumentsAreRejected() throws Exception {
		AwkExpression expression = AWK.compileExpression("1");

		try (AVM avm = AWK.createAvm()) {
			assertThrows(NullPointerException.class, () -> avm.evalPersistingGlobals(null, record("")));
			assertThrows(NullPointerException.class, () -> avm.evalPersistingGlobals(expression, null));
		}
	}

	private static AVM preparedAvm() throws Exception {
		AVM avm = AWK.createAvm();
		avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
		avm.executePersistingGlobals(AWK.compile(PREPARE_SCRIPT), records(PREPARE_INPUT));
		return avm;
	}

	private static long number(Object value) {
		return JRT.toLong(value);
	}

	private static InputSource record(String text) {
		return records(text);
	}

	private static InputSource records(String... texts) {
		return new RecordsInputSource(Arrays.asList(texts));
	}

	private static final class RecordsInputSource implements InputSource {

		private final List<String> records;
		private int index = -1;

		private RecordsInputSource(List<String> recordsParam) {
			this.records = recordsParam;
		}

		@Override
		public boolean nextRecord() {
			if (index + 1 >= records.size()) {
				return false;
			}
			index++;
			return true;
		}

		@Override
		public String getRecordText() {
			return index >= 0 && index < records.size() ? records.get(index) : null;
		}

		@Override
		public List<String> getFields() {
			return null;
		}

		@Override
		public boolean isFromFilenameList() {
			return false;
		}
	}
}
