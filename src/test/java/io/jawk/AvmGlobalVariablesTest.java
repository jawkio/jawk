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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.Test;
import io.jawk.backend.AVM;
import io.jawk.ext.JawkExtension;
import io.jawk.intermediate.UninitializedObject;
import io.jawk.jrt.AppendableAwkSink;
import io.jawk.jrt.AssocArray;
import io.jawk.jrt.AwkRuntimeException;
import io.jawk.jrt.InputSource;
import io.jawk.jrt.JRT;
import io.jawk.jrt.StreamInputSource;
import io.jawk.util.AwkSettings;

/**
 * Tests of the global variables that an {@link AVM} keeps from one execution
 * or evaluation to the next, until {@link AVM#clearGlobals()}: expressions
 * evaluated against the globals that a program left, and what the AVM
 * answers by name around them.
 * <p>
 * These tests assess the Java API of the {@link AVM}, as sequences of calls
 * on one reused instance, so they call it directly, like {@link AwkEvalTest}.
 * </p>
 */
public class AvmGlobalVariablesTest {

	private static final Awk AWK = new Awk();

	private static final String PREPARE_SCRIPT = "/^Name: / { name = $2 }\n/^T / { temp[$2] = $3 }";

	private static final String[] PREPARE_INPUT = { "Name: srv", "T cpu 40", "T disk 31" };

	private static final String LABEL = "name \" \" temp[$1]";

