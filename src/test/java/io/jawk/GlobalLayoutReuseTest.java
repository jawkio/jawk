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

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.junit.Test;
import io.jawk.backend.AVM;
import io.jawk.jrt.AppendableAwkSink;
import io.jawk.jrt.InputSource;

/**
 * Tests that a reused {@link AVM} starts every plain run with uninitialized
 * globals, although it reuses the global layout (and the globals array) of
 * the compiled program or expression it ran last.
 */
public class GlobalLayoutReuseTest {

	private static final Awk AWK = new Awk();

	@Test
	public void repeatedEvalOfSameExpressionStartsWithUninitializedGlobals() throws Exception {
		AwkExpression expression = AWK.compileExpression("(seen = seen $1) \":\" length(seen)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("a:1", avm.eval(expression, record("a")));
			assertEquals("b:1", avm.eval(expression, record("b")));
			assertEquals("c:1", avm.eval(expression, record("c")));
		}
	}

	@Test
	public void repeatedEvalDoesNotKeepArrayGlobals() throws Exception {
		AwkExpression expression = AWK
				.compileExpression("(seen[$1] = seen[$1] $1) \":\" (total += split($0, parts)) \":\" length(seen)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("a:2:1", avm.eval(expression, record("a b")));
			assertEquals("a:3:1", avm.eval(expression, record("a b c")));
			assertEquals("b:1:1", avm.eval(expression, record("b")));
		}
	}

	@Test
	public void repeatedEvalAfterPrepareForEvalStartsWithUninitializedGlobals() throws Exception {
		AwkExpression expression = AWK.compileExpression("(count = count + 1)");

		try (AVM avm = AWK.createAvm()) {
			for (int i = 0; i < 3; i++) {
				avm.prepareForEval("record");
				assertEquals(1, ((Number) avm.eval(expression)).intValue());
				// Without a new prepareForEval(), the same eval state goes on.
				assertEquals(2, ((Number) avm.eval(expression)).intValue());
			}
		}
	}

	@Test
	public void alternatingExpressionsOnOneAvmDoNotShareGlobals() throws Exception {
		AwkExpression first = AWK.compileExpression("(a = a $1) \"|\" b");
		AwkExpression second = AWK.compileExpression("(b = b $1) \"|\" a \"|\" c");

		try (AVM avm = AWK.createAvm()) {
			for (int i = 0; i < 3; i++) {
				assertEquals("x|", avm.eval(first, record("x")));
				assertEquals("y||", avm.eval(second, record("y")));
			}
			assertEquals("z||", avm.eval(second, record("z")));
			assertEquals("w|", avm.eval(first, record("w")));
		}
	}

	@Test
	public void sharedExpressionIsIndependentOnEachAvm() throws Exception {
		AwkExpression expression = AWK.compileExpression("(seen = seen $1)");

		try (AVM first = AWK.createAvm(); AVM second = AWK.createAvm()) {
			first.prepareForEval("a");
			second.prepareForEval("b");
			assertEquals("a", first.eval(expression));
			assertEquals("b", second.eval(expression));
			assertEquals("aa", first.eval(expression));
			assertEquals("bb", second.eval(expression));
		}
	}

	@Test
	public void executeAfterEvalStartsWithUninitializedGlobals() throws Exception {
		AwkExpression expression = AWK.compileExpression("(seen = seen $1)");
		AwkProgram program = AWK.compile("BEGIN { printf \"[%s]\", seen; seen = \"program\" }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("a", avm.eval(expression, record("a")));
			assertEquals("[]", execute(avm, program));
			assertEquals("[]", execute(avm, program));
		}
	}

	@Test
	public void evalAfterExecuteStartsWithUninitializedGlobals() throws Exception {
		AwkProgram program = AWK.compile("BEGIN { seen = \"program\"; printf \"[%s]\", seen }");
		AwkExpression expression = AWK.compileExpression("(seen = seen $1)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("[program]", execute(avm, program));
			assertEquals("a", avm.eval(expression, record("a")));
			assertEquals("[program]", execute(avm, program));
			assertEquals("b", avm.eval(expression, record("b")));
			assertEquals("c", avm.eval(expression, record("c")));
		}
	}

	@Test
	public void repeatedExecuteStartsWithUninitializedGlobals() throws Exception {
		AwkTestSupport.awkTest("each execution on a shared runtime starts with uninitialized globals")
				.script("{ count++; seen[$1] } END { print count, length(seen) }")
				.executionsOnSharedRuntime("a\nb\n", "c\n", "d\ne\nf\n")
				.expectLines("2 2", "1 1", "3 3")
				.runAndAssert();
	}

	@Test
	public void preassignedGlobalsAreAppliedOnEachExecution() throws Exception {
		AwkTestSupport.awkTest("pre-assigned globals are applied again on each execution")
				.script("{ total += step } END { print total }")
				.preassign("step", 10)
				.executionsOnSharedRuntime("a\n", "a\nb\n")
				.expectLines("10", "20")
				.runAndAssert();
	}

	@Test
	public void persistentExecutionStillCarriesGlobals() throws Exception {
		AwkProgram program = AWK.compile("BEGIN { count++; printf \"[%s]\", count }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("[1]", execute(avm, program));
			assertEquals("[1]", execute(avm, program));
			assertEquals("[2]", executePersistent(avm, program));
			assertEquals("[3]", executePersistent(avm, program));
			// A plain execution drops the carried globals, as it always did.
			assertEquals("[1]", execute(avm, program));
			assertEquals("[2]", executePersistent(avm, program));
		}
	}

	@Test
	public void evalReplacesThePersistentGlobalsWithItsOwn() throws Exception {
		AwkProgram program = AWK.compile("BEGIN { count++; printf \"[%s]\", count }");
		AwkExpression expression = AWK.compileExpression("(count = count + 5)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("[1]", executePersistent(avm, program));
			assertEquals("[2]", executePersistent(avm, program));
			// Each eval starts from uninitialized globals, whatever was carried.
			assertEquals(5, ((Number) avm.eval(expression, record("a"))).intValue());
			assertEquals(5, ((Number) avm.eval(expression, record("a"))).intValue());
			// The next persistent execution imports the globals of the last run.
			assertEquals("[6]", executePersistent(avm, program));
			avm.clearPersistentGlobals();
			assertEquals("[1]", executePersistent(avm, program));
		}
	}

	private static InputSource record(String text) {
		return new InputSource() {
			private boolean consumed;

			@Override
			public boolean nextRecord() {
				if (consumed || text == null) {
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

	private static String execute(AVM avm, AwkProgram program) throws Exception {
		StringBuilder out = new StringBuilder();
		avm.setAwkSink(new AppendableAwkSink(out, Locale.US));
		avm.execute(program, record(null), Collections.<String>emptyList(), null);
		return out.toString();
	}

	private static String executePersistent(AVM avm, AwkProgram program) throws Exception {
		StringBuilder out = new StringBuilder();
		avm.setAwkSink(new AppendableAwkSink(out, Locale.US));
		avm.executePersistingGlobals(
				program,
				record(null),
				Collections.<String>emptyList(),
				Collections.<String, Object>emptyMap());
		return out.toString();
	}
}
