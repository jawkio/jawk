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

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.Timeout;
import io.jawk.frontend.ast.ParserException;

/**
 * Tests for where the file of {@code getline < file} and
 * {@code getline var < file} stops. As in gawk ({@code input_redir: '<'
 * simp_exp}), the file takes the arithmetic operators only: a concatenation, a
 * comparison, a match, {@code in}, {@code &&}, {@code ||} and {@code ?:} that
 * follow it apply to the result of the getline. Every expected result is the
 * one of gawk 5.2.1.
 */
public class GetlineFileOperandTest {

	/**
	 * A getline whose file takes too much reads from a file that does not exist,
	 * returns -1, and loops forever in a {@code while}: fail instead of hanging.
	 */
	@Rule
	public Timeout timeout = Timeout.seconds(60);

	/**
	 * Runs a script that may refer to <code>{{in.txt}}</code> (the lines
	 * {@code l1} and {@code l2}) and <code>{{in.txt.bak}}</code> (the line
	 * {@code bak}), and asserts the lines it prints.
	 */
	private static void assertPrints(String description, String script, String... expectedLines) throws Exception {
		AwkTestSupport.awkTest(description)
				.script(script)
				.file("in.txt", "l1\nl2\n")
				.file("in.txt.bak", "bak\n")
				.expectLines(expectedLines)
				.runAndAssert();
	}

	@Test
	public void whileLoopOnAFileWithoutParenthesesEnds() throws Exception {
		assertPrints(
				"while (getline line < file > 0) reads the file to its end",
				"BEGIN { while (getline line < \"{{in.txt}}\" > 0) { n++; s = s line } print n, s }",
				"2 l1l2");
		assertPrints(
				"while (getline < file > 0) reads the file to its end",
				"BEGIN { f = \"{{in.txt}}\"; while (getline < f > 0) n += NF; print n, $0 }",
				"2 l2");
		assertPrints(
				"for (; getline line < file > 0; ) reads the file to its end",
				"BEGIN { for (; getline y < \"{{in.txt}}\" > 0; ) n++; print n }",
				"2");
		assertPrints(
				"do ... while (getline line < file > 0) reads the file to its end",
				"BEGIN { do n++; while (getline y < \"{{in.txt}}\" > 0); print n }",
				"3");
		assertPrints(
				"A && after the comparison is part of the condition",
				"BEGIN { while (getline y < \"{{in.txt}}\" > 0 && y != \"l2\") n++; print n, y }",
				"1 l2");
	}

	@Test
	public void comparisonAppliesToTheResultOfTheGetline() throws Exception {
		assertPrints("getline var < file > 0", "BEGIN { r = getline y < \"{{in.txt}}\" > 0; print r, y }", "1 l1");
		assertPrints("getline var < file >= 1", "BEGIN { r = getline y < \"{{in.txt}}\" >= 1; print r, y }", "1 l1");
		assertPrints("getline var < file <= 0", "BEGIN { r = getline y < \"{{in.txt}}\" <= 0; print r, y }", "0 l1");
		assertPrints("getline var < file == 1", "BEGIN { r = getline y < \"{{in.txt}}\" == 1; print r, y }", "1 l1");
		assertPrints("getline var < file != 1", "BEGIN { r = getline y < \"{{in.txt}}\" != 1; print r, y }", "0 l1");
		assertPrints("getline < file > 0", "BEGIN { r = getline < \"{{in.txt}}\" > 0; print r, NF, $0 }", "1 1 l1");
		assertPrints(
				"getline $n < file > 0",
				"BEGIN { $0 = \"a b\"; r = getline $2 < \"{{in.txt}}\" > 0; print r, $0 }",
				"1 a l1");
		assertPrints("getline arr[i] < file > 0", "BEGIN { r = getline a[1] < \"{{in.txt}}\" > 0; print r, a[1] }", "1 l1");
		assertPrints(
				"if (getline var < missing < 0)",
				"BEGIN { if (getline y < \"{{in.txt}}.none\" < 0) print \"missing\"; else print \"there\" }",
				"missing");
	}

	@Test
	public void secondLessThanIsAComparison() throws Exception {
		assertPrints(
				"getline var < file < 2 is (getline var < file) < 2",
				"BEGIN { r = getline y < \"{{in.txt}}\" < 2; print r, y }",
				"1 l1");
		assertPrints(
				"1 + getline var < file < 2 is (1 + (getline var < file)) < 2",
				"BEGIN { r = 1 + getline y < \"{{in.txt}}\" < 2; print r, y }",
				"0 l1");
	}

