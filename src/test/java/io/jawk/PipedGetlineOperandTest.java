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

import org.junit.Test;

/**
 * Tests that {@code command | getline [var]} is an operand, as in gawk: a
 * comparison ({@code <} included), an arithmetic operator or another operand
 * to concatenate can follow it, and applies to the result of the getline. The
 * command is everything on the left that binds tighter than a comparison.
 * Expected results come from gawk 5.2.1 (and mawk 1.3.4 where it agrees).
 */
public class PipedGetlineOperandTest {

	@Test
	public void whileLoopComparesTheResultOfTheGetlineVar() throws Exception {
		AwkTestSupport.awkTest("while (cmd | getline line > 0) reads every line of the command")
				.script("BEGIN { while (\"echo a; echo b\" | getline line > 0) { n++; s = s line }; print n, s }")
				.posixOnly()
				.expectLines("2 ab")
				.runAndAssert();
	}

	@Test
	public void whileLoopComparesTheResultOfTheGetlineIntoRecord() throws Exception {
		AwkTestSupport.awkTest("while (cmd | getline > 0) reads every line of the command into $0")
				.script("BEGIN { while (\"echo a; echo b\" | getline > 0) n++; print n, $0 }")
				.posixOnly()
				.expectLines("2 b")
				.runAndAssert();
	}

	@Test
	public void ifAndForConditionsCompareTheResultOfTheGetline() throws Exception {
		AwkTestSupport.awkTest("cmd | getline var > 0 works as an if and a for condition")
				.script(
						"BEGIN { if (\"echo hi\" | getline y > 0) print \"got\", y;"
								+ " for (; \"echo a; echo b\" | getline z > 0; ) n++; print n, z }")
				.posixOnly()
				.expectLines("got hi", "2 b")
				.runAndAssert();
	}

	@Test
	public void comparisonOperatorsApplyToTheResultOfTheGetline() throws Exception {
		AwkTestSupport.awkTest("==, !=, >=, <= and > compare the result of cmd | getline var")
				.script(
						"BEGIN { a = \"echo 1\" | getline v1 == 1; b = \"echo 2\" | getline v2 != 0;"
								+ " c = \"echo 3\" | getline v3 >= 1; d = \"echo 4\" | getline v4 <= 0;"
								+ " e = \"echo 5\" | getline > 0; print a, b, c, d, e, v1, v4, $0 }")
				.expectLines("1 1 1 0 1 1 4 5")
				.runAndAssert();
	}

	@Test
	public void lessThanAfterPipedGetlineIsAComparison() throws Exception {
		AwkTestSupport.awkTest("< after cmd | getline [var] compares instead of naming a file")
				.script(
						"BEGIN { r = \"echo hi\" | getline y < 1; s = \"echo ho\" | getline < 2;"
								+ " t = \"echo hu\" | getline z < 1 ? \"t\" : \"f\"; print r, y, s, $0, t, z }")
				.expectLines("0 hi 1 ho f hu")
				.runAndAssert();
	}

	@Test
	public void arithmeticOperatorsApplyToTheResultOfTheGetline() throws Exception {
		AwkTestSupport.awkTest("+, -, *, /, % and ^ apply to the result of cmd | getline var")
				.script(
						"BEGIN { a = \"echo 1\" | getline v + 1; b = \"echo 2\" | getline v - 1;"
								+ " c = \"echo 3\" | getline v * 3; d = \"echo 4\" | getline v / 2;"
								+ " e = \"echo 5\" | getline v % 2; f = \"echo 6\" | getline v ^ 3;"
								+ " g = \"echo 7\" | getline + 1; h = \"echo 8\" | getline -1;"
								+ " print a, b, c, d, e, f, g, h, v, $0 }")
				.expectLines("2 0 3 0.5 1 1 2 0 6 8")
				.runAndAssert();
	}

	@Test
	public void operatorPrecedenceFollowsTheGetlineOperand() throws Exception {
		AwkTestSupport.awkTest("cmd | getline var ^ 2 * 3 + 1 \"x\" < 5 groups like any operand")
				.script("BEGIN { r = \"echo hi\" | getline y ^ 2 * 3 + 1 \"x\" < 5; print r, y }")
				.expectLines("1 hi")
				.runAndAssert();
	}

