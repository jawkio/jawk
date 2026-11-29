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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import io.jawk.backend.AVM;
import io.jawk.jrt.AssocArray;
import io.jawk.jrt.AwkRuntimeException;
import io.jawk.jrt.InputSource;
import io.jawk.jrt.JRT;
import io.jawk.util.AwkSettings;

/**
 * Tests of {@link AVM#evalPersistingGlobals(AwkExpression, InputSource)}:
 * expressions evaluated against the globals that a program left.
 * <p>
 * The tests that run a script, then expressions on its globals, go through
 * {@link AwkTestSupport.AwkTestBuilder#evalPersistingGlobals(String, String)}.
 * The others exercise the methods of the {@link AVM} around a persisting
 * evaluation (what it retains, clears, restores and answers by name): they
 * run no script, and start from a restored snapshot.
 * </p>
 */
public class AwkEvalPersistingGlobalsTest {

	private static final Awk AWK = new Awk();

	private static final String PREPARE_SCRIPT = "/^Name: / { name = $2 }\n/^T / { temp[$2] = $3 }";

	private static final String PREPARE_INPUT = "Name: srv\nT cpu 40\nT disk 31\n";

	private static final String LABEL = "name \" \" temp[$1]";

	@Test
	public void expressionsReadScalarsAndArraysLeftByProgram() throws Exception {
		AwkTestSupport.awkTest("Expressions of different layouts read the globals of the program")
				.script(PREPARE_SCRIPT)
				.stdin(PREPARE_INPUT)
				.evalPersistingGlobals(LABEL, "cpu")
				.evalPersistingGlobals("temp[$1] * 2", "disk")
				.evalPersistingGlobals(LABEL, "disk")
				.evalPersistingGlobals("temp[$1] * 2", "cpu")
				.expectLines("srv 40", "62", "srv 31", "80")
				.runAndAssert();
	}

	@Test
	public void valuesFollowOutputOfProgram() throws Exception {
		AwkTestSupport.awkTest("The values of the expressions come after what the program printed")
				.script("{ total += $1 } END { print \"total\", total }")
				.stdin("2\n3\n")
				.evalPersistingGlobals("total * $1", "10")
				.expectLines("total 5", "50")
				.runAndAssert();
	}

	@Test
	public void globalsSetBeforeExitAreRetained() throws Exception {
		AwkTestSupport.awkTest("A program that exits leaves its globals")
				.script("BEGIN { code = 3; exit 7 }")
				.evalPersistingGlobals("code + 1", "")
				.expectLines("4")
				.expectExit(7)
				.runAndAssert();
	}

	@Test
	public void nameThatNoRunHasSetIsUninitialized() throws Exception {
		AwkTestSupport.awkTest("A name that the program never set is uninitialized")
				.script(PREPARE_SCRIPT)
				.stdin(PREPARE_INPUT)
				.evalPersistingGlobals("(missing == \"\") \":\" (missing == 0) \":\" length(nothing)", "")
				.expectLines("1:1:0")
				.runAndAssert();
	}

	@Test
	public void assignmentsOfExpressionStay() throws Exception {
		AwkTestSupport.awkTest("What an expression assigns is visible to the next ones")
				.script(PREPARE_SCRIPT)
				.stdin(PREPARE_INPUT)
				.evalPersistingGlobals("count++", "")
				.evalPersistingGlobals("count++", "")
				.evalPersistingGlobals("(name = name \"-\" $1)", "a")
				.evalPersistingGlobals("name \":\" count", "")
				.expectLines("0", "1", "srv-a", "srv-a:2")
				.runAndAssert();
	}

	@Test
	public void expressionChangesArrayOfProgram() throws Exception {
		AwkTestSupport.awkTest("An expression stores into the array of the program")
				.script(PREPARE_SCRIPT)
				.stdin(PREPARE_INPUT)
				.evalPersistingGlobals("(temp[$1] = $2)", "fan 3")
				.evalPersistingGlobals("length(temp) \":\" temp[\"fan\"] \":\" temp[\"cpu\"]", "")
				.expectLines("3", "3:3:40")
				.runAndAssert();
	}

	@Test
	public void arrayCreatedByExpressionIsRetained() throws Exception {
		AwkTestSupport.awkTest("An array that an expression creates is retained")
				.script(PREPARE_SCRIPT)
				.stdin(PREPARE_INPUT)
				.evalPersistingGlobals("seen[$1]++", "a")
				.evalPersistingGlobals("seen[$1]++", "a")
				.evalPersistingGlobals("seen[$1]++", "b")
				.evalPersistingGlobals("length(seen)", "")
				.expectLines("0", "1", "0", "2")
				.runAndAssert();
	}