	@Test
	public void matchAndInApplyToTheResultOfTheGetline() throws Exception {
		assertPrints("getline var < file ~ 1", "BEGIN { r = getline y < \"{{in.txt}}\" ~ 1; print r, y }", "1 l1");
		assertPrints(
				"getline var < file ~ /regexp/",
				"BEGIN { r = getline y < \"{{in.txt}}\" ~ /^1$/; print r, y }",
				"1 l1");
		assertPrints("getline var < file !~ 1", "BEGIN { r = getline y < \"{{in.txt}}\" !~ 1; print r, y }", "0 l1");
		assertPrints(
				"getline var < file in array",
				"BEGIN { a[1]; r = getline y < \"{{in.txt}}\" in a; print r, y }",
				"1 l1");
	}

	@Test
	public void logicalAndTernaryOperatorsApplyToTheResultOfTheGetline() throws Exception {
		assertPrints("getline var < file && 1", "BEGIN { r = getline y < \"{{in.txt}}\" && 1; print r, y }", "1 l1");
		assertPrints("getline var < file || 0", "BEGIN { r = getline y < \"{{in.txt}}\" || 0; print r, y }", "1 l1");
		assertPrints(
				"getline var < file ? a : b",
				"BEGIN { r = getline y < \"{{in.txt}}\" ? \"y\" : \"n\"; print r, y }",
				"y l1");
		assertPrints(
				"Two getlines from a file joined by &&",
				"BEGIN { f = \"{{in.txt}}\"; r = getline y < f > 0 && getline z < f > 0; print r, y, z }",
				"1 l1 l2");
		assertPrints(
				"A getline from a file in each part of ?:",
				"BEGIN { f = \"{{in.txt}}\"; r = getline y < f > 0 ? getline z < f \"x\" : 7; print r, y, z }",
				"1x l1 l2");
	}

	@Test
	public void concatenationAppliesToTheResultOfTheGetline() throws Exception {
		assertPrints("getline < file \"x\"", "BEGIN { r = getline < \"{{in.txt}}\" \"x\"; print r, $0 }", "1x l1");
		assertPrints(
				"getline var < file \".bak\" reads from file, not from file.bak",
				"BEGIN { f = \"{{in.txt}}\"; r = getline y < f \".bak\"; print r, y }",
				"1.bak l1");
		assertPrints(
				"getline var < \"in\" x tries to read from in, not from in.txt",
				"BEGIN { f = \"{{in.txt}}\"; sub(/\\.txt$/, \"\", f); x = \".txt\";"
						+ " r = getline y < f x; print r, \"[\" y \"]\" }",
				"-1.txt []");
		assertPrints(
				"A number, a field, a parenthesis and a function call start a concatenation too",
				"BEGIN { f = \"{{in.txt}}\"; $0 = \"F\";" + " print getline a < f 7, getline b < f $1; close(f);"
						+ " print getline c < f (8), getline d < f length(\"ab\") }",
				"17 1F",
				"18 12");
		assertPrints(
				"The comparison after the concatenation compares the concatenation",
				"BEGIN { r = getline y < \"{{in.txt}}\" \"x\" > 0; print r, y }",
				"1 l1");
	}

	@Test
	public void arithmeticOperatorIsPartOfTheFile() throws Exception {
		// As in gawk, and unlike mawk: the file is "name" - 12345678, a number,
		// and no file has that name. mawk reads the file and prints -12345677.
		assertPrints(
				"getline var < file - n reads from the difference",
				"BEGIN { r = getline y < \"{{in.txt}}\" - 12345678; print r, \"[\" y \"]\" }",
				"-1 []");
		assertPrints(
				"getline var < file * n reads from the product",
				"BEGIN { r = getline y < \"{{in.txt}}\" * 12345678 + 0.5; print r, \"[\" y \"]\" }",
				"-1 []");
		assertPrints(
				"The operator after the arithmetic applies to the result of the getline",
				"BEGIN { r = getline y < \"{{in.txt}}\" - 12345678 \"x\"; print r, \"[\" y \"]\" }",
				"-1x []");
	}