	@Test
	public void anOperandAfterTheGetlineIsConcatenated() throws Exception {
		AwkTestSupport.awkTest("an operand after cmd | getline [var] is concatenated with its result")
				.script(
						"BEGIN { x = \"Z\"; a = \"echo 1\" | getline y x; b = \"echo 2\" | getline \"a\";"
								+ " c = \"echo 3\" | getline 1 2; d = \"echo 4\" | getline v ++z;"
								+ " e = \"echo 5\" | getline !w; print a, b, c, d, e, y, $0, v, z, \"[\" w \"]\" }")
				.expectLines("1Z 1a 112 11 11 1 5 4 1 []")
				.runAndAssert();
	}

	@Test
	public void parenthesizedExpressionAfterGetlineIsNotItsVariable() throws Exception {
		// gawk reads "cmd | getline (x)" as a getline into $0, concatenated with (x)
		AwkTestSupport.awkTest("cmd | getline (x) reads into $0 and concatenates (x)")
				.script("BEGIN { x = \"Z\"; r = \"echo hi\" | getline (x); print r, $0, x }")
				.expectLines("1Z hi Z")
				.runAndAssert();
	}

	@Test
	public void arrayElementAndFieldTargetsCanBeCompared() throws Exception {
		AwkTestSupport.awkTest("cmd | getline a[1] > 0 and cmd | getline $2 > 0 compare the result")
				.script(
						"BEGIN { r = \"echo hi\" | getline a[1] > 0; $0 = \"x y\"; s = \"echo ho\" | getline $2 > 0;"
								+ " print r, a[1], s, $0 }")
				.expectLines("1 hi 1 x ho")
				.runAndAssert();
	}

	@Test
	public void comparisonCanBeAssignedAndCombined() throws Exception {
		AwkTestSupport.awkTest("cmd | getline var > 0 combines with &&, ? : and parentheses")
				.script(
						"BEGIN { x = (\"echo hi\" | getline y > 0); r = \"echo ho\" | getline z > 0 && 1;"
								+ " t = (\"echo hu\" | getline w) < 1; print x, y, r, z, t, w }")
				.expectLines("1 hi 1 ho 0 hu")
				.runAndAssert();
	}

	@Test
	public void commandIsEverythingOnTheLeftThatBindsTighterThanAComparison() throws Exception {
		AwkTestSupport.awkTest("the command of cmd | getline is the whole concatenation on its left")
				.script(
						"BEGIN { \"echo \" \"hi\" | getline; r = 0 < \"echo 5\" | getline v;"
								+ " s = \"echo a\" | getline w == \"echo b\" | getline u; print $0, r, v, s, w, \"[\" u \"]\" }")
				.expectLines("hi 1 5 1 a [b]")
				.runAndAssert();
	}

	@Test
	public void concatenationOnTheLeftOfASecondPipeIsItsCommand() throws Exception {
		// gawk reads this as (("true" | getline x) "...") | getline y: the
		// command of the second getline starts with 0, the result of the first one
		AwkTestSupport.awkTest("a second | getline takes the concatenated result of the first as its command")
				.script(
						"BEGIN { r = \"true\" | getline x \" >/dev/null 2>&1; echo ok\" | getline y; print r, \"[\" x \"]\", y }")
				.posixOnly()
				.expectLines("1 [] ok")
				.runAndAssert();
	}

	@Test
	public void statementAndParenthesizedFormsStillWork() throws Exception {
		AwkTestSupport.awkTest("cmd | getline var as a statement and in parentheses still works")
				.script(
						"BEGIN { cmd = \"echo a; echo b\"; \"echo hi\" | getline line; print line;"
								+ " while ((cmd | getline l) > 0) n++; close(cmd);" + " while (cmd | getline l > 0) n++; print n }")
				.posixOnly()
				.expectLines("hi", "4")
				.runAndAssert();
	}

	@Test
	public void patternCanCompareThePipedGetline() throws Exception {
		AwkTestSupport.awkTest("cmd | getline var > 0 works as a pattern")
				.script("\"echo hi\" | getline y > 0 { print \"pat\", y, $0 }")
				.stdin("rec\n")
				.expectLines("pat hi rec")
				.runAndAssert();
	}

	@Test
	public void printPipeAndRedirectionAreUnchanged() throws Exception {
		AwkTestSupport.awkTest("print | cmd and print > file are output redirections, not a getline")
				.script(
						"BEGIN { print \"x\" | \"cat\"; close(\"cat\"); f = TEMPDIR \"/out.txt\"; print \"y\" > f; close(f);"
								+ " getline z < f; print z; print (\"echo hi\" | getline v > 0), v }")
				.withTempDir()
				.posixOnly()
				.expectLines("x", "y", "1 hi")
				.runAndAssert();
	}
}