	@Test
	public void expressionsReadScalarsAndArraysLeftByProgram() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			assertEquals("", run(avm, AWK, PREPARE_SCRIPT, PREPARE_INPUT));
			// expressions of different layouts, one after the other
			assertEquals("srv 40", eval(avm, LABEL, "cpu"));
			assertEquals("62", eval(avm, "temp[$1] * 2", "disk"));
			assertEquals("srv 31", eval(avm, LABEL, "disk"));
			assertEquals("80", eval(avm, "temp[$1] * 2", "cpu"));
		}
	}

	@Test
	public void programPrintsThenExpressionsReadItsGlobals() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			assertEquals("total 5\n", run(avm, AWK, "{ total += $1 } END { print \"total\", total }", "2", "3"));
			assertEquals("50", eval(avm, "total * $1", "10"));
		}
	}

	@Test
	public void globalsSetBeforeExitAreRetained() throws Exception {
		AwkProgram exits = AWK.compile("BEGIN { code = 3; exit 7 }");

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			ExitException exit = assertThrows(ExitException.class, () -> avm.execute(exits, records()));
			assertEquals(7, exit.getCode());
			assertEquals("4", eval(avm, "code + 1", ""));
		}
	}

	@Test
	public void nameThatNoRunHasSetIsUninitialized() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, PREPARE_SCRIPT, PREPARE_INPUT);
			assertEquals("1:1:0", eval(avm, "(missing == \"\") \":\" (missing == 0) \":\" length(nothing)", ""));
		}
	}

	@Test
	public void assignmentsOfExpressionStay() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, PREPARE_SCRIPT, PREPARE_INPUT);
			assertEquals("0", eval(avm, "count++", ""));
			assertEquals("1", eval(avm, "count++", ""));
			assertEquals("srv-a", eval(avm, "(name = name \"-\" $1)", "a"));
			assertEquals("srv-a:2", eval(avm, "name \":\" count", ""));
			// the next persisting execution sees them too
			assertEquals("srv-a 2\n", run(avm, AWK, "BEGIN { print name, count }"));
		}
	}

	@Test
	public void expressionChangesArrayOfProgram() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, PREPARE_SCRIPT, PREPARE_INPUT);
			assertEquals("3", eval(avm, "(temp[$1] = $2)", "fan 3"));
			assertEquals("3:3:40", eval(avm, "length(temp) \":\" temp[\"fan\"] \":\" temp[\"cpu\"]", ""));
			assertEquals("3 3\n", run(avm, AWK, "BEGIN { print length(temp), temp[\"fan\"] }"));
		}
	}

	@Test
	public void arrayCreatedByExpressionIsRetained() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, PREPARE_SCRIPT, PREPARE_INPUT);
			assertEquals("0", eval(avm, "seen[$1]++", "a"));
			assertEquals("1", eval(avm, "seen[$1]++", "a"));
			assertEquals("0", eval(avm, "seen[$1]++", "b"));
			assertEquals("2", eval(avm, "length(seen)", ""));
			assertTrue(avm.snapshotPersistentMemory().get("seen") instanceof Map);
		}
	}

	@Test
	public void specialVariablesStartFromTheirDefaults() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, "BEGIN { FS = \",\"; NR = 99; RSTART = 5 }");
			assertEquals("1:2:0:b,c", eval(avm, "NR \":\" NF \":\" RSTART \":\" $2", "a b,c"));
		}
	}

	@Test
	public void runtimeManagedGlobalsAreNotBoundToRetainedOnes() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, "BEGIN { ARGV[1] = \"left\"; ENVIRON[\"JAWK_PROBE\"] = \"left\" }");
			assertEquals("1::", eval(avm, "ARGC \":\" ARGV[1] \":\" ENVIRON[\"JAWK_PROBE\"]", ""));
		}
	}

	@Test
	public void fieldOnlyExpressionLeavesRetainedGlobalsAlone() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, PREPARE_SCRIPT, PREPARE_INPUT);
			assertEquals("b", eval(avm, "$2", "a b"));
			assertEquals("srv 31", eval(avm, LABEL, "disk"));
		}
	}

	@Test
	public void settingsVariableIsTheInitialValueOfAGlobal() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("unit", "C");
		Awk awk = new Awk(settings);

		try (AVM avm = awk.createAvm()) {
			// a global that has no value yet starts from the settings
			assertEquals("C\n", run(avm, awk, "BEGIN { print unit; name = \"srv\" }"));
			assertEquals("srv:C", eval(avm, "name \":\" unit", ""));
			// what a script assigns is not replaced by the settings again
			assertEquals("K", eval(avm, "(unit = \"K\")", ""));
			assertEquals("srv:K", eval(avm, "name \":\" unit", ""));
			assertEquals("K\n", run(avm, awk, "BEGIN { print unit }"));
			// until the globals are cleared
			avm.clearGlobals();
			assertEquals(":C", eval(avm, "name \":\" unit", ""));
		}
	}

	@Test
	public void settingsVariableReachesTheFirstScriptThatUsesIt() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("unit", "C");
		Awk awk = new Awk(settings);

		try (AVM avm = awk.createAvm()) {
			// the program does not use unit: the expression is the first to
			assertEquals("", run(avm, awk, "BEGIN { name = \"srv\" }"));
			assertEquals("srv:C", eval(avm, "name \":\" unit", ""));
		}
	}

	@Test
	public void symtabHoldsRetainedGlobalsThatExpressionDoesNotName() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, PREPARE_SCRIPT, PREPARE_INPUT);
			assertEquals("srv", eval(avm, "SYMTAB[$1]", "name"));
			assertEquals("2", eval(avm, "length(SYMTAB[$1])", "temp"));
			assertEquals("db", eval(avm, "(SYMTAB[$1] = $2)", "name db"));
			assertEquals("db:db", eval(avm, "SYMTAB[\"name\"] \":\" name", ""));
			// a persisting execution sees them in SYMTAB too
			assertEquals("db\n", run(avm, AWK, "BEGIN { print SYMTAB[\"name\"] }"));
		}
	}

	@Test
	public void symtabCannotReplaceRetainedArrayWithScalar() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, PREPARE_SCRIPT, PREPARE_INPUT);
			assertThrows(AwkRuntimeException.class, () -> eval(avm, "(SYMTAB[$1] = $2)", "temp 5"));
			assertEquals("srv 40", eval(avm, LABEL, "cpu"));
		}
	}

	@Test
	public void manyGlobalsAndManyExpressionsKeepTheirValues() throws Exception {
		StringBuilder script = new StringBuilder("BEGIN {");
		for (int i = 0; i < 50; i++) {
			script.append(" g").append(i).append(" = ").append(i).append(';');
		}
		script.append(" }");

		try (AVM avm = AWK.createAvm()) {
			run(avm, AWK, script.toString());
			for (int i = 49; i >= 0; i--) {
				assertEquals(
						String.valueOf(49 + i),
						eval(avm, "g" + i + " + g" + (49 - i) + " + (extra" + i + " = " + i + ")", ""));
			}
			assertEquals("69", eval(avm, "extra7 + extra49 + g13", ""));
			Map<String, Object> snapshot = avm.snapshotPersistentMemory();
			for (int i = 0; i < 50; i++) {
				assertEquals(i, JRT.toLong(snapshot.get("g" + i)));
				assertEquals(i, JRT.toLong(snapshot.get("extra" + i)));
			}
		}
	}

	@Test
	public void arrayIsSharedNotCopied() throws Exception {
		AwkExpression store = AWK.compileExpression("(temp[$1] = $2)");

		try (AVM avm = AWK.createAvm()) {
			AssocArray temp = retainNameAndTemp(avm);
			avm.eval(store, record("fan 3"));
			assertSame(temp, avm.getVariable("temp"));
			assertEquals(3, temp.size());
		}
	}

	@Test
	public void getVariableReadsRetainedGlobalsByNameAfterwards() throws Exception {
		AwkExpression assign = AWK.compileExpression("(fresh = $1 * 2)");

		try (AVM avm = AWK.createAvm()) {
			AssocArray temp = retainNameAndTemp(avm);
			assertEquals(42L, avm.eval(assign, record("21")));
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
	public void snapshotHoldsEveryGlobalThatExpressionAssigned() throws Exception {
		// a blank value is left out (#738): the next run starts it unassigned
		AwkExpression assign = AWK.compileExpression("(fresh = 7) + (blank = unset) + (0 && skipped)");

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			avm.eval(assign, record(""));
			Map<String, Object> snapshot = avm.snapshotPersistentMemory();
			assertEquals(7L, JRT.toLong(snapshot.get("fresh")));
			assertEquals("srv", snapshot.get("name"));
			assertFalse(snapshot.containsKey("blank"));
			assertFalse(snapshot.containsKey("unset"));
			assertFalse(snapshot.containsKey("skipped"));
			assertFalse(snapshot.containsKey("NR"));
			assertFalse(snapshot.containsKey("ENVIRON"));
		}
	}

	@Test
	public void clearGlobalsEndsIt() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("srv 40", avm.eval(label, record("cpu")));
			avm.clearGlobals();
			assertNull(avm.getVariable("name"));
			assertEquals(" ", avm.eval(label, record("cpu")));
		}
	}

	@Test
	public void getVariableAnswersNullAfterClearGlobals() throws Exception {
		AwkExpression assign = AWK.compileExpression("(x = 5)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals(5L, avm.eval(assign, record("")));
			assertEquals(5L, JRT.toLong(avm.getVariable("x")));
			avm.clearGlobals();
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
	public void assignVariableChangesRetainedGlobalAfterEvaluation() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("srv 40", eval(avm, LABEL, "cpu"));

			avm.assignVariable("name", "db");

			assertEquals("db", String.valueOf(avm.getVariable("name")));
			assertEquals("db", String.valueOf(avm.snapshotPersistentMemory().get("name")));
			assertEquals("db 40", eval(avm, LABEL, "cpu"));
			// assigned once, not before every evaluation like a settings-level variable
			assertEquals("web", eval(avm, "(name = \"web\")", ""));
			assertEquals("web 40", eval(avm, LABEL, "cpu"));
			// a retained array keeps its type
			IllegalArgumentException refused = assertThrows(
					IllegalArgumentException.class,
					() -> avm.assignVariable("temp", "scalar"));
			assertTrue(refused.getMessage().contains("temp"));
			assertEquals("web 40", eval(avm, LABEL, "cpu"));
		}
	}

	@Test
	public void assignVariableChangesRestoredGlobal() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);

			avm.assignVariable("name", "db");

			assertEquals("db", String.valueOf(avm.getVariable("name")));
			assertEquals("db 31", eval(avm, LABEL, "disk"));
		}
	}

	@Test
	public void settingsVariableNamedLikeAFunctionIsRefusedOnAReusedAvmToo() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("payload", Long.valueOf(1L));
		Awk awk = new Awk(settings);
		String withFunction = "function payload() { return 1 } BEGIN { print payload() }";

		try (AVM avm = awk.createAvm()) {
			assertEquals("1\n", run(avm, awk, "BEGIN { x = 1; print payload }"));
			// refused on an AVM that has globals, as on a new one, and on a retry
			for (int i = 0; i < 2; i++) {
				AwkRuntimeException refused = assertThrows(AwkRuntimeException.class, () -> run(avm, awk, withFunction));
				assertTrue(refused.getCause() instanceof IllegalArgumentException);
				assertTrue(refused.getMessage().contains("payload"));
			}
		}
		try (AVM avm = awk.createAvm()) {
			for (int i = 0; i < 2; i++) {
				AwkRuntimeException refused = assertThrows(AwkRuntimeException.class, () -> run(avm, awk, withFunction));
				assertTrue(refused.getCause() instanceof IllegalArgumentException);
			}
		}
	}

	@Test
	public void clearGlobalsDropsThePerCallVariablesOfTheLastRun() throws Exception {
		AwkExpression unset = AWK.compileExpression("x == \"\"");

		try (AVM avm = AWK.createAvm()) {
			assertEquals(0, avm.eval(unset, record("a"), variable("x", "set")));
			assertEquals("set", String.valueOf(avm.getVariable("x")));
			avm.clearGlobals();
			assertNull(avm.getVariable("x"));
			// also for an evaluation on the runtime as it stands
			assertEquals(1, avm.eval(unset));
		}
	}

	@Test
	public void snapshotTakenDuringARunHoldsTheGlobalsOfTheRunningScript() throws Exception {
		AwkProgram counting = AWK.compile("{ count++ }");
		final List<Object> counts = new ArrayList<Object>();

		try (AVM avm = AWK.createAvm()) {
			// the globals have the layout of another script: the program runs on a frame
			retainNameAndTemp(avm);
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.execute(counting, duringRun(() -> counts.add(avm.snapshotPersistentMemory().get("count")), "a", "b", "c"));
			assertEquals(4, counts.size());
			assertNull(counts.get(0));
			assertEquals(1L, JRT.toLong(counts.get(1)));
			assertEquals(3L, JRT.toLong(counts.get(3)));
			assertEquals(3L, JRT.toLong(avm.snapshotPersistentMemory().get("count")));
		}
	}

	@Test
	public void assignVariableDuringARunKeepsTheTypeOfAnArrayThatTheScriptDoesNotDeclare() throws Exception {
		AwkProgram counting = AWK.compile("{ count++ }");
		final List<Throwable> refusals = new ArrayList<Throwable>();

		try (AVM avm = AWK.createAvm()) {
			AssocArray temp = retainNameAndTemp(avm);
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.execute(counting, duringRun(() -> {
				try {
					avm.assignVariable("temp", "scalar");
				} catch (IllegalArgumentException e) {
					refusals.add(e);
				}
				avm.assignVariable("name", "db");
			}, "a"));
			assertEquals(2, refusals.size());
			assertSame(temp, avm.getVariable("temp"));
			assertEquals("db", String.valueOf(avm.getVariable("name")));
		}
	}

	@Test
	public void runningScriptCannotStartAnotherRunOnItsOwnAvm() throws Exception {
		AwkProgram counting = AWK.compile("{ count++ }");
		AwkExpression field = AWK.compileExpression("$1");
		final List<Throwable> refusals = new ArrayList<Throwable>();

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			// first on globals of its own layout, then on a frame
			for (int run = 0; run < 2; run++) {
				avm.execute(counting, duringRun(() -> {
					try {
						avm.eval(field, record("nested"));
					} catch (IllegalStateException | IOException e) {
						refusals.add(e);
					}
					try {
						avm.execute(counting, records());
					} catch (IllegalStateException | IOException | ExitException e) {
						refusals.add(e);
					}
				}, "a", "b"));
				assertEquals(2L * (run + 1), JRT.toLong(avm.getVariable("count")));
				// the next run lays the globals out differently
				avm.eval(AWK.compileExpression("(other = 1)"), record(""));
			}
			assertEquals(12, refusals.size());
			for (Throwable refusal : refusals) {
				assertTrue(refusal instanceof IllegalStateException);
			}
			// and the AVM is usable afterwards
			assertEquals("x", avm.eval(field, record("x")));
		}
	}

	@Test
	public void operandAssignmentOfAVariableThatNoScriptDeclaresIsKept() throws Exception {
		AwkProgram program = AWK.compile("{ y = $1 }");

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			InputSource input = new StreamInputSource(
					new ByteArrayInputStream("line\n".getBytes(StandardCharsets.UTF_8)),
					avm,
					avm.getJrt());
			// x=42 is a name=value operand, processed while the program runs
			avm.execute(program, input, Arrays.asList("x=42", "-"));
			assertEquals("line", String.valueOf(avm.getVariable("y")));
			assertEquals("42", String.valueOf(avm.getVariable("x")));
			assertEquals("42:line", eval(avm, "x \":\" y", ""));
			assertEquals("42", String.valueOf(avm.snapshotPersistentMemory().get("x")));
		}
	}

	@Test
	public void newGlobalAssignedByNameDuringARunIsKept() throws Exception {
		AwkProgram counting = AWK.compile("{ count++ }");
		final List<Object> seen = new ArrayList<Object>();

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			// on globals of its own layout, then on a frame
			for (int run = 0; run < 2; run++) {
				final String name = "fresh" + run;
				avm.execute(counting, duringRun(() -> {
					avm.assignVariable(name, "v");
					seen.add(avm.getVariable(name));
					// a snapshot taken during the run has it too
					assertEquals("v", String.valueOf(avm.snapshotPersistentMemory().get(name)));
				}, "a"));
				assertEquals("v", String.valueOf(avm.getVariable(name)));
				assertEquals(run + 1L, JRT.toLong(avm.getVariable("count")));
				avm.eval(AWK.compileExpression("(other = 1)"), record(""));
			}
			assertEquals(4, seen.size());
			assertEquals("v:v", eval(avm, "fresh0 \":\" fresh1", ""));
		}
	}

	@Test
	public void overrideKeepsTheTypeOfAnArrayThatTheExpressionDoesNotDeclare() throws Exception {
		AwkExpression field = AWK.compileExpression("$1");

		try (AVM avm = AWK.createAvm()) {
			AssocArray temp = retainNameAndTemp(avm);
			AwkRuntimeException refused = assertThrows(
					AwkRuntimeException.class,
					() -> avm.eval(field, record("cpu"), variable("temp", "scalar")));
			assertTrue(refused.getCause() instanceof IllegalArgumentException);
			assertSame(temp, avm.getVariable("temp"));
			assertEquals("srv 40", eval(avm, LABEL, "cpu"));
		}
	}

	@Test
	public void blankThatAScriptAssignedIsNotReplacedBySettingsVariable() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("x", "base");
		Awk awk = new Awk(settings);

		try (AVM avm = awk.createAvm()) {
			assertEquals("base", avm.eval(awk.compileExpression("x"), record("")));
			assertEquals("", String.valueOf(avm.eval(awk.compileExpression("(x = missing) \"\""), record(""))));
			assertEquals("[]", avm.eval(awk.compileExpression("\"[\" x \"]\""), record("")));
			avm.clearGlobals();
			assertEquals("[base]", avm.eval(awk.compileExpression("\"[\" x \"]\""), record("")));
		}
	}

	@Test
	public void symtabAssignmentOfASettingsVariableThatNoScriptDeclaresIsKept() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("x", "base");
		Awk awk = new Awk(settings);

		try (AVM avm = awk.createAvm()) {
			assertEquals("base", avm.eval(awk.compileExpression("SYMTAB[$1]"), record("x")));
			assertEquals("new", avm.eval(awk.compileExpression("(SYMTAB[$1] = $2)"), record("x new")));
			assertEquals("new", String.valueOf(avm.getVariable("x")));
			assertEquals("new", avm.eval(awk.compileExpression("x"), record("")));
		}
	}

	@Test
	public void refusedOverridesLeaveNoVariableBehindOnANewAvm() throws Exception {
		AwkExpression expression = AWK.compileExpression("\"[\" a b c d temp[1] \"]\"");
		Map<String, Object> overrides = new LinkedHashMap<String, Object>();
		overrides.put("a", "A");
		overrides.put("b", "B");
		overrides.put("c", "C");
		overrides.put("d", "D");
		// temp is an array for the expression
		overrides.put("temp", "scalar");

		try (AVM avm = AWK.createAvm()) {
			AwkRuntimeException refused = assertThrows(
					AwkRuntimeException.class,
					() -> avm.eval(expression, record(""), overrides));
			assertTrue(refused.getCause() instanceof IllegalArgumentException);
			// none of the valid ones was assigned by the refused call
			assertEquals("[]", avm.eval(expression, record("")));
		}
	}

	@Test
	public void inputSourceCannotStartARunWhileARecordIsPreparedForEval() throws Exception {
		AwkExpression field = AWK.compileExpression("$1");
		final List<Throwable> refusals = new ArrayList<Throwable>();

		try (AVM avm = AWK.createAvm()) {
			Object value = avm.eval(field, duringRun(() -> {
				try {
					avm.eval(field, record("nested"));
				} catch (IllegalStateException | IOException e) {
					refusals.add(e);
				}
			}, "outer"));
			assertEquals("outer", value);
			assertFalse(refusals.isEmpty());
			for (Throwable refusal : refusals) {
				assertTrue(refusal instanceof IllegalStateException);
			}
			assertEquals("x", avm.eval(field, record("x")));
		}
	}

	@Test
	public void variableAssignedWhileTheRecordIsReadIsNotAPerCallVariable() throws Exception {
		AwkExpression onlyX = AWK.compileExpression("x");
		AwkExpression both = AWK.compileExpression("x y");

		try (AVM avm = AWK.createAvm()) {
			// assigned by the input source, between the per-call variables and the
			// run: a settings-level variable, the initial value of a global
			Object value = avm.eval(
					onlyX,
					duringRun(() -> avm.assignVariable("y", "Y"), "record"),
					Collections.<String, Object>singletonMap("x", "X"));

			assertEquals("X", String.valueOf(value));
			// x stays, as a per-call variable does; y is no global yet
			assertEquals("X", String.valueOf(avm.snapshotPersistentMemory().get("x")));
			assertFalse(avm.snapshotPersistentMemory().containsKey("y"));
			assertEquals("XY", eval(avm, "x y", "record"));
			assertEquals("XY", String.valueOf(avm.eval(both, record("record"))));
		}
	}

	@Test
	public void expressionsWithTheSameGlobalsAlternateOnTheSameGlobals() throws Exception {
		AwkExpression first = AWK.compileExpression("$1");
		AwkExpression second = AWK.compileExpression("$2 * 2");
		AwkExpression counting = AWK.compileExpression("(n = n + 1) \":\" $1");

		// the expressions that only read fields have one layout: they run on the
		// same globals, without a frame of their own
		assertSame(first.getGlobalVariableLayout(), second.getGlobalVariableLayout());
		try (AVM avm = AWK.createAvm()) {
			for (int i = 1; i <= 3; i++) {
				assertEquals("a", avm.eval(first, record("a 2")));
				assertEquals(4L, ((Number) avm.eval(second, record("a 2"))).longValue());
				// another layout in between: its global is kept all along
				assertEquals(i + ":a", avm.eval(counting, record("a 2")));
			}
		}
	}

	@Test
	public void refusedOverridesAreNotThoseOfTheNextEvaluation() throws Exception {
		AwkExpression asArray = AWK.compileExpression("x[1]");
		AwkExpression asScalar = AWK.compileExpression("\"[\" x \"]\"");

		try (AVM avm = AWK.createAvm()) {
			assertThrows(AwkRuntimeException.class, () -> avm.eval(asArray, record("r"), variable("x", "bad")));
			// an evaluation on the runtime as it stands does not get the refused variable
			assertEquals("[]", avm.eval(asScalar));
		}
	}

	@Test
	public void scriptCannotAssignAScalarToAKeptArray() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			// the interpreter refuses it, in an expression as in a program
			assertThrows(AwkRuntimeException.class, () -> eval(avm, "(temp = 1)", ""));
			assertThrows(AwkRuntimeException.class, () -> eval(avm, "temp++", ""));
			assertThrows(AwkRuntimeException.class, () -> run(avm, AWK, "BEGIN { temp = 5 }"));
			assertEquals("2:40", eval(avm, "length(temp) \":\" temp[\"cpu\"]", ""));
		}
	}

	@Test
	public void keptGlobalNamedLikeAFunctionOfTheScriptIsNotInItsSymtab() throws Exception {
		try (AVM avm = AWK.createAvm()) {
			assertEquals("", run(avm, AWK, "BEGIN { f = 1 }"));
			assertEquals("0 7\n", run(avm, AWK, "function f() { return 7 } BEGIN { print (\"f\" in SYMTAB), f() }"));
			assertThrows(
					AwkRuntimeException.class,
					() -> run(avm, AWK, "function f() { return 7 } BEGIN { SYMTAB[\"f\"] = 2 }"));
			// the global is still there for the scripts that use it as a variable
			assertEquals("1\n", run(avm, AWK, "BEGIN { print f }"));
		}
	}

	@Test
	public void overrideOfARunRefusedForASettingsVariableIsNotKept() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("f", Long.valueOf(1L));
		Awk awk = new Awk(settings);
		AwkProgram withFunction = awk.compile("function f() { return 7 } BEGIN { print f() }");

		try (AVM avm = awk.createAvm()) {
			assertEquals("", run(avm, awk, "BEGIN { y = 1 }"));
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			AwkRuntimeException refused = assertThrows(
					AwkRuntimeException.class,
					() -> avm.execute(withFunction, records(), Collections.<String>emptyList(), variable("x", "X")));
			assertTrue(refused.getCause() instanceof IllegalArgumentException);
			// the override of the refused run was not assigned
			assertNull(avm.getVariable("x"));
			assertEquals("[]", eval(avm, "\"[\" x \"]\"", ""));
			assertEquals(1L, JRT.toLong(avm.getVariable("y")));
		}
	}

	@Test
	public void overridesOfAnEvaluationWhoseRecordCannotBeReadAreNotKept() throws Exception {
		AwkExpression unset = AWK.compileExpression("\"[\" x \"]\"");
		InputSource failing = new InputSource() {

			@Override
			public boolean nextRecord() throws IOException {
				throw new IOException("boom");
			}

			@Override
			public String getRecordText() {
				return null;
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

		try (AVM avm = AWK.createAvm()) {
			IOException failure = assertThrows(IOException.class, () -> avm.eval(unset, failing, variable("x", "X")));
			assertEquals("boom", failure.getMessage());
			// the evaluation did not run: its variable is not the one of the next
			assertNull(avm.getVariable("x"));
			assertEquals("[]", avm.eval(unset));
			assertEquals("[]", avm.eval(unset, record("")));
		}
	}

	@Test
	public void assignVariableOfANewNameIsVisibleAfterAnEvaluationWithOverrides() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("db 40", avm.eval(label, record("cpu"), variable("name", "db")));
			avm.assignVariable("fresh", "v");
			assertEquals("v", String.valueOf(avm.getVariable("fresh")));
			assertEquals("v", eval(avm, "fresh", ""));
		}
	}

	@Test
	public void overridesRefusedForArgvAreNotKept() throws Exception {
		AwkExpression expression = AWK.compileExpression("\"[\" x ARGV[1] \"]\"");
		Map<String, Object> overrides = new LinkedHashMap<String, Object>();
		overrides.put("x", "new");
		// ARGV is an array for the expression
		overrides.put("ARGV", "bad");

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			AwkRuntimeException refused = assertThrows(
					AwkRuntimeException.class,
					() -> avm.eval(expression, record(""), overrides));
			assertTrue(refused.getCause() instanceof IllegalArgumentException);
			assertNull(avm.getVariable("x"));
			assertEquals("[]", avm.eval(expression, record("")));
		}
	}

	@Test
	public void expressionWhoseBindingFailsLeavesNoLayoutInstalled() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("x", "s");
		Awk awk = new Awk(settings);
		AwkExpression assign = awk.compileExpression("(y = 7)");
		AwkExpression asArray = awk.compileExpression("x[1]");

		try (AVM avm = awk.createAvm()) {
			avm.prepareForEval("record");
			assertEquals(7L, avm.eval(assign));
			// x is a scalar in the settings: the expression is refused
			assertThrows(AwkRuntimeException.class, () -> avm.eval(asArray));
			// and its offsets do not address the globals of the previous one
			assertEquals("s", String.valueOf(avm.getVariable("x")));
			assertEquals(7L, JRT.toLong(avm.getVariable("y")));
			assertEquals(7L, avm.eval(assign));
		}
	}

	@Test
	public void runningScriptCannotClearOrRestoreTheGlobalsOfItsAvm() throws Exception {
		AwkProgram counting = AWK.compile("{ count++ }");
		final List<Throwable> refusals = new ArrayList<Throwable>();

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.execute(counting, duringRun(() -> {
				try {
					avm.clearGlobals();
				} catch (IllegalStateException e) {
					refusals.add(e);
				}
				try {
					avm.restorePersistentMemory(Collections.<String, Object>singletonMap("count", Long.valueOf(40L)));
				} catch (IllegalStateException e) {
					refusals.add(e);
				}
			}, "a", "b"));
			assertEquals(6, refusals.size());
			assertEquals(2L, JRT.toLong(avm.getVariable("count")));
			// between two runs, they are allowed
			avm.clearGlobals();
			assertNull(avm.getVariable("count"));
		}
	}

	@Test
	public void newArrayAssignedByNameDuringARunKeepsItsType() throws Exception {
		AwkProgram counting = AWK.compile("{ count++ }");
		final List<Throwable> refusals = new ArrayList<Throwable>();
		Map<String, Object> array = new LinkedHashMap<String, Object>();
		array.put("k", "v");

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.execute(counting, duringRun(() -> {
				avm.assignVariable("fresh", array);
				try {
					avm.assignVariable("fresh", "scalar");
				} catch (IllegalArgumentException e) {
					refusals.add(e);
				}
			}, "a"));
			assertEquals(2, refusals.size());
			assertTrue(avm.getVariable("fresh") instanceof Map);
			assertEquals("v", eval(avm, "fresh[\"k\"]", ""));
		}
	}

	@Test
	public void overrideOfARunRefusedForArgvOfTheSettingsIsNotKept() throws Exception {
		AwkSettings settings = new AwkSettings();
		// ARGV is an array for the expression below
		settings.putVariable("ARGV", "bad");
		Awk awk = new Awk(settings);
		AwkExpression usesArgv = awk.compileExpression("x ARGV[1]");

		try (AVM avm = awk.createAvm()) {
			assertEquals(1L, avm.eval(awk.compileExpression("(y = 1)"), record("")));
			AwkRuntimeException refused = assertThrows(
					AwkRuntimeException.class,
					() -> avm.eval(usesArgv, record(""), variable("x", "X")));
			assertTrue(refused.getCause() instanceof IllegalArgumentException);
			// the override of the refused evaluation was not assigned
			assertNull(avm.getVariable("x"));
			assertEquals(1L, JRT.toLong(avm.getVariable("y")));
		}
	}

	@Test
	public void declaredGlobalNamesOutliveTheEvaluation() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			avm.eval(label, record("cpu"));
			assertTrue(avm.getGlobalVariableNames().contains("name"));
			assertTrue(avm.getGlobalVariableNames().contains("temp"));
			avm.clearGlobals();
			assertTrue(avm.getGlobalVariableNames().contains("name"));
			avm.restorePersistentMemory(Collections.<String, Object>singletonMap("other", Long.valueOf(1L)));
			assertTrue(avm.getGlobalVariableNames().contains("temp"));
			// a reset of the runtime forgets the script
			avm.prepareForEval("record");
			assertTrue(avm.getGlobalVariableNames().isEmpty());
		}
	}

	@Test
	public void clearGlobalsStartsFromNoGlobals() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("srv 40", avm.eval(label, record("cpu")));
			assertEquals("srv 40", avm.eval(label, record("cpu")));
			avm.clearGlobals();
			assertEquals(" ", avm.eval(label, record("cpu")));
		}
	}

	@Test
	@SuppressWarnings("deprecation")
	public void deprecatedPersistingMethodsDoTheSame() throws Exception {
		AwkProgram count = AWK.compile("BEGIN { count++; printf \"%d\", count }");

		try (AVM avm = AWK.createAvm()) {
			StringBuilder out = new StringBuilder();
			avm.setAwkSink(new AppendableAwkSink(out, Locale.US));
			avm.executePersistingGlobals(count, records());
			avm.execute(count, records());
			avm.executePersistingGlobals(count, records(), Collections.<String>emptyList());
			avm.executePersistingGlobals(count, records(), Collections.<String>emptyList(), null);
			assertEquals("1234", out.toString());
			avm.clearPersistentGlobals();
			avm.execute(count, records());
			assertEquals("12341", out.toString());
		}
	}

	@Test
	public void restoredSnapshotDoesNotReplaceSettingsVariable() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("x", Long.valueOf(1L));
		Awk awk = new Awk(settings);
		Map<String, Object> snapshot = new LinkedHashMap<String, Object>();
		snapshot.put("x", Long.valueOf(2L));
		snapshot.put("y", Long.valueOf(3L));

		// as -v wins over the persistent memory on the command line
		try (AVM avm = awk.createAvm()) {
			avm.restorePersistentMemory(snapshot);
			assertEquals("1:3", avm.eval(awk.compileExpression("x \":\" y"), record("")));
		}
	}

	@Test
	public void emptyRuntimeRetainsAssignments() throws Exception {
		AwkExpression total = AWK.compileExpression("(total += $1)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals(5L, JRT.toLong(avm.eval(total, record("5"))));
			assertEquals(12L, JRT.toLong(avm.eval(total, record("7"))));
			assertEquals(12L, JRT.toLong(avm.getVariable("total")));
		}
	}

	@Test
	public void overrideReplacesRetainedValueAndStays() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);
		AwkExpression field = AWK.compileExpression("$1");

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("db 40", avm.eval(label, record("cpu"), variable("name", "db")));
			assertEquals("db 40", avm.eval(label, record("cpu")));
			// an override is assigned and stays, also when the expression does not name it
			assertEquals("cpu", avm.eval(field, record("cpu"), variable("name", "web")));
			assertEquals("web", String.valueOf(avm.getVariable("name")));
			assertEquals("web 40", avm.eval(label, record("cpu")));
			// and also when no script has ever named it
			assertEquals("cpu", avm.eval(field, record("cpu"), variable("fresh", "new")));
			assertEquals("new", String.valueOf(avm.snapshotPersistentMemory().get("fresh")));
		}
	}

	@Test
	public void overrideMayHoldAnArray() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);
		Map<String, Object> replacement = new LinkedHashMap<String, Object>();
		replacement.put("cpu", Long.valueOf(55L));

		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			assertEquals("srv 55", avm.eval(label, record("cpu"), variable("temp", replacement)));
			// the expression got a copy: reading temp["disk"] did not add to the map of the host
			assertEquals("srv ", avm.eval(label, record("disk")));
			assertEquals(1, replacement.size());
		}
	}

	@Test
	public void rejectedOverrideLeavesRetainedGlobalsUntouched() throws Exception {
		AwkExpression label = AWK.compileExpression(LABEL);

		try (AVM avm = AWK.createAvm()) {
			AssocArray temp = retainNameAndTemp(avm);
			// refused like any variable that a script cannot take
			AwkRuntimeException refused = assertThrows(
					AwkRuntimeException.class,
					() -> avm.eval(label, record("cpu"), variable("temp", "scalar")));
			assertTrue(refused.getCause() instanceof IllegalArgumentException);
			assertTrue(refused.getMessage().contains("temp"));
			assertEquals("srv", avm.getVariable("name"));
			assertSame(temp, avm.getVariable("temp"));
			assertEquals("srv 40", avm.eval(label, record("cpu")));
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
			assertThrows(AwkRuntimeException.class, () -> avm.eval(failing, record("")));
			assertThrows(AwkRuntimeException.class, () -> avm.eval(asArray, record("")));
			assertEquals("1:srv:40", avm.eval(read, record("")));
		}
	}

	@Test
	public void nullArgumentsAreRejected() throws Exception {
		AwkExpression expression = AWK.compileExpression("1");

		try (AVM avm = AWK.createAvm()) {
			assertThrows(NullPointerException.class, () -> avm.eval(null, record("")));
			assertThrows(NullPointerException.class, () -> avm.eval(expression, null));
		}
	}

	/**
	 * Runs a script on the given runtime, persisting its globals.
	 *
	 * @param avm runtime to run the script on
	 * @param awk engine that compiles the script
	 * @param script the AWK script
	 * @param input the input records of the script
	 * @return what the script printed
	 * @throws IOException when the script fails
	 * @throws ExitException when the script exits with a code
	 */
	@Test
	public void settingsArrayIsCopiedWhenRunUsesIt() throws Exception {
		List<String> values = new ArrayList<>(Arrays.asList("a"));
		AwkSettings settings = new AwkSettings();
		settings.putVariable("values", values);
		Awk awk = new Awk(settings);
		try (AVM avm = awk.createAvm()) {
			values.add("b");
			assertEquals("2 b\n", run(avm, awk, "BEGIN { print length(values), values[1] }"));
			// the run's copy stays, apart from the caller's list
			values.add("c");
			assertEquals("2\n", run(avm, awk, "BEGIN { print length(values) }"));
			// without the globals, the next run copies the list again
			avm.clearGlobals();
			assertEquals("3\n", run(avm, awk, "BEGIN { print length(values) }"));
			// read by name before a run uses it, it is an AWK array too, the same
			// for each lookup, until the globals are cleared
			avm.clearGlobals();
			Object read = avm.getVariable("values");
			assertTrue(read instanceof AssocArray);
			assertSame(read, avm.getVariable("values"));
			assertEquals("3\n", run(avm, awk, "BEGIN { print length(values) }"));
			// the caller's list stays the initial value
			values.add("d");
			avm.clearGlobals();
			assertEquals("4\n", run(avm, awk, "BEGIN { print length(values) }"));
		}
	}

	/**
	 * The run builder runs on a caller-owned AVM: it keeps the globals from one
	 * run to the next, leaves the AVM open, and a snapshot carries the globals
	 * into another AVM.
	 *
	 * @throws Exception when the runs fail
	 */
	@Test
	public void runBuilderKeepsGlobalsOfCallerAvm() throws Exception {
		AwkProgram counting = AWK.compile("{ count++ } END { print count; exit 0 }");
		Map<String, Object> globals;
		try (AVM avm = AWK.createAvm()) {
			assertEquals("2\n", AWK.script(counting).input("a\nb\n").avm(avm).execute());
			assertEquals("3\n", AWK.script(counting).input("c\n").avm(avm).execute());
			// the builder did not close the AVM
			assertEquals("30", eval(avm, "count * 10", ""));
			globals = avm.snapshotPersistentMemory();
		}
		try (AVM avm = AWK.createAvm()) {
			avm.restorePersistentMemory(globals);
			StringBuilder out = new StringBuilder();
			AWK.script(counting).input(record("d")).avm(avm).execute(out);
			assertEquals("4\n", out.toString());
		}
	}

	/**
	 * A global that a run only reads is not part of the persistent memory: the
	 * next run, on another AVM, can still make it an array (#738).
	 *
	 * @throws Exception when the runs fail
	 */
	@Test
	public void snapshotLeavesOutGlobalsThatWereNeverAssigned() throws Exception {
		String counting = "{ seen[$1] = 1 } END { print length(seen), x + 0 }";
		Map<String, Object> globals;
		try (AVM avm = AWK.createAvm()) {
			assertEquals("0 0\n", run(avm, AWK, counting));
			globals = avm.snapshotPersistentMemory();
		}
		assertFalse(globals.containsKey("seen"));
		assertFalse(globals.containsKey("x"));
		try (AVM avm = AWK.createAvm()) {
			avm.restorePersistentMemory(globals);
			assertEquals("1 0\n", run(avm, AWK, counting, "a"));
		}
	}

	/**
	 * A snapshot taken while the script runs leaves out the globals that the
	 * script has not assigned yet (#738).
	 *
	 * @throws Exception when the run fails
	 */
	@Test
	public void snapshotTakenDuringARunLeavesOutGlobalsThatWereNeverAssigned() throws Exception {
		AwkProgram reading = AWK.compile("{ total += x }");
		final List<Map<String, Object>> snapshots = new ArrayList<Map<String, Object>>();
		try (AVM avm = AWK.createAvm()) {
			retainNameAndTemp(avm);
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), Locale.US));
			avm.execute(reading, duringRun(() -> snapshots.add(avm.snapshotPersistentMemory()), "a"));
		}
		Map<String, Object> last = snapshots.get(snapshots.size() - 1);
		assertFalse(last.containsKey("x"));
		assertEquals(0L, JRT.toLong(last.get("total")));
		assertEquals("srv", last.get("name"));
	}

	/**
	 * A snapshot saved before #738 may hold a global that was never assigned:
	 * restoring it leaves that global unassigned.
	 *
	 * @throws Exception when the run fails
	 */
	@Test
	public void restoreSkipsGlobalsThatWereNeverAssigned() throws Exception {
		Map<String, Object> legacy = new LinkedHashMap<String, Object>();
		legacy.put("seen", new UninitializedObject());
		legacy.put("count", Long.valueOf(2L));
		try (AVM avm = AWK.createAvm()) {
			avm.restorePersistentMemory(legacy);
			assertFalse(avm.snapshotPersistentMemory().containsKey("seen"));
			assertEquals("1 3\n", run(avm, AWK, "{ seen[$1] = 1; count++ } END { print length(seen), count }", "a"));
		}
	}

	/**
	 * The run builder refuses an AVM created by another {@link Awk}, so that a
	 * sandboxed engine cannot run on a runtime that is not sandboxed.
	 *
	 * @throws Exception when the AVMs cannot be closed
	 */
	@Test
	public void runBuilderRejectsAvmOfAnotherAwk() throws Exception {
		SandboxedAwk sandboxed = new SandboxedAwk();
		AwkSettings shared = new AwkSettings();
		Awk withGawk = new Awk(shared);
		try (
				AVM other = new Awk().createAvm();
				AVM otherExtensions = new Awk(Collections.<JawkExtension>emptyList(), shared).createAvm();
				AVM notSandboxed = new AVM(sandboxed.getSettings(), sandboxed.getExtensionInstances())) {
			assertThrows(IllegalArgumentException.class, () -> AWK.script("BEGIN {}").avm(other));
			assertThrows(IllegalArgumentException.class, () -> withGawk.script("BEGIN {}").avm(otherExtensions));
			assertThrows(IllegalArgumentException.class, () -> sandboxed.script("BEGIN {}").avm(notSandboxed));
		}
		try (AVM own = sandboxed.createAvm()) {
			assertEquals("ok\n", sandboxed.script("BEGIN { print \"ok\" }").avm(own).execute());
		}
	}

	/**
	 * On a caller-owned AVM, the run builder finishes the output pipes of the
	 * run before it returns, as it does when it closes a fresh AVM.
	 *
	 * @throws Exception when the run fails
	 */
	@Test
	public void runBuilderFinishesPipesOnCallerAvm() throws Exception {
		String command = System.getProperty("os.name").contains("Windows") ? "more" : "cat";
		try (AVM avm = AWK.createAvm()) {
			String out = AWK.script("BEGIN { print \"piped\" | \"" + command + "\" }").avm(avm).execute();
			assertEquals("piped", out.trim());
		}
	}

	/**
	 * On a caller-owned AVM, a run without an error stream writes its
	 * diagnostics to {@link System#err} again, not to the error stream of a
	 * previous run.
	 *
	 * @throws Exception when the runs fail
	 */
	@Test
	public void runBuilderResetsWarningStreamOnCallerAvm() throws Exception {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		PrintStream first = new PrintStream(bytes, true, "UTF-8");
		try (AVM avm = AWK.createAvm()) {
			AWK.script("BEGIN { print \"one\" > \"/dev/stderr\" }").avm(avm).errorStream(first).execute();
			AWK.script("BEGIN { print \"two\" > \"/dev/stderr\" }").avm(avm).execute();
		}
		assertEquals("one", bytes.toString("UTF-8").trim());
	}

	private static String run(AVM avm, Awk awk, String script, String... input) throws IOException, ExitException {
		StringBuilder out = new StringBuilder();
		avm.setAwkSink(new AppendableAwkSink(out, Locale.US));
		avm.execute(awk.compile(script), records(input));
		return out.toString();
	}

	/**
	 * Evaluates an expression against the globals that the given runtime
	 * retains.
	 *
	 * @param avm runtime that retains the globals
	 * @param expression the AWK expression
	 * @param text the record that the expression is evaluated on
	 * @return the value of the expression, as a text
	 * @throws IOException when the evaluation fails
	 */
	private static String eval(AVM avm, String expression, String text) throws IOException {
		return String.valueOf(avm.eval(AWK.compileExpression(expression), record(text)));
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

	private static InputSource record(String text) {
		return records(text);
	}

	/**
	 * Returns an input source that runs the given action each time the script
	 * asks for a record, that is, while the script is running.
	 *
	 * @param action what to do while the script runs
	 * @param texts the records
	 * @return the input source
	 */
	private static InputSource duringRun(final Runnable action, String... texts) {
		final InputSource source = records(texts);
		return new InputSource() {

			@Override
			public boolean nextRecord() throws IOException {
				action.run();
				return source.nextRecord();
			}

			@Override
			public String getRecordText() {
				return source.getRecordText();
			}

			@Override
			public List<String> getFields() {
				return source.getFields();
			}

			@Override
			public boolean isFromFilenameList() {
				return false;
			}
		};
	}

	private static InputSource records(String... texts) {
		final List<String> records = Arrays.asList(texts);
		return new InputSource() {

			private int index = -1;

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
		};
	}
}