	@Test
	public void specialVariablesStartFromTheirDefaults() throws Exception {
		AwkTestSupport.awkTest("NR, NF, FS and RSTART do not come from the program")
				.script("BEGIN { FS = \",\"; NR = 99; RSTART = 5 }")
				.evalPersistingGlobals("NR \":\" NF \":\" RSTART \":\" $2", "a b,c")
				.expectLines("1:2:0:b,c")
				.runAndAssert();
	}

	@Test
	public void runtimeManagedGlobalsAreNotBoundToRetainedOnes() throws Exception {
		AwkTestSupport.awkTest("ARGV, ARGC and ENVIRON do not come from the program")
				.script("BEGIN { ARGV[1] = \"left\"; ENVIRON[\"JAWK_PROBE\"] = \"left\" }")
				.evalPersistingGlobals("ARGC \":\" ARGV[1] \":\" ENVIRON[\"JAWK_PROBE\"]", "")
				.expectLines("1::")
				.runAndAssert();
	}

	@Test
	public void fieldOnlyExpressionLeavesRetainedGlobalsAlone() throws Exception {
		AwkTestSupport.awkTest("An expression without variables does not disturb the globals")
				.script(PREPARE_SCRIPT)
				.stdin(PREPARE_INPUT)
				.evalPersistingGlobals("$2", "a b")
				.evalPersistingGlobals(LABEL, "disk")
				.expectLines("b", "srv 31")
				.runAndAssert();
	}

	@Test
	public void settingsVariableReplacesRetainedValueBeforeEachEvaluation() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("unit", "C");