	@Test
	public void assignmentAsTheFileNeedsParentheses() throws Exception {
		AwkTestSupport.awkTest("getline var < f = file is a syntax error, as in gawk and mawk")
				.script("BEGIN { r = getline y < f = \"in.txt\"; print r, y }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("getline var < f += 1 is a syntax error, as in gawk and mawk")
				.script("BEGIN { r = getline y < f += 1; print r, y }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		assertPrints(
				"getline var < (f = file) assigns and reads",
				"BEGIN { r = getline y < (f = \"{{in.txt}}\"); print r, y, (f != \"\") }",
				"1 l1 1");
	}

	@Test
	public void parenthesesKeepTheirMeaning() throws Exception {
		assertPrints(
				"The getline in parentheses",
				"BEGIN { while ((getline y < \"{{in.txt}}\") > 0) n++; print n, y }",
				"2 l2");
		assertPrints(
				"The file in parentheses is a concatenation",
				"BEGIN { f = \"{{in.txt}}\"; r = getline y < (f \".bak\"); print r, y }",
				"1 bak");
		assertPrints(
				"The file in parentheses, then a comparison",
				"BEGIN { f = \"{{in.txt}}\"; r = getline y < (f \".bak\") > 0; print r, y }",
				"1 bak");
	}

	@Test
	public void operandsThatAreAFileKeepWorking() throws Exception {
		assertPrints(
				"A variable",
				"BEGIN { f = \"{{in.txt}}\"; r = getline y < f; print r, y; r = getline y < f > 0; print r, y }",
				"1 l1",
				"1 l2");
		assertPrints(
				"An array element",
				"BEGIN { f[1] = \"{{in.txt}}\"; r = getline y < f[1] > 0; print r, y; r = getline y < f[1] \"x\"; print r, y }",
				"1 l1",
				"1x l2");
		assertPrints(
				"A field",
				"BEGIN { FS = \"\\n\"; $0 = \"{{in.txt}}\"; r = getline y < $1 > 0; print r, y; n = 0;"
						+ " r = getline y < $++n \"x\"; print r, y, n }",
				"1 l1",
				"1x l2 1");
		assertPrints(
				"A function call",
				"function fn() { return \"{{in.txt}}\" }"
						+ " BEGIN { r = getline y < fn() > 0; print r, y; r = getline y < substr(fn(), 1) \"x\"; print r, y }",
				"1 l1",
				"1x l2");
	}

	@Test
	public void operatorBeforeTheGetlineTakesItsResult() throws Exception {
		assertPrints("1 + getline", "BEGIN { r = 1 + getline y < \"{{in.txt}}\" > 0; print r, y }", "1 l1");
		assertPrints("2 * getline", "BEGIN { r = 2 * getline y < \"{{in.txt}}\" \"x\"; print r, y }", "2x l1");
		assertPrints("-getline", "BEGIN { r = -getline y < \"{{in.txt}}\" \"x\"; print r, y }", "-1x l1");
		assertPrints("!getline", "BEGIN { r = !getline y < \"{{in.txt}}\" > 0; print r, y }", "0 l1");
		assertPrints(
				"A comparison whose right operand is the getline",
				"BEGIN { f = \"{{in.txt}}\"; while (0 < getline y < f) n++; print n }",
				"2");
	}

	@Test
	public void printAndPrintfKeepTheirOutputRedirection() throws Exception {
		assertPrints(
				"print getline var < file \"x\"",
				"BEGIN { print getline y < \"{{in.txt}}\" \"x\"; print y }",
				"1x",
				"l1");
		assertPrints(
				"print getline var < file > output",
				"BEGIN { print getline y < \"{{in.txt}}\" > \"/dev/stdout\"; print y }",
				"1",
				"l1");
		assertPrints("print getline var < file < 2", "BEGIN { print getline y < \"{{in.txt}}\" < 2; print y }", "1", "l1");
		assertPrints(
				"print getline var < file, expr",
				"BEGIN { print getline y < \"{{in.txt}}\" == 1, \"z\"; print y }",
				"1 z",
				"l1");
		assertPrints(
				"print (getline var < file > 0)",
				"BEGIN { print (getline y < \"{{in.txt}}\" > 0); print y }",
				"1",
				"l1");
		assertPrints(
				"printf format, getline var < file \"x\" > output",
				"BEGIN { printf \"%s\\n\", getline y < \"{{in.txt}}\" \"x\" > \"/dev/stdout\"; print y }",
				"1x",
				"l1");
		assertPrints(
				"printf(format, getline var < file > 0, var)",
				"BEGIN { printf(\"%s %s\\n\", getline y < \"{{in.txt}}\" > 0, y) }",
				"1 l1");
	}

	@Test
	public void otherContextsPickUpTheOperator() throws Exception {
		assertPrints(
				"A function argument",
				"function f(a, b) { return a \":\" b }"
						+ " BEGIN { p = \"{{in.txt}}\"; print f(getline y < p > 0, getline z < p \"q\"), y, z }",
				"1:1q l1 l2");
		assertPrints(
				"An array subscript",
				"BEGIN { a[getline y < \"{{in.txt}}\" \"k\"] = 5; for (k in a) print k, a[k], y }",
				"1k 5 l1");
		assertPrints(
				"The first clause of for",
				"BEGIN { for (getline y < \"{{in.txt}}\" > 0; n < 1; n++) ; print n, y }",
				"1 l1");
		AwkTestSupport.awkTest("A pattern")
				.script("getline y < \"{{in.txt}}\" > 0 { print \"pattern\", y, $0 }")
				.file("in.txt", "l1\nl2\n")
				.stdin("record\n")
				.expectLines("pattern l1 record")
				.runAndAssert();
		AwkTestSupport.awkTest("A range pattern")
				.script("getline y < \"{{in.txt}}\" > 0, 0 { print \"range\", y, $0; exit }")
				.file("in.txt", "l1\nl2\n")
				.stdin("record\n")
				.expectLines("range l1 record")
				.runAndAssert();
	}
}
