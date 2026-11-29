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

import static io.jawk.AwkTestSupport.awkTest;
import static io.jawk.AwkTestSupport.evalAgainRun;
import static io.jawk.AwkTestSupport.evalRun;
import static io.jawk.AwkTestSupport.executeRun;
import static io.jawk.AwkTestSupport.persistentRun;

import org.junit.Test;

/**
 * Tests that a reused runtime starts every plain run with uninitialized
 * globals, although it reuses the global layout (and the globals array) of
 * the compiled program or expression it ran last.
 */
public class GlobalLayoutReuseTest {

	private static final String APPEND_FIELD = "(seen = seen $1)";
	private static final String COUNT = "BEGIN { count++; printf \"[%s]\\n\", count }";

	@Test
	public void repeatedEvalOfSameExpressionStartsWithUninitializedGlobals() throws Exception {
		String expression = "(seen = seen $1) \":\" length(seen)";
		awkTest("each eval of one expression starts with uninitialized globals")
				.runsOnSharedRuntime(evalRun(expression, "a"), evalRun(expression, "b"), evalRun(expression, "c"))
				.expectLines("a:1", "b:1", "c:1")
				.runAndAssert();
	}

	@Test
	public void repeatedEvalDoesNotKeepArrayGlobals() throws Exception {
		String expression = "(seen[$1] = seen[$1] $1) \":\" (total += split($0, parts)) \":\" length(seen)";
		awkTest("each eval of one expression starts with empty array globals")
				.runsOnSharedRuntime(evalRun(expression, "a b"), evalRun(expression, "a b c"), evalRun(expression, "b"))
				.expectLines("a:2:1", "a:3:1", "b:1:1")
				.runAndAssert();
	}

	@Test
	public void evalWithoutNewRecordGoesOnWithTheSameGlobals() throws Exception {
		awkTest("globals last until the next fresh eval state")
				.runsOnSharedRuntime(
						evalRun(APPEND_FIELD, "a"),
						evalAgainRun(APPEND_FIELD),
						evalRun(APPEND_FIELD, "b"),
						evalAgainRun(APPEND_FIELD),
						evalAgainRun(APPEND_FIELD))
				.expectLines("a", "aa", "b", "bb", "bbb")
				.runAndAssert();
	}

	@Test
	public void alternatingExpressionsOnOneRuntimeDoNotShareGlobals() throws Exception {
		String first = "(a = a $1) \"|\" b";
		String second = "(b = b $1) \"|\" a \"|\" c";
		awkTest("two expressions evaluated in turn never see each other's globals")
				.runsOnSharedRuntime(
						evalRun(first, "x"),
						evalRun(second, "y"),
						evalRun(first, "x"),
						evalRun(second, "y"),
						evalRun(second, "z"),
						evalRun(first, "w"))
				.expectLines("x|", "y||", "x|", "y||", "z||", "w|")
				.runAndAssert();
	}

	@Test
	public void executeAfterEvalStartsWithUninitializedGlobals() throws Exception {
		String program = "BEGIN { printf \"[%s]\\n\", seen; seen = \"program\" }";
		awkTest("a program executed after an eval starts with uninitialized globals")
				.runsOnSharedRuntime(evalRun(APPEND_FIELD, "a"), executeRun(program, ""), executeRun(program, ""))
				.expectLines("a", "[]", "[]")
				.runAndAssert();
	}

	@Test
	public void evalAfterExecuteStartsWithUninitializedGlobals() throws Exception {
		String program = "BEGIN { seen = \"program\"; printf \"[%s]\\n\", seen }";
		awkTest("an eval after an execution starts with uninitialized globals")
				.runsOnSharedRuntime(
						executeRun(program, ""),
						evalRun(APPEND_FIELD, "a"),
						executeRun(program, ""),
						evalRun(APPEND_FIELD, "b"),
						evalRun(APPEND_FIELD, "c"))
				.expectLines("[program]", "a", "[program]", "b", "c")
				.runAndAssert();
	}

	@Test
	public void repeatedExecuteStartsWithUninitializedGlobals() throws Exception {
		awkTest("each execution on a shared runtime starts with uninitialized globals")
				.script("{ count++; seen[$1] } END { print count, length(seen) }")
				.executionsOnSharedRuntime("a\nb\n", "c\n", "d\ne\nf\n")
				.expectLines("2 2", "1 1", "3 3")
				.runAndAssert();
	}

	@Test
	public void preassignedGlobalsAreAppliedOnEachExecution() throws Exception {
		awkTest("pre-assigned globals are applied again on each execution").script("{ total += step } END { print total }")
				.preassign("step", 10)
				.executionsOnSharedRuntime("a\n", "a\nb\n")
				.expectLines("10", "20")
				.runAndAssert();
	}

	@Test
	public void persistentExecutionStillCarriesGlobals() throws Exception {
		awkTest("persistent executions carry globals, plain executions drop them")
				.runsOnSharedRuntime(
						executeRun(COUNT, ""),
						executeRun(COUNT, ""),
						persistentRun(COUNT, ""),
						persistentRun(COUNT, ""),
						executeRun(COUNT, ""),
						persistentRun(COUNT, ""))
				.expectLines("[1]", "[1]", "[2]", "[3]", "[1]", "[2]")
				.runAndAssert();
	}

	@Test
	public void evalReplacesThePersistentGlobalsWithItsOwn() throws Exception {
		String expression = "(count = count \"+\")";
		String program = "BEGIN { count = count \"p\"; print count }";
		// Each eval starts from uninitialized globals, whatever was carried, and
		// the next persistent execution imports the globals of the last run.
		awkTest("an eval starts with uninitialized globals after persistent executions")
				.runsOnSharedRuntime(
						persistentRun(program, ""),
						persistentRun(program, ""),
						evalRun(expression, "a"),
						evalRun(expression, "a"),
						persistentRun(program, ""))
				.expectLines("p", "pp", "+", "+", "+p")
				.runAndAssert();
	}
}