		AwkTestSupport.awkTest("A settings-level variable is assigned again before each evaluation")
				.script("BEGIN { unit = \"F\"; name = \"srv\" }")
				.withAwk(new Awk(settings))
				.evalPersistingGlobals("name \":\" unit", "")
				.evalPersistingGlobals("(unit = \"K\")", "")
				.evalPersistingGlobals("name \":\" unit", "")
				.expectLines("srv:C", "K", "srv:C")
				.runAndAssert();
	}

	@Test
	public void symtabHoldsRetainedGlobalsThatExpressionDoesNotName() throws Exception {
		AwkTestSupport.awkTest("SYMTAB reads and assigns a retained global by its name")
				.script(PREPARE_SCRIPT)
				.stdin(PREPARE_INPUT)
				.evalPersistingGlobals("SYMTAB[$1]", "name")
				.evalPersistingGlobals("length(SYMTAB[$1])", "temp")
				.evalPersistingGlobals("(SYMTAB[$1] = $2)", "name db")
				.evalPersistingGlobals("SYMTAB[\"name\"] \":\" name", "")
				.expectLines("srv", "2", "db", "db:db")
				.runAndAssert();
	}

	@Test
	public void symtabCannotReplaceRetainedArrayWithScalar() throws Exception {
		AwkTestSupport.awkTest("SYMTAB preserves the type of an array that the expression does not name")
				.script(PREPARE_SCRIPT)
				.stdin(PREPARE_INPUT)
				.evalPersistingGlobals("(SYMTAB[$1] = $2)", "temp 5")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void failingExpressionThrows() throws Exception {
		AwkTestSupport.awkTest("An array of the program used as a scalar is refused")
				.script(PREPARE_SCRIPT)
				.stdin(PREPARE_INPUT)
				.evalPersistingGlobals("temp + 1", "")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void manyGlobalsAndManyExpressionsKeepTheirValues() throws Exception {
		StringBuilder script = new StringBuilder("BEGIN {");
		for (int i = 0; i < 50; i++) {
			script.append(" g").append(i).append(" = ").append(i).append(';');
		}
		script.append(" }");
		AwkTestSupport.AwkTestBuilder test = AwkTestSupport
				.awkTest("Every expression binds its own variables among many globals")
				.script(script.toString());
		List<String> expected = new ArrayList<String>();
		for (int i = 49; i >= 0; i--) {
			test.evalPersistingGlobals("g" + i + " + g" + (49 - i) + " + (extra" + i + " = " + i + ")", "");
			expected.add(String.valueOf(49 + i));
		}
		test.evalPersistingGlobals("extra7 + extra49 + g13", "");
		expected.add("69");

		test.expectLines(expected).runAndAssert();
	}

	@Test
	public void arrayIsSharedNotCopied() throws Exception {
		AwkExpression store = AWK.compileExpression("(temp[$1] = $2)");

		try (AVM avm = AWK.createAvm()) {
			AssocArray temp = retainNameAndTemp(avm);
			avm.evalPersistingGlobals(store, record("fan 3"));
			assertSame(temp, avm.getVariable("temp"));
			assertEquals(3, temp.size());
		}
	}

	@Test
	public void getVariableReadsRetainedGlobalsByNameAfterwards() throws Exception {
		AwkExpression assign = AWK.compileExpression("(fresh = $1 * 2)");

		try (AVM avm = AWK.createAvm()) {
			AssocArray temp = retainNameAndTemp(avm);
			assertEquals(42L, avm.evalPersistingGlobals(assign, record("21")));
			// retained globals that the expression does not use
			assertEquals("srv", avm.getVariable("name"));
			assertSame(temp, avm.getVariable("temp"));
			// global that the expression added
			assertEquals(42L, JRT.toLong(avm.getVariable("fresh")));
			assertNull(avm.getVariable("unknown"));
			// the special variables still answer
			assertEquals(1L, JRT.toLong(avm.getVariable("ARGC")));
			assertEquals(1L, JRT.toLong(avm.getVariable("NR")));
		}
	}

	@Test
	public void snapshotHoldsEveryGlobalThatExpressionUsed() throws Exception {
		// an uninitialized value is retained too: it may have been assigned
		AwkExpression assign = AWK.compileExpression("(fresh = 7) + (blank = unset) + (0 && skipped)");

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			avm.evalPersistingGlobals(assign, record(""));
			Map<String, Object> snapshot = avm.snapshotPersistentMemory();
			assertEquals(7L, JRT.toLong(snapshot.get("fresh")));
			assertEquals("srv", snapshot.get("name"));
			assertTrue(snapshot.containsKey("blank"));
			assertTrue(snapshot.containsKey("unset"));
			// never read nor assigned
			assertFalse(snapshot.containsKey("skipped"));
			assertFalse(snapshot.containsKey("NR"));
			assertFalse(snapshot.containsKey("ENVIRON"));
		}
	}

	@Test
	public void clearPersistentGlobalsEndsIt() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("srv 40", avm.evalPersistingGlobals(label, record("cpu")));
			avm.clearPersistentGlobals();
			assertNull(avm.getVariable("name"));
			assertEquals(" ", avm.evalPersistingGlobals(label, record("cpu")));
		}
	}

	@Test
	public void getVariableAnswersNullAfterClearPersistentGlobals() throws Exception {
		AwkExpression assign = AWK.compileExpression("(x = 5)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals(5L, avm.eval(assign, record("")));
			assertEquals(5L, JRT.toLong(avm.getVariable("x")));
			avm.clearPersistentGlobals();
			// the offsets of the expression no longer address anything
			assertNull(avm.getVariable("x"));
			assertEquals(1L, JRT.toLong(avm.getVariable("ARGC")));
		}
	}

	@Test
	public void getVariableReadsRestoredSnapshotByName() throws Exception {
		AwkExpression assign = AWK.compileExpression("(x = 5) + (y = 6)");
		Map<String, Object> snapshot = new LinkedHashMap<String, Object>();
		snapshot.put("y", Long.valueOf(30L));
		snapshot.put("other", Long.valueOf(5L));

		try (AVM avm = AWK.createAvm()) {
			assertEquals(11L, avm.eval(assign, record("")));
			avm.restorePersistentMemory(snapshot);
			// x was a global of the expression, the snapshot replaced them all
			assertNull(avm.getVariable("x"));
			assertEquals(30L, avm.getVariable("y"));
			assertEquals(5L, avm.getVariable("other"));
		}
	}

	@Test
	public void declaredGlobalNamesOutliveTheEvaluation() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			avm.evalPersistingGlobals(label, record("cpu"));
			assertTrue(avm.getGlobalVariableNames().contains("name"));
			assertTrue(avm.getGlobalVariableNames().contains("temp"));
			avm.clearPersistentGlobals();
			assertTrue(avm.getGlobalVariableNames().contains("name"));
			avm.restorePersistentMemory(Collections.<String, Object>singletonMap("other", Long.valueOf(1L)));
			assertTrue(avm.getGlobalVariableNames().contains("temp"));
			// a reset of the runtime forgets the script
			avm.prepareForEval("record");
			assertTrue(avm.getGlobalVariableNames().isEmpty());
		}
	}

	@Test
	public void plainEvalStillStartsFromNoGlobals() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("srv 40", avm.evalPersistingGlobals(label, record("cpu")));
			assertEquals(" ", avm.eval(label, record("cpu")));
			// eval() resets the runtime, the retained globals included
			assertEquals(" ", avm.evalPersistingGlobals(label, record("cpu")));
		}
	}

	@Test
	public void emptyRuntimeRetainsAssignments() throws Exception {
		AwkExpression total = AWK.compileExpression("(total += $1)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals(5L, JRT.toLong(avm.evalPersistingGlobals(total, record("5"))));
			assertEquals(12L, JRT.toLong(avm.evalPersistingGlobals(total, record("7"))));
			assertEquals(12L, JRT.toLong(avm.getVariable("total")));
		}
	}

	@Test
	public void overrideReplacesRetainedValueAndStays() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);
		AwkExpression field = AWK.compileExpression("$1");

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("db 40", avm.evalPersistingGlobals(label, record("cpu"), variable("name", "db")));
			assertEquals("db 40", avm.evalPersistingGlobals(label, record("cpu")));
			// an override that the expression does not use is left alone
			assertEquals("cpu", avm.evalPersistingGlobals(field, record("cpu"), variable("name", "ignored")));
			assertEquals("db 40", avm.evalPersistingGlobals(label, record("cpu")));
		}
	}

	@Test
	public void overrideMayHoldAnArray() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);
		Map<String, Object> replacement = new LinkedHashMap<String, Object>();
		replacement.put("cpu", Long.valueOf(55L));

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("srv 55", avm.evalPersistingGlobals(label, record("cpu"), variable("temp", replacement)));
			// the expression got a copy: reading temp["disk"] did not add to the map of the host
			assertEquals("srv ", avm.evalPersistingGlobals(label, record("disk")));
			assertEquals(1, replacement.size());
		}
	}

	@Test
	public void rejectedOverrideLeavesRetainedGlobalsUntouched() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);

		try (AVM avm = AWK.createAvm()) {
			AssocArray temp = retainNameAndTemp(avm);
			IllegalArgumentException refused = assertThrows(
					IllegalArgumentException.class,
					() -> avm.evalPersistingGlobals(label, record("cpu"), variable("temp", "scalar")));
			assertTrue(refused.getMessage().contains("temp"));
			assertEquals("srv", avm.getVariable("name"));
			assertSame(temp, avm.getVariable("temp"));
			assertEquals("srv 40", avm.evalPersistingGlobals(label, record("cpu")));
		}
	}

	@Test
	public void failedEvaluationKeepsEarlierAssignmentsAndRetainedGlobals() throws Exception {
		// temp is an array: using it as a scalar fails, after the assignment
		AwkExpression failing = AWK.compileExpression("(hits = hits + 1) + temp");
		AwkExpression asArray = AWK.compileExpression("name[1]");
		AwkExpression read = AWK.compileExpression("hits \":\" name \":\" temp[\"cpu\"]");

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertThrows(AwkRuntimeException.class, () -> avm.evalPersistingGlobals(failing, record("")));
			assertThrows(AwkRuntimeException.class, () -> avm.evalPersistingGlobals(asArray, record("")));
			assertEquals("1:srv:40", avm.evalPersistingGlobals(read, record("")));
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

	/**
	 * Makes the given runtime retain a scalar {@code name} and an array
	 * {@code temp}, as the script of the other tests leaves them.
	 *
	 * @param avm runtime to prepare
	 * @return the array retained as {@code temp}
	 */
	private static AssocArray retainNameAndTemp(AVM avm) {
		AssocArray temp = AssocArray.createHash();
		temp.put("cpu", Long.valueOf(40L));
		temp.put("disk", Long.valueOf(31L));
		Map<String, Object> snapshot = new LinkedHashMap<String, Object>();
		snapshot.put("name", "srv");
		snapshot.put("temp", temp);
		avm.restorePersistentMemory(snapshot);
		return temp;
	}

	private static Map<String, Object> variable(String name, Object value) {
		return Collections.<String, Object>singletonMap(name, value);
	}

	private static InputSource record(final String text) {
		return new InputSource() {

			private boolean consumed;

			@Override
			public boolean nextRecord() {
				if (consumed) {
					return false;
				}
				consumed = true;
				return true;
			}

			@Override
			public String getRecordText() {
				return consumed ? text : null;
			}

			@Override
			public List<String> getFields() {
				return null;
			}

			@Override
			public boolean isFromFilenameList() {
				return false;
			}
		};
	}
}
