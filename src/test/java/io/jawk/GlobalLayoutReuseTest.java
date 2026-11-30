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
import java.util.Map;
import org.junit.Test;
import io.jawk.backend.AVM;
import io.jawk.jrt.AppendableAwkSink;
import io.jawk.jrt.InputSource;

/**
 * Tests that a reused {@link AVM} whose globals are cleared starts the next
 * run with uninitialized globals, although it reuses the global layout (and
 * the globals array) of the compiled program or expression it ran last, and
 * that a run on globals that are not cleared goes on with them.
 */
public class GlobalLayoutReuseTest {

	private static final Awk AWK = new Awk();

	@Test
	public void repeatedEvalOfSameExpressionStartsWithUninitializedGlobalsOnceCleared() throws Exception {
		AwkExpression expression = AWK.compileExpression("(seen = seen $1) \":\" length(seen)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("a:1", avm.eval(expression, record("a")));
			avm.clearGlobals();
			assertEquals("b:1", avm.eval(expression, record("b")));
			avm.clearGlobals();
			assertEquals("c:1", avm.eval(expression, record("c")));
		}
	}

	@Test
	public void repeatedEvalOfSameExpressionGoesOnWithItsGlobals() throws Exception {
		AwkExpression expression = AWK.compileExpression("(seen = seen $1) \":\" length(seen)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("a:1", avm.eval(expression, record("a")));
			assertEquals("ab:2", avm.eval(expression, record("b")));
			assertEquals("abc:3", avm.eval(expression, record("c")));
		}
	}

	@Test
	public void clearedGlobalsDoNotKeepArrays() throws Exception {
		AwkExpression expression = AWK
				.compileExpression("(seen[$1] = seen[$1] $1) \":\" (total += split($0, parts)) \":\" length(seen)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("a:2:1", avm.eval(expression, record("a b")));
			avm.clearGlobals();
			assertEquals("a:3:1", avm.eval(expression, record("a b c")));
			avm.clearGlobals();
			assertEquals("b:1:1", avm.eval(expression, record("b")));
		}
	}

	@Test
	public void repeatedEvalAfterPrepareForEvalGoesOnWithTheSameGlobals() throws Exception {
		AwkExpression expression = AWK.compileExpression("(count = count + 1)");

		try (AVM avm = AWK.createAvm()) {
			for (int i = 0; i < 3; i++) {
				avm.clearGlobals();
				avm.prepareForEval("record");
				assertEquals(1, ((Number) avm.eval(expression)).intValue());
				// The same eval state goes on, also over a new prepareForEval().
				assertEquals(2, ((Number) avm.eval(expression)).intValue());
				avm.prepareForEval("record");
				assertEquals(3, ((Number) avm.eval(expression)).intValue());
			}
		}
	}

	@Test
	public void alternatingExpressionsOnOneAvmDoNotShareClearedGlobals() throws Exception {
		AwkExpression first = AWK.compileExpression("(a = a $1) \"|\" b");
		AwkExpression second = AWK.compileExpression("(b = b $1) \"|\" a \"|\" c");

		try (AVM avm = AWK.createAvm()) {
			for (int i = 0; i < 3; i++) {
				avm.clearGlobals();
				assertEquals("x|", avm.eval(first, record("x")));
				avm.clearGlobals();
				assertEquals("y||", avm.eval(second, record("y")));
			}
			avm.clearGlobals();
			assertEquals("z||", avm.eval(second, record("z")));
			avm.clearGlobals();
			assertEquals("w|", avm.eval(first, record("w")));
		}
	}

	@Test
	public void alternatingExpressionsOnOneAvmShareTheirGlobalsByName() throws Exception {
		AwkExpression first = AWK.compileExpression("(a = a $1) \"|\" b");
		AwkExpression second = AWK.compileExpression("(b = b $1) \"|\" a \"|\" c");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("x|", avm.eval(first, record("x")));
			assertEquals("y|x|", avm.eval(second, record("y")));
			assertEquals("xx|y", avm.eval(first, record("x")));
			assertEquals("yz|xx|", avm.eval(second, record("z")));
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
	public void executeAfterEvalStartsWithUninitializedGlobalsOnceCleared() throws Exception {
		AwkExpression expression = AWK.compileExpression("(seen = seen $1)");
		AwkProgram program = AWK.compile("BEGIN { printf \"[%s]\", seen; seen = \"program\" }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("a", avm.eval(expression, record("a")));
			avm.clearGlobals();
			assertEquals("[]", execute(avm, program));
			avm.clearGlobals();
			assertEquals("[]", execute(avm, program));
			// not cleared: the program reads what it left
			assertEquals("[program]", execute(avm, program));
		}
	}

	@Test
	public void evalAfterExecuteReadsGlobalsOfProgramUnlessCleared() throws Exception {
		AwkProgram program = AWK.compile("BEGIN { seen = \"program\"; printf \"[%s]\", seen }");
		AwkExpression expression = AWK.compileExpression("(seen = seen $1)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("[program]", execute(avm, program));
			assertEquals("programa", avm.eval(expression, record("a")));
			assertEquals("[program]", execute(avm, program));
			avm.clearGlobals();
			assertEquals("b", avm.eval(expression, record("b")));
			avm.clearGlobals();
			assertEquals("c", avm.eval(expression, record("c")));
		}
	}

	@Test
	public void repeatedExecuteStartsWithUninitializedGlobalsOnceCleared() throws Exception {
		AwkProgram program = AWK.compile("{ count++; seen[$1] } END { printf \"%d %d\", count, length(seen) }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("2 2", execute(avm, program, "a", "b"));
			avm.clearGlobals();
			assertEquals("1 1", execute(avm, program, "c"));
			avm.clearGlobals();
			assertEquals("3 3", execute(avm, program, "d", "e", "f"));
			// not cleared: the counts go on
			assertEquals("4 4", execute(avm, program, "g"));
		}
	}

	@Test
	public void perCallVariablesAreAssignedOnEachExecution() throws Exception {
		AwkProgram program = AWK.compile("{ total += step } END { printf \"%d\", total }");
		Map<String, Object> step = Collections.<String, Object>singletonMap("step", Integer.valueOf(10));

		try (AVM avm = AWK.createAvm()) {
			StringBuilder out = new StringBuilder();
			avm.setAwkSink(new AppendableAwkSink(out, Locale.US));
			avm.execute(program, records("a"), Collections.<String>emptyList(), step);
			assertEquals("10", out.toString());
			avm.clearGlobals();
			out.setLength(0);
			avm.execute(program, records("a", "b"), Collections.<String>emptyList(), step);
			assertEquals("20", out.toString());
		}
	}

	@Test
	public void executionCarriesGlobalsUntilTheyAreCleared() throws Exception {
		AwkProgram program = AWK.compile("BEGIN { count++; printf \"[%s]\", count }");
		AwkExpression expression = AWK.compileExpression("(count = count + 5)");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("[1]", execute(avm, program));
			assertEquals("[2]", execute(avm, program));
			// The deprecated name does the same.
			assertEquals("[3]", executePersistent(avm, program));
			// An evaluation reads the globals of the program, by name.
			assertEquals(8, ((Number) avm.eval(expression, record("a"))).intValue());
			assertEquals(13, ((Number) avm.eval(expression, record("a"))).intValue());
			assertEquals("[14]", execute(avm, program));
			avm.clearGlobals();
			assertEquals("[1]", execute(avm, program));
		}
	}

	private static InputSource record(String text) {
		return text == null ? records() : records(text);
	}

	private static InputSource records(final String... texts) {
		return new InputSource() {
			private int index = -1;

			@Override
			public boolean nextRecord() {
				if (index + 1 >= texts.length) {
					return false;
				}
				index++;
				return true;
			}

			@Override
			public String getRecordText() {
				return index >= 0 && index < texts.length ? texts[index] : null;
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

	private static String execute(AVM avm, AwkProgram program, String... input) throws Exception {
		StringBuilder out = new StringBuilder();
		avm.setAwkSink(new AppendableAwkSink(out, Locale.US));
		avm.execute(program, records(input), Collections.<String>emptyList(), null);
		return out.toString();
	}

	@SuppressWarnings("deprecation")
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
