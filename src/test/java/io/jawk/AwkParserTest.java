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

import static org.junit.Assert.*;

import java.io.IOException;
import java.io.InputStream;
import org.junit.Test;
import io.jawk.frontend.ast.LexerException;
import io.jawk.frontend.ast.ParserException;
import io.jawk.jrt.AwkRuntimeException;
import io.jawk.util.AwkSettings;

public class AwkParserTest {

	private static final Awk AWK = new Awk();

	private static InputStream scriptResource(String resource) throws IOException {
		InputStream stream = AwkParserTest.class.getResourceAsStream(resource);
		if (stream == null) {
			throw new IOException("Resource not found: " + resource);
		}
		return stream;
	}

	@Test
	public void testStringParsing() throws Exception {
		assertEquals("'\\\\' must become \\", "\\", AWK.eval("\"\\\\\" "));
		assertEquals("'\\a' must become BEL", "\u0007", AWK.eval("\"\\a\" "));
		assertEquals("'\\b' must become BS", "\u0008", AWK.eval("\"\\b\" "));
		assertEquals("'\\f' must become FF", "\014", AWK.eval("\"\\f\" "));
		assertEquals("'\\n' must become LF", "\n", AWK.eval("\"\\n\" "));
		assertEquals("'\\r' must become CR", "\r", AWK.eval("\"\\r\" "));
		assertEquals("'\\t' must become TAB", "\t", AWK.eval("\"\\t\" "));
		assertEquals("'\\v' must become VT", "\u000B", AWK.eval("\"\\v\" "));
		assertEquals("'\\33' must become ESC", "\u001B", AWK.eval("\"\\33\" "));
		assertEquals("'\\1!' must become {0x01, 0x21}", "\u0001!", AWK.eval("\"\\1!\" "));
		assertEquals("'\\19' must become {0x01, 0x39}", "\u00019", AWK.eval("\"\\19\" "));
		assertEquals("'\\38' must become {0x03, 0x38}", "\u00038", AWK.eval("\"\\38\" "));
		assertEquals("'\\132' must become Z", "Z", AWK.eval("\"\\132\" "));
		assertEquals("'\\1320' must become Z0", "Z0", AWK.eval("\"\\1320\" "));
		assertEquals("'\\\"' must become \"", "\"", AWK.eval("\"\\\"\" "));
		assertEquals("'\\x1B' must become ESC", "\u001B", AWK.eval("\"\\x1B\" "));
		assertEquals("'\\x1b' must become ESC", "\u001B", AWK.eval("\"\\x1b\" "));
		assertEquals("'\\x1!' must become {0x01, 0x21}", "\u0001!", AWK.eval("\"\\x1!\" "));
		assertEquals("'\\x1G' must become {0x01, 0x47}", "\u0001G", AWK.eval("\"\\x1G\" "));
		assertEquals("'\\x21A' must become !A", "!A", AWK.eval("\"\\x21A\" "));
		assertEquals("'\\x!' must become x!", "x!", AWK.eval("\"\\x!\" "));
		AwkTestSupport.awkTest("Unfinished string by EOF must throw")
				.script("BEGIN { printf \"unfinished")
				.expectThrow(LexerException.class)
				.runAndAssert();
		assertThrows("Unfinished string by EOL must throw", LexerException.class, () -> AWK.eval("\"unfinished\n\""));
		AwkTestSupport.awkTest("Interrupted octal number in string by EOF must throw")
				.script("BEGIN { printf \"unfinished\\0")
				.expectThrow(LexerException.class)
				.runAndAssert();
		assertThrows(
				"Interrupted octal number in string by EOL must throw",
				LexerException.class,
				() -> AWK.eval("\"unfinished\\0\n\""));
		AwkTestSupport.awkTest("Interrupted hex number in string by EOF must throw")
				.script("BEGIN { printf \"unfinished\\xF")
				.expectThrow(LexerException.class)
				.runAndAssert();
		assertThrows(
				"Interrupted hex number in string by EOL must throw",
				LexerException.class,
				() -> AWK.eval("\"unfinished\\xf\n\""));
	}

	@Test
	public void testMultiLineStatement() throws Exception {
		AwkTestSupport.awkTest("|| must allow eol")
				.script("BEGIN { if (0 || \n    1) { printf \"success\" } }")
				.expect("success")
				.runAndAssert();
		AwkTestSupport.awkTest("&& must allow eol")
				.script("BEGIN { if (1 && \n    1) { printf \"success\" } }")
				.expect("success")
				.runAndAssert();
		assertEquals("? must allow eol", "success", AWK.eval("1 ?\n\"success\" : \"failed\" "));
		assertEquals(": must allow eol", "success", AWK.eval("1 ? \"success\" :\n\"failed\" "));
		AwkTestSupport.awkTest(", must allow eol")
				.script("BEGIN { printf(\"%s\", \n\"success\") }")
				.expect("success")
				.runAndAssert();
		AwkTestSupport.awkTest("do must allow eol")
				.script("BEGIN { do\n printf \"success\"; while (0) }")
				.expect("success")
				.runAndAssert();
		AwkTestSupport.awkTest("else must allow eol")
				.script("BEGIN { if (0) { printf \"failure\" } else \n printf \"success\" }")
				.expect("success")
				.runAndAssert();
	}

	@Test
	public void testBackslashAtTheEndOfALineContinuesIt() throws Exception {
		AwkTestSupport.awkTest("A backslash followed by a newline continues the line")
				.script("BEGIN { x = 1 \\\n + 2; print x }")
				.expectLines("3")
				.runAndAssert();
		AwkTestSupport.awkTest("A backslash followed by a carriage return and a newline continues the line")
				.script("BEGIN { x = 1 \\\r\n + 2; print x }\r\n")
				.expectLines("3")
				.runAndAssert();
		AwkTestSupport.awkTest("A backslash continues the line only once: the next empty line ends the statement")
				.script("BEGIN { x = 1 \\\n\n + 2; print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A backslash at the end of the source ends its last line")
				.script("BEGIN { print 1 } \\")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A backslash in a comment is part of the comment")
				.script("BEGIN { print 1 } # a \\ b\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A backslash at the end of a comment does not continue the line")
				.script("BEGIN { x = 1 # a \\\n + 2; print x }")
				.expectLines("1")
				.runAndAssert();
	}

	@Test
	public void testBackslashAtTheEndOfALineContinuesAString() throws Exception {
		AwkTestSupport.awkTest("A backslash at the end of a line continues a string without the newline")
				.script("BEGIN { print \"a\\\nb\" }")
				.expectLines("ab")
				.runAndAssert();
		AwkTestSupport.awkTest("A string continued with a carriage return before the newline drops both")
				.script("BEGIN { print \"a\\\r\nb\" }\r\n")
				.expectLines("ab")
				.runAndAssert();
		AwkTestSupport.awkTest("A string can be continued over several lines")
				.script("BEGIN { s = \"a\\\n\\\nb\\\nc\"; print s, length(s) }")
				.expectLines("abc 3")
				.runAndAssert();
		AwkTestSupport.awkTest("An escaped backslash before the end of a line does not continue the string")
				.script("BEGIN { print \"a\\\\\nb\" }")
				.expectThrow(LexerException.class)
				.runAndAssert();
		AwkTestSupport.TestResult result = AwkTestSupport.awkTest("A continued string still counts its lines")
				.script("BEGIN {\n  x = \"a\\\nb\"\n  y = = 3\n}\n")
				.expectThrow(ParserException.class)
				.run();
		result.assertExpected();
		String message = result.thrownException().getMessage();
		assertTrue(message, message.endsWith(":4)"));

		result = AwkTestSupport.awkTest("A syntax error on a continued string reports the line where it ends")
				.script("BEGIN {\n  delete \"a\\\nb\"\n}\n")
				.expectThrow(ParserException.class)
				.run();
		result.assertExpected();
		message = result.thrownException().getMessage();
		assertTrue(message, message.endsWith(":3)"));

		AwkSettings strictNumbers = new AwkSettings();
		strictNumbers.setStrictNumbers(true);
		result = AwkTestSupport.awkTest("A runtime error after a continued string reports the line where it ends")
				.withAwk(new Awk(strictNumbers))
				.script("BEGIN {\n  print +\"x\\\ny\"\n}\n")
				.expectThrow(AwkRuntimeException.class)
				.run();
		result.assertExpected();
		assertEquals(3, ((AwkRuntimeException) result.thrownException()).getLineNumber());
	}

	@Test
	public void testBackslashNotAtTheEndOfALineIsRefused() throws Exception {
		String[] scripts = {
				"BEGIN { x = 5; print \\x }",
				"BEGIN { x = 1 \\ + 2; print x }",
				"BEGIN { x = 1 \\+ 2; print x }",
				"BEGIN { print 1 \\ 2 }",
				"BEGIN { x = 1 \\\\ 2; print x }",
				"BEGIN { print \"a\" \\n \"b\" }",
				"BEGIN { i = 1; x = (i)\\n++i; print x, i }",
				"BEGIN { print \\ }",
				"BEGIN { print 1; \\ print 2 }",
				"BEGIN { print length\\(\"abc\") }",
				"\\ BEGIN { print \"hi\" }",
				"BEGIN { a\\b = 3 }",
				// gawk refuses spaces between the backslash and the end of the
				// line, where mawk continues the line
				"BEGIN { x = 1 \\ \n + 2; print x }",
				"BEGIN { x = 1 \\\t\n + 2; print x }",
				"BEGIN { x = 1 \\ \r\n + 2; print x }" };
		for (String script : scripts) {
			AwkTestSupport.awkTest("A backslash that does not end the line is refused: " + script)
					.script(script)
					.expectThrow(LexerException.class)
					.runAndAssert();
		}
	}

	@Test
	public void testBackslashAfterAnInclude() throws Exception {
		AwkTestSupport.cliTest("A backslash at the end of an @include line continues it")
				.file("main.awk", "@include \"lib.awk\" \\\n# comment\nBEGIN { print 2 }\n")
				.file("lib.awk", "BEGIN { print 1 }\n")
				.argument("-f", "{{main.awk}}")
				.expectLines("1", "2")
				.runAndAssert();
		AwkTestSupport.cliTest("A backslash that does not end an @include line is refused")
				.file("main.awk", "@include \"lib.awk\" \\x\nBEGIN { print 2 }\n")
				.file("lib.awk", "BEGIN { print 1 }\n")
				.argument("-f", "{{main.awk}}")
				.expectThrow(LexerException.class)
				.runAndAssert();
	}

	@Test
	public void testLineNumbersAroundABackslash() throws Exception {
		AwkTestSupport.TestResult result = AwkTestSupport.awkTest("A misplaced backslash reports its own line")
				.script("BEGIN {\n  x = 1 \\ + 2\n}\n")
				.expectThrow(LexerException.class)
				.run();
		result.assertExpected();
		String message = result.thrownException().getMessage();
		assertTrue(message, message.contains("backslash not last character on line"));
		assertTrue(message, message.endsWith(":2)"));

		result = AwkTestSupport.awkTest("A continued line still counts as a line of the source")
				.script("BEGIN {\n  x = 1 \\\n    + 2\n  y = = 3\n}\n")
				.expectThrow(ParserException.class)
				.run();
		result.assertExpected();
		message = result.thrownException().getMessage();
		assertTrue(message, message.endsWith(":4)"));
	}

	@Test
	public void testUnaryPlus() throws Exception {
		assertEquals("+a must convert a to number", 0L, AWK.eval("+a "));
	}

	@Test
	public void testTernaryExpression() throws Exception {
		AwkTestSupport.awkTest("Ternary expression must allow string concatenations")
				.script("BEGIN { printf( a \"1\" b ? \"suc\" \"cess\" : \"failure\" ) }")
				.expect("success")
				.runAndAssert();
	}

	@Test
	public void testNestedTernaryExpression() throws Exception {
		assertEquals("Nested ternary must parse correctly", 2L, AWK.eval("1 ? 2 : 3 ? 4 : 5 "));
	}

	@Test
	public void testTernaryAfterPrintParentheses() throws Exception {
		AwkTestSupport.awkTest("Ternary after print parentheses must parse")
				.script("BEGIN { print (1>2) ? 10 : 20 }")
				.expectLines("20")
				.runAndAssert();
	}

	@Test
	public void testPrintParenthesizedExpressionList() throws Exception {
		AwkTestSupport.awkTest("A parenthesized print argument followed by a comma continues the list")
				.script("BEGIN { i = \"\"; print (i==0), (i==\"\") }")
				.expectLines("0 1")
				.runAndAssert();
		AwkTestSupport.awkTest("Uninitialized variables compare equal to both 0 and the null string")
				.script("BEGIN { print (i==0), (i==\"\") }")
				.expectLines("1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("Several parenthesized print arguments must parse")
				.script("BEGIN { print (1), (2), (3) }")
				.expectLines("1 2 3")
				.runAndAssert();
		AwkTestSupport.awkTest("A concatenated parenthesized print argument can continue the list")
				.script("BEGIN { print (1) (2), 3 }")
				.expectLines("12 3")
				.runAndAssert();
		AwkTestSupport.awkTest("A newline may follow the comma after a parenthesized print argument")
				.script("BEGIN { print (1),\n2 }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("printf also continues the list after a parenthesized first argument")
				.script("BEGIN { printf (\"%s-%s\\n\"), \"a\", \"b\" }")
				.expect("a-b\n")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized group of several expressions cannot continue the list")
				.script("BEGIN { print (1,2), 3 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Extra parentheses around a comma group cannot continue the list either")
				.script("BEGIN { print ((1,2)), 3 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A comma group consumed by 'in' can continue the list")
				.script("BEGIN { a[1,2]=5; print ((1,2) in a), \"x\" }")
				.expectLines("1 x")
				.runAndAssert();
		AwkTestSupport.awkTest("A comma group wrapped by an operator cannot continue the list")
				.script("BEGIN { print ((1,2)+0), 3 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A comma group wrapped by a concatenation cannot continue the list")
				.script("BEGIN { print ((1,2) \"\"), 3 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void testCommaGroupOnlyValidBeforeIn() throws Exception {
		AwkTestSupport.awkTest("A comma group cannot be assigned")
				.script("BEGIN { x = (1,2) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A comma group cannot be a function argument")
				.script("function f(x) { return x }\nBEGIN { print f((1,2)) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A doubly parenthesized comma group cannot precede 'in'")
				.script("BEGIN { a[1,2]=5; print (((1,2)) in a) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A comma group before 'in' works in a condition")
				.script("BEGIN { a[1,2]=5; if ((1,2) in a) print \"yes\" }")
				.expectLines("yes")
				.runAndAssert();
		AwkTestSupport.awkTest("A comma group cannot be an assignment right-hand side")
				.script("BEGIN { x = (y = 1, 2); print x, y }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the first element of a comma group before 'in'")
				.script("BEGIN { a[1,2]=5; if ((y=1,2) in a) print \"yes\", y }")
				.expectLines("yes 1")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be a later element of a comma group before 'in'")
				.script("BEGIN { a[1,2]=5; if ((1, y=2) in a) print \"yes\", y }")
				.expectLines("yes 2")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized 'in' membership test is a valid expression")
				.script("BEGIN { a[1,2]=1; x = ((1,2) in a); print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A doubly parenthesized 'in' membership test can be printed")
				.script("BEGIN { a[1,2]=1; print (((1,2) in a)) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A nested comma group is rejected")
				.script("BEGIN { a[1,2,3]=5; if ((1, (2,3)) in a) print \"yes\" }")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void testPrintMembershipAfterParenthesizedGroup() throws Exception {
		AwkTestSupport.awkTest("A parenthesized print group followed by 'in' is a membership key")
				.script("BEGIN { a[1,2]=9; print (1,2) in a }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A three-element group followed by 'in' is a membership key")
				.script("BEGIN { a[1,2,3]=9; print (1,2,3) in a }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A membership test after a group can continue the output list")
				.script("BEGIN { a[1,2]=9; print (1,2) in a, \"x\" }")
				.expectLines("1 x")
				.runAndAssert();
		AwkTestSupport.awkTest("A single parenthesized expression followed by 'in' is a membership key")
				.script("BEGIN { a[1]=9; print (1) in a }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("printf also accepts a membership test after a parenthesized group")
				.script("BEGIN { a[1,2]=9; printf (1,2) in a }")
				.expect("1")
				.runAndAssert();
	}

	@Test
	public void testPowAfterPrintParentheses() throws Exception {
		AwkTestSupport.awkTest("A parenthesized print argument can be the base of a power")
				.script("BEGIN { print (2) ^ 3 }")
				.expectLines("8")
				.runAndAssert();
		AwkTestSupport.awkTest("No space is needed around the parenthesized base of a power")
				.script("BEGIN { print(2)^3 }")
				.expectLines("8")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after print parentheses is right associative")
				.script("BEGIN { print (2) ^ 3 ^ 2 }")
				.expectLines("512")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after print parentheses binds tighter than a multiplication")
				.script("BEGIN { print (2) ^ 3 * 2 }")
				.expectLines("16")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after print parentheses binds tighter than an addition")
				.script("BEGIN { print (2) ^ 3 + 1 }")
				.expectLines("9")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after print parentheses can be concatenated")
				.script("BEGIN { print (2) ^ 3 \"a\" }")
				.expectLines("8a")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after print parentheses can be compared")
				.script("BEGIN { print (2) ^ 3 == 8 }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after print parentheses can be the condition of a ternary")
				.script("BEGIN { print (2) ^ 3 ? \"y\" : \"n\" }")
				.expectLines("y")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after print parentheses can continue the output list")
				.script("BEGIN { print (2) ^ 3, \"x\" }")
				.expectLines("8 x")
				.runAndAssert();
		AwkTestSupport.awkTest("Each parenthesized print argument can be the base of a power")
				.script("BEGIN { print (2) ^ 3 ^ 2, (2) ^ 2 }")
				.expectLines("512 4")
				.runAndAssert();
		AwkTestSupport.awkTest("The exponent after print parentheses can be parenthesized too")
				.script("BEGIN { print (2) ^ (3) ^ 2 }")
				.expectLines("512")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after print parentheses can be redirected")
				.script("BEGIN { print (2) ^ 3 > \"/dev/stdout\" }")
				.expectLines("8")
				.runAndAssert();
		AwkTestSupport.awkTest("** is a power after print parentheses too")
				.script("BEGIN { print (2) ** 3 ** 2 }")
				.expectLines("512")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized field can be the base of a power")
				.script("{ print ($1) ^ 2 }")
				.stdin("3 4\n")
				.expectLines("9")
				.runAndAssert();
		AwkTestSupport.awkTest("A unary minus before print parentheses applies to the power")
				.script("BEGIN { print -(2) ^ 2 }")
				.expectLines("-4")
				.runAndAssert();
		AwkTestSupport.awkTest("A concatenated parenthesized operand can be the base of a power")
				.script("BEGIN { print (2) (3) ^ 2 }")
				.expectLines("29")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized group of several expressions cannot be the base of a power")
				.script("BEGIN { print (1, 2) ^ 3 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A power cannot start on the line after print parentheses")
				.script("BEGIN { print (2)\n^ 3 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void testInResultIsTheLeftOperandOfWhatFollows() throws Exception {
		AwkTestSupport.awkTest("The result of 'in' can be compared with ==")
				.script("BEGIN { arr[\"a\"]; print (\"a\" in arr == 1) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The result of 'in' can be compared with <")
				.script("BEGIN { arr[\"a\"]; print (\"a\" in arr < 2) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The result of 'in' can be matched")
				.script("BEGIN { arr[\"a\"]; x = \"a\" in arr ~ /1/; print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The result of 'in' can be matched with !~")
				.script("BEGIN { arr[\"a\"]; x = \"b\" in arr !~ /1/; print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The result of 'in' can be the key of another 'in'")
				.script("BEGIN { arr[\"a\"]; other[1]; x = \"a\" in arr in other; print x, \"b\" in arr in other }")
				.expectLines("1 0")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison of the result of 'in' can be the key of another 'in'")
				.script("BEGIN { arr[1]; x = 1 in arr < 2 in arr; print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("Comparisons of the result of 'in' combine with && and ||")
				.script("BEGIN { arr[1]; print (1 in arr == 1 && 2 in arr == 0), (1 in arr == 0 || 2 in arr == 1) }")
				.expectLines("1 0")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison of the result of 'in' can be the condition of ?:")
				.script("BEGIN { arr[1]; x = 1 in arr == 0 ? \"yes\" : \"no\"; print x }")
				.expectLines("no")
				.runAndAssert();
		AwkTestSupport.awkTest("print takes a comparison of the result of 'in' without parentheses")
				.script("BEGIN { arr[1]; print 1 in arr == 1, 2 in arr != 0 }")
				.expectLines("1 0")
				.runAndAssert();
		AwkTestSupport.awkTest("if and while take a comparison of the result of 'in'")
				.script(
						"BEGIN { arr[1]; if (1 in arr == 1) print \"yes\"; while (i++ in arr == 0) print \"loop\"; print \"done\" }")
				.expectLines("yes", "loop", "done")
				.runAndAssert();
		AwkTestSupport.awkTest("A pattern can compare the result of 'in'")
				.script("BEGIN { arr[\"a\"] } $1 in arr == 0 { print \"not in:\", $1 }")
				.stdin("a\nb\n")
				.expectLines("not in: b")
				.runAndAssert();
		AwkTestSupport.awkTest("The array of 'in' can be a parameter")
				.script("function f(a) { return 1 in a == 1 } BEGIN { arr[1]; print f(arr) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The array of 'in' can be a subarray")
				.script("BEGIN { arr[1][2]; print (2 in arr[1] == 1), (3 in arr[1] == 1) }")
				.expectLines("1 0")
				.runAndAssert();
		AwkTestSupport.awkTest("for (key in array) is not affected")
				.script(
						"BEGIN { arr[\"a\"]; for (k in arr) print k, k in arr == 1; for (i = 0; i in arr == 0 && i < 2; i++) print i }")
				.expectLines("a 1", "0", "1")
				.runAndAssert();
	}

	@Test
	public void testInTakesWhatBindsTighterAsItsKey() throws Exception {
		AwkTestSupport.awkTest("An arithmetic expression is the key of 'in'")
				.script("BEGIN { arr[\"a\"]; arr[3]; x = 1 + \"a\" in arr; y = 1 + 2 in arr; print x, y }")
				.expectLines("0 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A concatenation is the key of 'in'")
				.script("BEGIN { arr[\"a1\"]; x = \"a\" 1 in arr; print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison is the key of 'in'")
				.script("BEGIN { arr[0]; x = 1 == 2 in arr; print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A match is the key of 'in'")
				.script("BEGIN { arr[1]; x = \"a\" ~ \"a\" in arr; print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A negation is the key of 'in'")
				.script("BEGIN { arr[0]; x = !1 in arr; print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("&& takes the result of 'in' as its right operand")
				.script("BEGIN { arr[1]; x = 1 && 2 in arr; print x }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison is the key of 'in', whose result is compared in turn")
				.script("BEGIN { arr[1]; x = 2 < 1 in arr == 1; print x }")
				.expectLines("0")
				.runAndAssert();
	}

	@Test
	public void testMultiDimensionalInIsAnOperandAsAWhole() throws Exception {
		AwkTestSupport.awkTest("A multiplication takes (i, j) in array as its right operand")
				.script("BEGIN { arr[1,2]; print (2 * (1, 2) in arr) }")
				.expectLines("2")
				.runAndAssert();
		AwkTestSupport.awkTest("A unary minus applies to (i, j) in array")
				.script("BEGIN { arr[1,2]; x = -(1, 2) in arr; print x }")
				.expectLines("-1")
				.runAndAssert();
		AwkTestSupport.awkTest("A negation applies to (i, j) in array")
				.script("BEGIN { arr[1,2]; x = !(1, 2) in arr; print x }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("(i, j) in array can be concatenated")
				.script("BEGIN { arr[1,2]; x = 5 (1, 2) in arr; y = (1, 2) in arr 3; print x, y }")
				.expectLines("51 13")
				.runAndAssert();
		AwkTestSupport.awkTest("(i, j) in array can be the left operand of an arithmetic operator")
				.script("BEGIN { arr[1,2]; x = (1, 2) in arr * 3; y = 2 * (1, 2) in arr + 1; print x, y }")
				.expectLines("3 3")
				.runAndAssert();
		AwkTestSupport.awkTest("(i, j) in array can be compared")
				.script("BEGIN { arr[1,2]; x = (1, 2) in arr == 1; y = 1 == (1, 2) in arr; print x, y }")
				.expectLines("1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("(i, j) in array can be the key of another 'in'")
				.script("BEGIN { arr[1,2]; other[1]; x = (1, 2) in arr in other; print x }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("(i, j) in array can be a function argument")
				.script(
						"function f(a, k) { return (k, 2) in a * 2 } BEGIN { arr[1,2]; print f(arr, 1), length((1, 2) in arr) }")
				.expectLines("2 1")
				.runAndAssert();
		AwkTestSupport.awkTest("print takes an expression that starts with (i, j) in array")
				.script("BEGIN { arr[1,2]; print (1,2) in arr * 3; print (1,2) in arr == 1, \"x\"; print (1,2) in arr 3 }")
				.expectLines("3", "1 x", "13")
				.runAndAssert();
		AwkTestSupport.awkTest("print takes (i, j) in array raised to a power")
				.script(
						"BEGIN { arr[1,2]; print (1,2) in arr ^ 2; print (1,2) in arr ^ 2 * 3, (1,3) in arr ^ 0; printf (1,2) in arr ** 2 }")
				.expectLines("1", "3 1", "1")
				.runAndAssert();
		AwkTestSupport.awkTest("print takes an expression that holds (i, j) in array")
				.script("BEGIN { arr[1,2]; print 2 * (1,2) in arr, (1,3) in arr }")
				.expectLines("2 0")
				.runAndAssert();
	}

	@Test
	public void testRightOperandOfInIsOnlyAnArray() throws Exception {
		AwkTestSupport.awkTest("The array of 'in' cannot be in parentheses")
				.script("BEGIN { arr[1]; x = 1 in (arr) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The array of 'in' cannot be a number")
				.script("BEGIN { x = 1 in 5 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The array of 'in' cannot be a function call")
				.script("function f() { } BEGIN { x = 1 in f() }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The result of 'in' cannot be the operand of + without parentheses")
				.script("BEGIN { arr[\"a\"]; x = \"a\" in arr + 5 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The result of 'in' cannot be concatenated without parentheses")
				.script("BEGIN { arr[\"a\"]; x = \"a\" in arr 5 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The result of 'in' cannot be piped to getline without parentheses")
				.script("BEGIN { arr[\"a\"]; x = \"a\" in arr | getline }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("$ cannot take a comma group, even before 'in'")
				.script("BEGIN { arr[1,2]; x = $(1, 2) in arr }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("(i, j) in array cannot be incremented")
				.script("BEGIN { arr[1,2]; x = ++(1, 2) in arr }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("for (key in array) cannot be continued with a comparison")
				.script("BEGIN { arr[1]; for (k in arr == 1) print k }")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void testPowAfterPrintfParentheses() throws Exception {
		AwkTestSupport.awkTest("A parenthesized printf format can be the base of a power")
				.script("BEGIN { printf (2) ^ 3 }")
				.expect("8")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after printf parentheses is right associative")
				.script("BEGIN { printf (2) ^ 3 ^ 2 }")
				.expect("512")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after printf parentheses binds tighter than a multiplication")
				.script("BEGIN { printf (2) ^ 3 * 2 }")
				.expect("16")
				.runAndAssert();
		AwkTestSupport.awkTest("A power after printf parentheses is the format, followed by its arguments")
				.script("BEGIN { printf (2) ^ 3, \"x\" }")
				.expect("8")
				.runAndAssert();
		AwkTestSupport.awkTest("A unary minus before printf parentheses applies to the power")
				.script("BEGIN { printf -(2) ^ 2 }")
				.expect("-4")
				.runAndAssert();
	}

	@Test
	public void testInIsAnOperatorInTheFirstClauseOfFor() throws Exception {
		AwkTestSupport.awkTest("The first clause of for can be a membership test")
				.script("BEGIN { arr[1]; for (1 in arr; k < 3; k++) print k }")
				.expectLines("", "1", "2")
				.runAndAssert();
		AwkTestSupport.awkTest("The first clause of for can assign a membership test")
				.script("BEGIN { arr[1]; for (x = 1 in arr; k < 3; k++) print k, x }")
				.expectLines(" 1", "1 1", "2 1")
				.runAndAssert();
		AwkTestSupport.awkTest("The first clause of for can be a membership test in parentheses")
				.script("BEGIN { arr[1]; for ((1 in arr); k < 3; k++) print k }")
				.expectLines("", "1", "2")
				.runAndAssert();
		AwkTestSupport.awkTest("The first clause of for can be (i, j) in array")
				.script("BEGIN { arr[1,2]; for ((1,2) in arr; k < 3; k++) print k }")
				.expectLines("", "1", "2")
				.runAndAssert();
		AwkTestSupport.awkTest("The first clause of for can assign (i, j) in array")
				.script("BEGIN { arr[1,2]; for (x = (1,2) in arr; k < 2; k++) print k, x }")
				.expectLines(" 1", "1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A name in parentheses followed by 'in' is a membership test")
				.script("BEGIN { arr[1]; for ((k) in arr; i < 2; i++) print i }")
				.expectLines("", "1")
				.runAndAssert();
		AwkTestSupport.awkTest("A name followed by an operator starts an expression, whose value is the key of 'in'")
				.script(
						"BEGIN { arr[1]; for (k + 1 in arr; i < 2; i++) print i; for (k++ in arr; j < 2; j++) print j, k;"
								+ " for (s[1] in arr; n < 1; n++) print length(s) }")
				.expectLines("", "1", " 1", "1 1", "1")
				.runAndAssert();
		AwkTestSupport.awkTest("The name that starts the first clause can be assigned a membership test")
				.script(
						"BEGIN { arr[1]; for (k = 1 in arr; i < 2; i++) print i, k; for (x = k in arr; j < 1; j++) print x;"
								+ " for (y = z = 2 in arr; n < 1; n++) print y, z }")
				.expectLines(" 1", "1 1", "1", "0 0")
				.runAndAssert();
		AwkTestSupport.awkTest("'in' keeps its precedence in the first clause of for")
				.script(
						"BEGIN { arr[1]; for (x = 1 in arr == 1; i < 1; i++) print x; for (y = 1 in arr in arr; j < 1; j++) print y;"
								+ " for (z = 2 in arr ? \"yes\" : \"no\"; n < 1; n++) print z }")
				.expectLines("1", "1", "no")
				.runAndAssert();
		AwkTestSupport.awkTest("'in' is an operator in a function argument, a subscript and a ternary of the first clause")
				.script(
						"BEGIN { arr[1]; k = 1; for (n = length(1 in arr); i < 1; i++) print n;"
								+ " for (s[1 in arr] = 5; j < 1; j++) print s[1]; for (y = k ? 1 in arr : 2; m < 1; m++) print y }")
				.expectLines("1", "5", "1")
				.runAndAssert();
		AwkTestSupport.awkTest("The first clause of for in a function can assign a membership test to a local")
				.script("function f(a,    k, i) { for (k = 1 in a; i < 1; i++) print k } BEGIN { arr[1]; f(arr) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The other clauses of for still take 'in'")
				.script("BEGIN { arr[1]; for (i = 0; i in arr == 0 && i < 2; i += 1 in arr) print i }")
				.expectLines("0")
				.runAndAssert();
	}

	@Test
	public void testNoPostIncrementAfterPrintParentheses() throws Exception {
		AwkTestSupport.awkTest("A parenthesized print argument cannot be post-incremented")
				.script("BEGIN { i = 1; print (i)++ }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized print argument cannot be post-decremented")
				.script("BEGIN { i = 1; print (i)-- }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized printf format cannot be post-incremented")
				.script("BEGIN { i = 1; printf (i)++ }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("++ after print parentheses is the pre-increment of the next operand")
				.script("BEGIN { i = 1; j = 5; print (i)++ j; print i, j }")
				.expectLines("16", "1 6")
				.runAndAssert();
		AwkTestSupport.awkTest("-- after print parentheses is the pre-decrement of the next operand")
				.script("BEGIN { i = 1; j = 5; print (i) --j; print i, j }")
				.expectLines("14", "1 4")
				.runAndAssert();
	}

	@Test
	public void testForInStartsWithANameFollowedByIn() throws Exception {
		AwkTestSupport.awkTest("for (key in array) iterates over the keys")
				.script("BEGIN { arr[\"a\"]; for (k in arr) print k }")
				.expectLines("a")
				.runAndAssert();
		AwkTestSupport.awkTest("for (key in array[sub]) iterates over the keys of a subarray")
				.script("BEGIN { arr[1][\"a\"]; for (k in arr[1]) print k }")
				.expectLines("a")
				.runAndAssert();
		AwkTestSupport.awkTest("The key of for-in can be a local, and the array a parameter")
				.script("function f(a,    k) { for (k in a) print k; return k } BEGIN { arr[\"a\"]; print f(arr) }")
				.expectLines("a", "a")
				.runAndAssert();
		AwkTestSupport.awkTest("for-in can be continued on the next line with a backslash")
				.script("BEGIN { arr[\"a\"]; for (k \\\n in \\\n arr) print k }")
				.expectLines("a")
				.runAndAssert();
		AwkTestSupport.awkTest("for-in can be nested in the two forms of for")
				.script(
						"BEGIN { arr[1]; for (k in arr) for (j = k in arr; j < 3; j++) print k, j;"
								+ " for (i = 0; i < 2; i++) for (k in arr) print i, k }")
				.expectLines("1 1", "1 2", "0 1", "1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("for-in takes a statement on the next line")
				.script("BEGIN {\n\tarr[\"a\"]\n\tfor (k in arr)\n\t\tprint k\n\tfor (k in arr) ;\n\tprint \"done\"\n}")
				.expectLines("a", "done")
				.runAndAssert();
		AwkTestSupport.awkTest("A name followed by 'in' cannot start for (init; condition; increment)")
				.script("BEGIN { arr[1]; for (k in arr; k < 3; k++) print k }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("for (key in array) cannot be continued with another 'in'")
				.script("BEGIN { arr[1]; for (k in arr in arr) print k }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The array of for-in cannot be in parentheses")
				.script("BEGIN { arr[1]; for (k in (arr)) print k }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The key of for-in cannot be in parentheses")
				.script("BEGIN { arr[1]; for ((k) in arr) print k }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The key of for-in cannot be a number")
				.script("BEGIN { arr[1]; for (1 in arr) print \"body\" }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The key of for-in cannot be an array element")
				.script("BEGIN { arr[1]; for (k[1] in arr) print \"body\" }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The key of for-in cannot be the operand of delete")
				.script("BEGIN { arr[1]; for (delete k in arr) print \"body\" }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("The key of for-in cannot be separated from 'in' by a newline")
				.script("BEGIN { arr[1]; for (k\n in arr) print k }")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void testForInKeyCanBeASpecialVariable() throws Exception {
		String[][] cases = {
				{ "arr[1]; for (NF in arr) print NF", "1" },
				{ "arr[5]; for (NF in arr) ; print NF", "5" },
				{ "arr[7]; for (NR in arr) print NR", "7" },
				{ "arr[7]; for (FNR in arr) print FNR", "7" },
				{ "arr[\":\"]; for (FS in arr) print \"[\" FS \"]\"", "[:]" },
				{ "arr[\":\"]; for (OFS in arr) print \"a\", \"b\"", "a:b" },
				{ "arr[\"!\"]; for (ORS in arr) print \"a\"; printf \"\\n\"", "a!" },
				{ "arr[\"x\"]; for (RS in arr) print \"[\" RS \"]\"", "[x]" },
				{ "arr[\"-\"]; for (SUBSEP in arr) { x[1,2]; for (k in x) print k }", "1-2" },
				{ "arr[\"%.2g\"]; for (CONVFMT in arr) { x = 3.14159 \"\"; print x }", "3.1" },
				{ "arr[\"%.2g\"]; for (OFMT in arr) print 3.14159", "3.1" },
				{ "arr[4]; for (RSTART in arr) print RSTART", "4" },
				{ "arr[4]; for (RLENGTH in arr) print RLENGTH", "4" },
				{ "arr[\"f\"]; for (FILENAME in arr) print FILENAME", "f" },
				{ "arr[1]; for (IGNORECASE in arr) print IGNORECASE, (\"A\" ~ /a/)", "1 1" },
				{ "arr[\"e\"]; for (ERRNO in arr) print ERRNO", "e" },
				{ "arr[3]; for (ARGIND in arr) print ARGIND", "3" },
				{ "arr[9]; for (ARGC in arr) print ARGC", "9" } };
		for (String[] c : cases) {
			AwkTestSupport.awkTest("The key of for-in can be a special variable (#704): " + c[0])
					.script("BEGIN { " + c[0] + " }")
					.expectLines(c[1])
					.runAndAssert();
		}
		AwkTestSupport.awkTest("The key of for-in can be a special variable in a function (#704)")
				.script("function f(a) { for (NF in a) print NF } BEGIN { arr[1]; f(arr) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("NF as the key of for-in rebuilds the record (#704)")
				.script("{ arr[2] } END { for (NF in arr) print NF \": \" $0 }")
				.stdin("a b c\n")
				.expectLines("2: a b")
				.runAndAssert();
		AwkTestSupport.awkTest("OFS as the key of for-in joins the rebuilt record (#704)")
				.script("BEGIN { arr[\":\"] } { for (OFS in arr) ; $1 = $1; print }")
				.stdin("a b c\n")
				.expectLines("a:b:c")
				.runAndAssert();
		AwkTestSupport.awkTest("FS as the key of for-in splits the next record (#704)")
				.script("BEGIN { arr[\":\"] } { for (FS in arr) ; $0 = $0; print $1 }")
				.stdin("a:b c\n")
				.expectLines("a")
				.runAndAssert();
		AwkTestSupport.awkTest("ENVIRON cannot be the key of for-in (#704)")
				.script("BEGIN { arr[1]; for (ENVIRON in arr) print \"body\" }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("ARGV cannot be the key of for-in (#704)")
				.script("BEGIN { arr[1]; for (ARGV in arr) print \"body\" }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("NF as the target of getline rebuilds the record (#704)")
				.script("NR == 1 { getline NF; print NF \": \" $0 }")
				.stdin("a b c\n2\n")
				.expectLines("2: a b")
				.runAndAssert();
	}

	@Test
	public void testGron() throws Exception {
		AwkTestSupport.awkTest("gron.awk must not trigger any parser exception")
				.script(scriptResource("/xonixx/gron.awk"))
				.stdin("[]")
				.expectLines("json=[]")
				.runAndAssert();
		AwkTestSupport.awkTest("gron.awk must work")
				.script(scriptResource("/xonixx/gron.awk"))
				.stdin("[{\"a\": 1},\n{\"b\": \"2\"}]")
				.expectLines("json=[]", "json[0]={}", "json[0].a=1", "json[1]={}", "json[1].b=\"2\"")
				.runAndAssert();
	}

	@Test
	public void testPow() throws Exception {
		assertEquals("^ (pow) operator must be supported", 256L, AWK.eval("2^8 "));
		assertEquals("** (pow) operator must be supported", 256L, AWK.eval("2**8 "));
	}

	@Test
	public void testUnaryOperatorInExponent() throws Exception {
		AwkTestSupport.awkTest("An exponent can be negative")
				.script("BEGIN { print 2 ^ -2 }")
				.expectLines("0.25")
				.runAndAssert();
		AwkTestSupport.awkTest("No space is needed around a negative exponent")
				.script("BEGIN { print 2^-2 }")
				.expectLines("0.25")
				.runAndAssert();
		AwkTestSupport.awkTest("An exponent can have a unary plus")
				.script("BEGIN { print 2 ^ +2 }")
				.expectLines("4")
				.runAndAssert();
		AwkTestSupport.awkTest("An exponent can be a negation")
				.script("BEGIN { print 2 ^ !0, 2 ^ !1 }")
				.expectLines("2 1")
				.runAndAssert();
		AwkTestSupport.awkTest("** accepts a negative exponent too")
				.script("BEGIN { print 2 ** -2 }")
				.expectLines("0.25")
				.runAndAssert();
		AwkTestSupport.awkTest("A unary minus on the base applies to the power, whatever the exponent")
				.script("BEGIN { print -2 ^ -2, -2 ^ 2 }")
				.expectLines("-0.25 -4")
				.runAndAssert();
		AwkTestSupport.awkTest("A unary minus in an exponent applies to the power on its right")
				.script("BEGIN { print 2 ^ -2 ^ 2 }")
				.expectLines("0.0625")
				.runAndAssert();
		AwkTestSupport.awkTest("Powers with unary operators are right associative")
				.script("BEGIN { print 2 ^ 2 ^ -1, 2 ^ -2 ^ -2 }")
				.expectLines("1.41421 0.840896")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent ends before a multiplication, a division or a modulo")
				.script("BEGIN { print 2 ^ -2 * 3, 2 ^ -2 / 2, 10 % 2 ^ -1 }")
				.expectLines("0.75 0.125 0")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent ends before an addition or a subtraction")
				.script("BEGIN { print 2 ^ -2 + 3, 2 ^ -1 -1, 1 - 2 ^ -1 }")
				.expectLines("3.25 -0.5 0.5")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent ends before a concatenation")
				.script("BEGIN { print 2 ^ -2 \"a\", 2 ^ -2 3 }")
				.expectLines("0.25a 0.253")
				.runAndAssert();
		AwkTestSupport.awkTest("A negation in an exponent ends before a comparison")
				.script("BEGIN { print 2 ^ !x == 2 }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A negation in an exponent ends before an addition and before 'in'")
				.script("BEGIN { a[2]; print 2 ^ !0 + 1, 2 ^ !0 in a }")
				.expectLines("3 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A power with a negative exponent can be the condition of a ternary")
				.script("BEGIN { print 2 ^ -2 ? \"y\" : \"n\" }")
				.expectLines("y")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent can be a variable, an array element or a function call")
				.script("BEGIN { x = 3; a[1] = 2; print 2 ^ -x, 2 ^ -a[1], 2 ^ -length(\"ab\") }")
				.expectLines("0.125 0.25 0.25")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent can be a field")
				.script("{ print $1 ^ -$2, 2 ^ -$1 ^ $2 }")
				.stdin("2 3\n")
				.expectLines("0.125 0.00390625")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent can be parenthesized or a string")
				.script("BEGIN { print 2 ^ -(1 + 1), 2 ^ -\"3x\", 2 ^ +\"3x\" }")
				.expectLines("0.25 0.125 8")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent can be post-incremented")
				.script("BEGIN { x = 3; print 2 ^ -x++; print x }")
				.expectLines("0.125", "4")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent can be pre-incremented or pre-decremented")
				.script("BEGIN { x = 3; print 2 ^ -++x, 2 ^ - --x; print x }")
				.expectLines("0.0625 0.125", "3")
				.runAndAssert();
		AwkTestSupport.awkTest("An exponent can have several unary operators")
				.script("BEGIN { print 2 ^ - -2, 2 ^ -+2, 2 ^ -!0, 2 ^ !-1, 2 ^ !!1 }")
				.expectLines("4 0.25 0.5 1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent is accepted after print parentheses")
				.script("BEGIN { print (2) ^ -2 }")
				.expectLines("0.25")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent is accepted after printf parentheses")
				.script("BEGIN { printf (2) ^ -2 ^ 2 }")
				.expect("0.0625")
				.runAndAssert();
		AwkTestSupport.awkTest("A negative exponent is accepted in a condition, an assignment and a function")
				.script(
						"function f(a) { return a ^ -1 }\n"
								+ "BEGIN { x = 2 ^ -2; if (2 ^ -1 == 0.5) print \"ok\", x, f(2), f(2 ^ -1) }")
				.expectLines("ok 0.25 0.5 2")
				.runAndAssert();
		AwkTestSupport.awkTest("The right-hand side of ^= can have unary operators")
				.script("BEGIN { x = 2; x ^= -2; y = 2; y ^= -2 ^ -1; z = 2; z ^= !0; print x, y, z }")
				.expectLines("0.25 0.707107 2")
				.runAndAssert();
		AwkTestSupport.awkTest("A power with a negative exponent can be redirected")
				.script("BEGIN { print 2 ^ -1 > \"/dev/stdout\" }")
				.expectLines("0.5")
				.runAndAssert();
		assertEquals(
				"A negative exponent must be accepted in an expression",
				0.25,
				((Number) AWK.eval("2 ^ -2")).doubleValue(),
				0.0);
		assertEquals(
				"A negated exponent must be accepted in an expression",
				2.0,
				((Number) AWK.eval("2 ^ !0")).doubleValue(),
				0.0);
	}

	@Test
	public void testInvalidExponent() throws Exception {
		AwkTestSupport.awkTest("An exponent cannot be missing before another power")
				.script("BEGIN { print 2 ^ ^ 2 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("An exponent cannot be a multiplication operator")
				.script("BEGIN { print 2 ^ * 2 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A unary minus in an exponent needs an operand")
				.script("BEGIN { print 2 ^ - }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("An exponent cannot start on the next line")
				.script("BEGIN { print 2 ^\n-2 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A power with a negative exponent cannot be assigned")
				.script("BEGIN { print 2 ^ -x = 5 }")
				.expectThrow(RuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testNestedUnaryOperators() throws Exception {
		AwkTestSupport.awkTest("A negation can be negated")
				.script("BEGIN { x = 5; print !!x, !!!x, !!0, !!\"\", !!\"a\" }")
				.expectLines("1 0 0 0 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A unary minus can follow a unary minus")
				.script("BEGIN { x = 5; print - -2, - - -1, - -x }")
				.expectLines("2 -1 5")
				.runAndAssert();
		AwkTestSupport.awkTest("Unary minus and unary plus can be combined")
				.script("BEGIN { print -+2, + +1, -+-1 }")
				.expectLines("-2 1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A negation and a unary minus or plus can be combined")
				.script("BEGIN { x = 5; print !-1, -!0, !-x, !+x, +!x }")
				.expectLines("0 -1 0 0 0")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators apply to the power on their right")
				.script("BEGIN { x = 2; print - -2 ^ 2, !-x ^ 2, !!x ^ 2 }")
				.expectLines("4 0 1")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators can follow a binary operator")
				.script("BEGIN { print 3 * - -2, 3 * -!0, 3 * !!5, 6 / - -2, 7 % - -4, 1 - - -1, 1 + -+1 }")
				.expectLines("6 -3 3 3 3 0 0")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators bind tighter than a comparison")
				.script("BEGIN { print !!5 == 5, !!5 < 2, - -2 == 2 }")
				.expectLines("0 1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators bind tighter than an addition and a concatenation")
				.script("BEGIN { print !!5 + 1, !!5 \"a\", - -2 \"a\" }")
				.expectLines("2 1a 2a")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators bind tighter than 'in'")
				.script("BEGIN { a[1]; a[2]; print !!5 in a, - -2 in a }")
				.expectLines("1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A double negation can be a condition")
				.script("BEGIN { x = 5; if (!!x) print \"t\"; print !!x ? \"y\" : \"n\" }")
				.expectLines("t", "y")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators can apply to an increment")
				.script("BEGIN { x = 1; print - --x, - -x++, !!x++, !!++x; print x }")
				.expectLines("0 0 1 1", "3")
				.runAndAssert();
		AwkTestSupport.awkTest("-- is still a decrement, not two unary minus")
				.script("BEGIN { x = 1; print x--x; print x }")
				.expectLines("10", "0")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators can apply to a field")
				.script("{ print !!$1, - -$2, -!$2 }")
				.stdin("3 4\n")
				.expectLines("1 4 0")
				.runAndAssert();
		AwkTestSupport.awkTest("A field number can have several unary operators")
				.script("{ print $!!5, $- -2, $-!1 }")
				.stdin("3 4\n")
				.expectLines("3 4 3 4")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators can apply to a regular expression")
				.script("{ print !!/a/, - -/a/, !!/b/ }")
				.stdin("a\n")
				.expectLines("1 1 0")
				.runAndAssert();
		AwkTestSupport.awkTest("A double negation can be a pattern")
				.script("!!$1 { print \"selected\", $1 }")
				.stdin("0\n7\n")
				.expectLines("selected 7")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators can apply to a string, a function call or a group")
				.script("BEGIN { print - -\"3x\", !-\"3x\", !!length(\"ab\"), - -length(\"ab\"), !!(1 > 2) }")
				.expectLines("3 0 1 2 0")
				.runAndAssert();
		AwkTestSupport.awkTest("Several unary operators are accepted in arguments, subscripts and loops")
				.script(
						"function g(a) { return !!a }\n" + "BEGIN { a[- -1] = \"x\"; a[!!7] = \"y\"; while (!!i < 1) { i++; n++ }\n"
								+ "print g(7), g(0), g(- -7), a[1], n, substr(\"hello\", - -2, !!9 + 1) }")
				.expectLines("1 0 1 y 1 el")
				.runAndAssert();
		AwkTestSupport.awkTest("A concatenated operand can start with several unary operators")
				.script("BEGIN { x = \"A\"; print 1 !!0, \"a\" !!5, x !!x, 2 ^ !0 !0 }")
				.expectLines("10 a1 A1 21")
				.runAndAssert();
		AwkTestSupport.awkTest("Unary operators need an operand")
				.script("BEGIN { print !! }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A negated expression cannot be assigned")
				.script("BEGIN { print - -x = 5 }")
				.expectThrow(RuntimeException.class)
				.runAndAssert();
		assertEquals(
				"A double negation must be accepted in an expression",
				1.0,
				((Number) AWK.eval("!!5")).doubleValue(),
				0.0);
		assertEquals(
				"A double unary minus must be accepted in an expression",
				2.0,
				((Number) AWK.eval("- -2")).doubleValue(),
				0.0);
	}

	@Test
	public void testPowAssignment() throws Exception {
		AwkTestSupport.awkTest("^= must be supported")
				.script("BEGIN { n = 2; n ^= 2; print n }")
				.expectLines("4")
				.runAndAssert();
		AwkTestSupport.awkTest("**= must be supported")
				.script("BEGIN { n = 2; n **= 2; print n }")
				.expectLines("4")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysCanBeDisabled() {
		AwkSettings settings = new AwkSettings();
		settings.setPosix(true);
		Awk awk = new Awk(settings);

		assertThrows(ParserException.class, () -> awk.compile("BEGIN { a[1][2] = 42 }"));
		assertThrows(RuntimeException.class, () -> awk.compile("BEGIN { print ((\"x\" in a[1]) ? 1 : 0) }"));
		assertThrows(RuntimeException.class, () -> awk.compile("BEGIN { for (k in a[1]) print k }"));
	}

	@Test
	public void testIndirectFunctionCalls() throws Exception {
		AwkTestSupport.awkTest("Indirect calls dispatch user functions and builtins")
				.script(
						"function twice(value) { return value * 2 }\n"
								+ "BEGIN { user = \"twice\"; builtin = \"length\"; print @user(21), @builtin(\"jawk\") }")
				.expectLines("42 4")
				.runAndAssert();
		AwkTestSupport.awkTest("Indirect length without arguments measures the current record")
				.script("{ callback = \"length\"; print @callback() }")
				.stdin("abcde\n")
				.expectLines("5")
				.runAndAssert();
		AwkTestSupport.awkTest("Qualified variables can select indirect functions")
				.script(
						"@namespace \"ns\"\n" + "function twice(value) { return value * 2 }\n"
								+ "BEGIN { callback = \"ns::twice\"; print @ns::callback(5) }")
				.expectLines("10")
				.runAndAssert();
		AwkTestSupport.awkTest("Indirect srand converts a fractional string like direct srand")
				.script(
						"BEGIN { callback = \"srand\"; first = @callback(\"3.5\"); a = rand(); "
								+ "second = srand(\"3.5\"); b = rand(); print first, second, (a == b) }")
				.expectLines("1 3 1")
				.runAndAssert();
		AwkTestSupport.awkTest("srand returns the previously requested seed")
				.script("BEGIN { print srand(0), srand(5), srand(0) }")
				.expectLines("1 0 5")
				.runAndAssert();
		AwkTestSupport.awkTest("Indirect split materializes an untyped array destination")
				.script(
						"BEGIN { callback = \"split\"; count = @callback(\"a b\", parts); " + "print count, parts[1], parts[2] }")
				.expectLines("2 a b")
				.runAndAssert();
		AwkTestSupport.awkTest("Indirect user calls preserve array parameters")
				.script(
						"function fill(values) { values[1] = 42; return values[1] }\n"
								+ "BEGIN { callback = \"fill\"; print @callback(parts), parts[1] }")
				.expectLines("42 42")
				.runAndAssert();
		AwkTestSupport.awkTest("Indirect user calls materialize subarray parameters")
				.script(
						"function fill(values) { values[1] = 42 }\n" + "BEGIN { callback = \"fill\"; @callback(parts[\"nested\"]); "
								+ "print parts[\"nested\"][1] }")
				.expectLines("42")
				.runAndAssert();
		AwkTestSupport.awkTest("Indirect split materializes subarray parameters")
				.script(
						"BEGIN { callback = \"split\"; count = @callback(\"a b\", parts[\"nested\"]); "
								+ "print count, parts[\"nested\"][1], parts[\"nested\"][2] }")
				.expectLines("2 a b")
				.runAndAssert();
		AwkTestSupport.awkTest("Indirect selectors are evaluated before arguments")
				.script(
						"function f(a, b) { print \"f\", a, b }\n" + "function g(a, b) { print \"g\", a, b }\n"
								+ "BEGIN { callback = \"f\"; @callback(1, callback = \"g\") }")
				.expectLines("f 1 g")
				.runAndAssert();
		AwkTestSupport.awkTest("Indirect scalar arguments retain their evaluation-time values")
				.script("function f(a, b) { print a, b }\n" + "BEGIN { x = 1; callback = \"f\"; @callback(x, x = 2) }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("Keywords cannot be literal indirect-call selectors")
				.script("BEGIN { print @if(1) }")
				.expectThrow(LexerException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Builtins cannot be literal indirect-call selectors")
				.script("BEGIN { print @length(1) }")
				.expectThrow(LexerException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Keywords cannot be qualified literal indirect-call selectors")
				.script("BEGIN { print @ns::if(1) }")
				.expectThrow(LexerException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Extension names remain valid qualified selector variables")
				.script("BEGIN { ns::typeof = \"length\"; print @ns::typeof(\"abc\") }")
				.expectLines("3")
				.runAndAssert();
	}

	@Test
	public void testNamespaces() throws Exception {
		AwkTestSupport.awkTest("Namespaces qualify functions and indirect call targets")
				.script(
						"@namespace \"lib\"\n" + "function value() { return 42 }\n" + "@namespace \"app\"\n"
								+ "function value() { return 7 }\n"
								+ "BEGIN { target = \"app::value\"; print lib::value(), @target() }")
				.expectLines("42 7")
				.runAndAssert();
		AwkTestSupport.awkTest("Unqualified indirect targets stay in the awk namespace")
				.script(
						"@namespace \"app\"\n" + "function value() { return 7 }\n"
								+ "BEGIN { target = \"value\"; print @target() }")
				.expectThrow(RuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Only identifiers made entirely of uppercase letters stay in awk")
				.script(
						"@namespace \"ns\"\n" + "BEGIN { MY_VAR = 1; F1 = 2; ABC = 3; "
								+ "print ns::MY_VAR, ns::F1, awk::ABC, awk::MY_VAR == \"\" }")
				.expectLines("1 2 3 1")
				.runAndAssert();
		AwkTestSupport.awkTest("Standard builtins remain unqualified inside namespaces")
				.script("@namespace \"ns\"\nBEGIN { print length(\"abc\"), int(3.5) }")
				.expectLines("3 3")
				.runAndAssert();
		AwkTestSupport.awkTest("Builtin names cannot be redefined inside namespaces")
				.script("@namespace \"ns\"\nfunction length(value) { return value }\n")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Builtin names cannot be used as namespaces")
				.script("@namespace \"length\"\nBEGIN { print 1 }\n")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Extension names cannot be used as namespaces")
				.script("@namespace \"typeof\"\nBEGIN { print 1 }\n")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Reserved words cannot follow namespace separators")
				.script("BEGIN { ns::if = 3 }\n")
				.expectThrow(LexerException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Builtin names cannot follow namespace separators")
				.script("BEGIN { ns::length = 3 }\n")
				.expectThrow(LexerException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A parameter may follow an unrelated function with the same name")
				.script(
						"function awk::f() { return 1 }\n" + "@namespace \"ns\"\n" + "function g(f) { return f }\n"
								+ "BEGIN { print g(7), awk::f() }\n")
				.expectLines("7 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A parameter may precede an unrelated function with the same name")
				.script(
						"@namespace \"ns\"\n" + "function g(f) { return f }\n" + "function awk::f() { return 1 }\n"
								+ "BEGIN { print g(7), awk::f() }\n")
				.expectLines("7 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A parameter cannot match its own function name")
				.script("function f(f) { return f }\n")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.cliTest("The awk namespace is accepted in command-line assignments")
				.argument("-v", "awk::VALUE=42")
				.script("BEGIN { print awk::VALUE }")
				.expectLines("42")
				.runAndAssert();
		AwkTestSupport.cliTest("Qualified command-line operand assignments are accepted")
				.file("input.txt", "record\n")
				.script("@namespace \"ns\"\n{ print value, $0 }")
				.operand("ns::value=42", "{{input.txt}}")
				.expectLines("42 record")
				.runAndAssert();
		AwkTestSupport.cliTest("The awk namespace is accepted in operand assignments")
				.file("input.txt", "record\n")
				.script("@namespace \"ns\"\n{ print awk::value, $0 }")
				.operand("awk::value=42", "{{input.txt}}")
				.expectLines("42 record")
				.runAndAssert();
	}

	@Test
	public void testTernaryIdentifiersAdjacentToColon() throws Exception {
		AwkTestSupport.awkTest("A tight ternary can end its true branch with an identifier")
				.script("BEGIN { x = 1; y = 2; print (x < y?x:y) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A qualified identifier can precede a ternary colon")
				.script("@namespace \"ns\"\nBEGIN { cond = 1; x = 7; y = 9; print (cond?ns::x:y) }")
				.expectLines("7")
				.runAndAssert();
		AwkTestSupport.awkTest("A tight ternary false branch can start with a parenthesis")
				.script("BEGIN { x = 5; print (1?x:(2)) }")
				.expectLines("5")
				.runAndAssert();
		AwkTestSupport.awkTest("A qualified tight ternary false branch can start with a parenthesis")
				.script("@namespace \"ns\"\nBEGIN { x = 7; print (1?ns::x:(9)) }")
				.expectLines("7")
				.runAndAssert();
	}

	@Test
	public void testParserExceptionReportsTheLineOfTheOffendingToken() throws Exception {
		AwkTestSupport.TestResult result = AwkTestSupport.awkTest("a syntax error reports the line of its token")
				.script("BEGIN {\n  x = 1\n  y = = 2\n}\n")
				.expectThrow(ParserException.class)
				.run();
		result.assertExpected();
		String message = result.thrownException().getMessage();
		assertTrue(message, message.endsWith(":3)"));

		result = AwkTestSupport.awkTest("a missing '}' reports the last line, after the blank lines")
				.script("BEGIN {\n  x = 1\n\n# done\n")
				.expectThrow(ParserException.class)
				.run();
		result.assertExpected();
		message = result.thrownException().getMessage();
		assertTrue(message, message.endsWith(":4)"));

		result = AwkTestSupport.cliTest("a missing '}' at the end of an empty last source reports its line 1")
				.file("t1.awk", "BEGIN {\n  x = 1\n  y = 2\n  z = 3\n")
				.file("t2.awk", "")
				.argument("-f", "{{t1.awk}}", "-f", "{{t2.awk}}")
				.expectThrow(ParserException.class)
				.run();
		result.assertExpected();
		message = result.thrownException().getMessage();
		assertTrue(message, message.endsWith("t2.awk:1)"));
	}

	@Test
	public void testLexerExceptionReportsTheLineOfTheOffendingCharacter() throws Exception {
		assertLexerErrorLine("an invalid character in the middle of a line", "BEGIN {\n  x = 1 ` 2\n}\n", ":2)");
		assertLexerErrorLine("a lone '&' at the end of a line", "BEGIN {\n  x = 1 &\n}\n", ":2)");
		assertLexerErrorLine("a string that runs to the end of its line", "BEGIN {\n  x = \"abc\n}\n", ":2)");
		assertLexerErrorLine("a string that runs to the end of the source", "BEGIN {\n  x = \"abc", ":2)");
		assertLexerErrorLine("a regexp that runs to the end of the source", "BEGIN {\n  x = 1\n}\n/abc", ":4)");

		AwkTestSupport.TestResult result = AwkTestSupport.cliTest("a lexer error is counted in its own source")
				.file("t1.awk", "BEGIN {\n  x = 1\n}\n")
				.file("t2.awk", "\nBEGIN { y = 1 ` 2 }\n")
				.argument("-f", "{{t1.awk}}", "-f", "{{t2.awk}}")
				.expectThrow(LexerException.class)
				.run();
		result.assertExpected();
		String message = result.thrownException().getMessage();
		assertTrue(message, message.endsWith("t2.awk:2)"));
	}

	@Test
	public void testEndOfSourceAfterIncludeReportsTheLastLineOfTheIncludingSource() throws Exception {
		AwkTestSupport.TestResult result = AwkTestSupport
				.cliTest("a missing '}' after an include at the end of the source reports the last line of the source")
				.file("main.awk", "# main\n\n@include \"lib.awk\"")
				.file("lib.awk", "BEGIN {\n  x = 1\n")
				.argument("-f", "{{main.awk}}")
				.expectThrow(ParserException.class)
				.run();
		result.assertExpected();
		String message = result.thrownException().getMessage();
		assertTrue(message, message.endsWith("main.awk:3)"));
	}

	private static void assertLexerErrorLine(String description, String script, String expectedEnd) throws Exception {
		AwkTestSupport.TestResult result = AwkTestSupport.awkTest(description)
				.script(script)
				.expectThrow(LexerException.class)
				.run();
		result.assertExpected();
		String message = result.thrownException().getMessage();
		assertTrue(message, message.endsWith(expectedEnd));
	}

	@Test
	public void testIncludeDirective() throws Exception {
		AwkTestSupport.cliTest("Include resolves relative to the main source and restores its namespace")
				.file(
						"main.awk",
						"@namespace \"main\"\n" + "@include \"empty.awk\"\n" + "@include \"lib.awk\"\n"
								+ "function answer() { return 7 }\n" + "BEGIN { print lib::answer(), answer() }\n")
				.file("lib.awk", "@namespace \"lib\"\n" + "function answer() { return 42 }\n")
				.file("empty.awk", "")
				.argument("-f", "{{main.awk}}")
				.expectLines("42 7")
				.runAndAssert();
		AwkTestSupport.cliTest("An include without a final newline restores its parent's namespace")
				.file(
						"main.awk",
						"@namespace \"main\"\n" + "@include \"lib.awk\"\n" + "function answer() { return 7 }\n"
								+ "BEGIN { print main::answer() }\n")
				.file("lib.awk", "@namespace \"lib\"")
				.argument("-f", "{{main.awk}}")
				.expectLines("7")
				.runAndAssert();
		AwkTestSupport.cliTest("A top-level source cannot include itself")
				.file("main.awk", "@include \"main.awk\"\nBEGIN { print 1 }\n")
				.argument("-f", "{{main.awk}}")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.cliTest("An include cycle cannot include its top-level source")
				.file("main.awk", "@include \"lib.awk\"\nBEGIN { print 1 }\n")
				.file("lib.awk", "@include \"main.awk\"\nBEGIN { print 2 }\n")
				.argument("-f", "{{main.awk}}")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.cliTest("An include directive requires a statement terminator")
				.file("main.awk", "@include \"lib.awk\" BEGIN { print 1 }\n")
				.file("lib.awk", "BEGIN { print 2 }\n")
				.argument("-f", "{{main.awk}}")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.cliTest("A semicolon terminates an include directive")
				.file("main.awk", "@include \"lib.awk\"; BEGIN { print 1 }\n")
				.file("lib.awk", "BEGIN { print 2 }\n")
				.argument("-f", "{{main.awk}}")
				.expectLines("2", "1")
				.runAndAssert();
	}

	@Test
	public void testIncludeCanonicalizesSymlinkAliases() throws Exception {
		AwkTestSupport.cliTest("Symlink aliases include the underlying file only once")
				.file("main.awk", "@include \"lib.awk\"\n" + "@include \"alias.awk\"\n")
				.file("lib.awk", "BEGIN { print \"included\" }\n")
				.symlink("alias.awk", "lib.awk")
				.argument("-f", "{{main.awk}}")
				.expectLines("included")
				.runAndAssert();
	}

	@Test
	public void testAtSyntaxCanBeDisabled() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.setPosix(true);

		AwkTestSupport.awkTest("gawk @ syntax is unavailable in POSIX mode")
				.withAwk(new Awk(settings))
				.script("@namespace \"example\"\nBEGIN { print 1 }")
				.expectThrow(LexerException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("gawk namespace-qualified names are unavailable in POSIX mode")
				.withAwk(new Awk(settings))
				.script("BEGIN { example::value = 1 }")
				.expectThrow(LexerException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Ternary colons remain available in POSIX mode")
				.withAwk(new Awk(settings))
				.script("BEGIN { yes = 1; no = 2; print (1?yes:no) }")
				.expectLines("1")
				.runAndAssert();
	}

	@Test
	public void testUnsupportedAtDirective() throws Exception {
		AwkTestSupport.awkTest("Unsupported gawk @ directives fail intentionally")
				.script("@load \"example\"\nBEGIN { print 1 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void testOperatorPrecedence() throws Exception {
		AwkTestSupport.awkTest("$a precedes a++")
				.script("{ a = 1; printf $a++ ; printf a ; printf $(a++) ; printf a }")
				.stdin("1 2 3")
				.expect("1122")
				.runAndAssert();
		AwkTestSupport.awkTest("$a precedes ++a")
				.script("{ a = 1; printf $++a ; printf a ; printf $(++a) ; printf a }")
				.stdin("1 2 3")
				.expect("2233")
				.runAndAssert();
		AwkTestSupport.awkTest("$a precedes a--")
				.script("{ a = 3; printf $a-- ; printf a ; printf $(a--) ; printf a }")
				.stdin("1 2 3")
				.expect("3322")
				.runAndAssert();
		AwkTestSupport.awkTest("$a precedes --a")
				.script("{ a = 3; printf $--a ; printf a ; printf $(--a) ; printf a }")
				.stdin("1 2 3")
				.expect("2211")
				.runAndAssert();
		AwkTestSupport.awkTest("++ precedes ^")
				.script("BEGIN { a = 1; printf(2^a++); printf a }")
				.expect("22")
				.runAndAssert();
		assertEquals("^ precedes unary -", -1L, AWK.eval("-1^2"));
		assertEquals("^ precedes unary !", 1, AWK.eval("!0^2"));
		assertEquals("Unary - precedes *", -2L, AWK.eval("0 + -1 * 2"));
		assertEquals("* precedes +", 5L, AWK.eval("1 + 2 * 2"));
		assertEquals("+ precedes string concat", "33", AWK.eval("1 + 2 3"));
	}

	@Test
	public void testConcatenationWithNegatedRightOperand() throws Exception {
		// The expected results of the tests on concatenation below are those of
		// gawk 5.2.1 and mawk 1.3.4, which agree (mawk has no indirect call)
		AwkTestSupport.awkTest("A number is concatenated with a negated number")
				.script("BEGIN { print 1 !0 }")
				.expectLines("11")
				.runAndAssert();
		AwkTestSupport.awkTest("A space is allowed after the ! of a concatenated operand")
				.script("BEGIN { print 1 ! 0 }")
				.expectLines("11")
				.runAndAssert();
		AwkTestSupport.awkTest("A string is concatenated with a negated string")
				.script("BEGIN { print \"a\" !\"b\" \"c\" }")
				.expectLines("a0c")
				.runAndAssert();
		AwkTestSupport.awkTest("A variable is concatenated with its own negation")
				.script("BEGIN { x = \"A\"; print x !x }")
				.expectLines("A0")
				.runAndAssert();
		AwkTestSupport.awkTest("A concatenation continues after a negated operand")
				.script("BEGIN { x = \"X\"; z = \"Z\"; print x !y z }")
				.expectLines("X1Z")
				.runAndAssert();
		AwkTestSupport.awkTest("Several negated operands are concatenated")
				.script("BEGIN { print 1 !0 !0 !0 }")
				.expectLines("1111")
				.runAndAssert();
		AwkTestSupport.awkTest("A negated operand is concatenated with a negated operand")
				.script("BEGIN { print !0 !0 }")
				.expectLines("11")
				.runAndAssert();
		AwkTestSupport.awkTest("A builtin without parentheses is concatenated with a negated operand")
				.script("BEGIN { print length !0 }")
				.expectLines("01")
				.runAndAssert();
		AwkTestSupport.awkTest("Fields are concatenated with negated fields")
				.script("{ print $1 !$2 !$4 }")
				.stdin("a b c\n")
				.expectLines("a01")
				.runAndAssert();
		AwkTestSupport.awkTest("An array element is concatenated with a negated array element")
				.script("BEGIN { a[\"k\"] = 5; print a[\"k\"] !a[\"k\"] }")
				.expectLines("50")
				.runAndAssert();
		AwkTestSupport.awkTest("A negated operand keeps its post-increment")
				.script("BEGIN { x = \"X\"; print x !i++; print i }")
				.expectLines("X1", "1")
				.runAndAssert();
		AwkTestSupport.awkTest("A negated operand keeps its pre-increment")
				.script("BEGIN { x = \"X\"; print x !++i; print i }")
				.expectLines("X0", "1")
				.runAndAssert();
		AwkTestSupport.awkTest("A negated regular expression is concatenated")
				.script("BEGIN { $0 = \"x\"; print 1 ! /x/ 2 }")
				.expectLines("102")
				.runAndAssert();
		AwkTestSupport.awkTest("A negated parenthesized expression is concatenated")
				.script("BEGIN { print 1 ! (2 == 2) }")
				.expectLines("10")
				.runAndAssert();
	}

	@Test
	public void testConcatenationWithNegatedRightOperandPrecedence() throws Exception {
		AwkTestSupport.awkTest("A negated operand continues with an addition")
				.script("BEGIN { x = \"X\"; print x !y + 1 }")
				.expectLines("X2")
				.runAndAssert();
		AwkTestSupport.awkTest("A negated operand continues with a subtraction")
				.script("BEGIN { x = \"X\"; print x !y - 1 }")
				.expectLines("X0")
				.runAndAssert();
		AwkTestSupport.awkTest("A negated operand continues with a multiplication")
				.script("BEGIN { x = \"X\"; print x !y * 3 }")
				.expectLines("X3")
				.runAndAssert();
		AwkTestSupport.awkTest("! applies to the whole power that follows it")
				.script("BEGIN { x = \"X\"; y = 2; print x !y ^ 2 }")
				.expectLines("X0")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the left operand of ==")
				.script("BEGIN { print 1 !0 == 11 }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the right operand of ==")
				.script("BEGIN { print 1 == 1 !0 }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the left operand of <, compared as a string")
				.script("BEGIN { print (1 !0 < 2), (1 !0 < 10) }")
				.expectLines("1 0")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the left operand of !=")
				.script("BEGIN { print (1 !0 != 11) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the left operand of ~")
				.script("BEGIN { print (1 !0 ~ 2), (1 !0 ~ 1) }")
				.expectLines("0 1")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the left operand of !~")
				.script("BEGIN { print (1 !0 !~ 12), (1 !0 !~ 11) }")
				.expectLines("1 0")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the right operand of !~")
				.script("BEGIN { print (1 !~ 1 !0) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the key of in")
				.script("BEGIN { a[11]; print 1 !0 in a }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The negated operand alone is not the key of in")
				.script("BEGIN { a[1]; a[0]; print (1 !0 in a) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the left operand of &&")
				.script("BEGIN { print 1 !0 && 0 }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the left operand of ||")
				.script("BEGIN { print \"\" !1 || 0 }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the condition of a ternary")
				.script("BEGIN { print 0 !1 ? \"y\" : \"n\" }")
				.expectLines("y")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the first branch of a ternary")
				.script("BEGIN { print 1 ? 2 !0 : 3 }")
				.expectLines("21")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation is the second branch of a ternary")
				.script("BEGIN { print 0 ? 2 : 3 !0 }")
				.expectLines("31")
				.runAndAssert();
	}

	@Test
	public void testConcatenationWithNegatedRightOperandInEveryContext() throws Exception {
		AwkTestSupport.awkTest("In a parenthesized print").script("BEGIN { print(1 !0) }").expectLines("11").runAndAssert();
		AwkTestSupport.awkTest("In a parenthesized print list")
				.script("BEGIN { print(1 !0, \"b\") }")
				.expectLines("11 b")
				.runAndAssert();
		AwkTestSupport.awkTest("After a parenthesized print argument")
				.script("BEGIN { print (1) !0 }")
				.expectLines("11")
				.runAndAssert();
		AwkTestSupport.awkTest("In a print list").script("BEGIN { print 1 !0, 2 !3 }").expectLines("11 20").runAndAssert();
		AwkTestSupport.awkTest("In a printf list")
				.script("BEGIN { printf \"%s-%s\\n\", \"a\" !0, \"b\" !1 }")
				.expectLines("a1-b0")
				.runAndAssert();
		AwkTestSupport.awkTest("In a parenthesized printf list")
				.script("BEGIN { printf(\"%s\\n\", 1 !0) }")
				.expectLines("11")
				.runAndAssert();
		AwkTestSupport.awkTest("In a print redirected to a file")
				.path("out.txt")
				.script("BEGIN { f = \"{{out.txt}}\"; x = \"X\"; print x !y > f; close(f); getline line < f; print line }")
				.expectLines("X1")
				.runAndAssert();
		AwkTestSupport.awkTest("In a parenthesized print redirected to a file")
				.path("out.txt")
				.script("BEGIN { f = \"{{out.txt}}\"; print(1 !0) > f; close(f); getline line < f; print line }")
				.expectLines("11")
				.runAndAssert();
		AwkTestSupport.awkTest("In a print appended to a file")
				.path("out.txt")
				.script("BEGIN { f = \"{{out.txt}}\"; print 1 !0 >> f; close(f); getline line < f; print line }")
				.expectLines("11")
				.runAndAssert();
		AwkTestSupport.awkTest("In an assignment").script("BEGIN { x = 1 !0; print x }").expectLines("11").runAndAssert();
		AwkTestSupport.awkTest("In a compound assignment")
				.script("BEGIN { x = 1; x += 2 !0; print x }")
				.expectLines("22")
				.runAndAssert();
		AwkTestSupport.awkTest("In an expression statement")
				.script("BEGIN { a = 1; a !0; print a }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("In an if condition, where \"05\" is true")
				.script("BEGIN { x = 0; y = 5; if (x !y) print \"yes\"; else print \"no\" }")
				.expectLines("yes")
				.runAndAssert();
		AwkTestSupport.awkTest("In a while condition")
				.script("BEGIN { while (i !j < 3) i++; print i }")
				.expectLines("3")
				.runAndAssert();
		AwkTestSupport.awkTest("In a do-while condition")
				.script("BEGIN { do { i++ } while (i !0 < 31); print i }")
				.expectLines("3")
				.runAndAssert();
		AwkTestSupport.awkTest("In a for clause")
				.script("BEGIN { for (i = 1 !0; i < 13; i++) printf \"%s \", i; print \"\" }")
				.expectLines("11 12 ")
				.runAndAssert();
		AwkTestSupport.awkTest("In a builtin function argument")
				.script("BEGIN { print length(1 !0), toupper(\"a\" !0), index(\"a11b\", 1 !0) }")
				.expectLines("2 A1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("In a user function argument")
				.script("function f(s) { return \"[\" s \"]\" } BEGIN { print f(1 !0) }")
				.expectLines("[11]")
				.runAndAssert();
		AwkTestSupport.awkTest("In a return statement")
				.script("function f() { return 1 !0 } BEGIN { print f() }")
				.expectLines("11")
				.runAndAssert();
		AwkTestSupport.awkTest("In an array subscript")
				.script("BEGIN { a[1 !0] = \"v\"; for (k in a) print k, a[k] }")
				.expectLines("11 v")
				.runAndAssert();
		AwkTestSupport.awkTest("In a pattern, which is one rule and not two")
				.script("$1 !$4 { print \"match\" }")
				.stdin("a b c\n")
				.expectLines("match")
				.runAndAssert();
		AwkTestSupport.awkTest("In a pattern that is always true, as \"a0\" is a non-empty string")
				.script("$1 !$2 { print \"match\" }")
				.stdin("a b c\n")
				.expectLines("match")
				.runAndAssert();
		AwkTestSupport.awkTest("In a pattern compared with a string")
				.script("$1 !$4 == \"a1\" { print \"match\" }")
				.stdin("a b c\n")
				.expectLines("match")
				.runAndAssert();
		AwkTestSupport.awkTest("In a pattern with no action")
				.script("NR !0")
				.stdin("a b c\n")
				.expectLines("a b c")
				.runAndAssert();
		AwkTestSupport.awkTest("In an END rule")
				.script("END { print NR !0 }")
				.stdin("a b c\n")
				.expectLines("11")
				.runAndAssert();
	}

	@Test
	public void testNegatedRightOperandDoesNotChangeOtherOperators() throws Exception {
		AwkTestSupport.awkTest("!~ is still a single operator")
				.script("BEGIN { x = \"ab\"; y = \"b\"; z = \"z\"; print x !~ y, x !~ z, x !~y, x !~z }")
				.expectLines("0 1 0 1")
				.runAndAssert();
		AwkTestSupport.awkTest("!= is still a single operator")
				.script("BEGIN { x = 1; y = 2; print x != y, x != x, x !=y, x !=x }")
				.expectLines("1 0 1 0")
				.runAndAssert();
		AwkTestSupport.awkTest("- and + after an operand are still binary")
				.script("BEGIN { print 1 -1, 1 +1, 1 \" \" -1 }")
				.expectLines("0 2 1-1")
				.runAndAssert();
		AwkTestSupport.awkTest("/ after an operand is still a division")
				.script("BEGIN { x = 6; a = 2; print x /a/ 1 }")
				.expectLines("3")
				.runAndAssert();
		AwkTestSupport.awkTest("! after a binary operator still negates its operand")
				.script("BEGIN { x = 3; y = 1; print x - !y, x * !y, x -!y }")
				.expectLines("3 0 3")
				.runAndAssert();
		AwkTestSupport.awkTest("! at the start of a concatenation still negates the first operand only")
				.script("BEGIN { x = 0; print !x x }")
				.expectLines("10")
				.runAndAssert();
		AwkTestSupport.awkTest("! and ~ separated by a space are not !~")
				.script("BEGIN { x = \"ab\"; y = \"b\"; print x ! ~ y }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("! and = separated by a space are not !=")
				.script("BEGIN { x = 1; y = 2; print x ! = y }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A newline is not allowed after the ! of a concatenated operand")
				.script("BEGIN { print 1 !\n0 }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A concatenation with a negated operand is not a loop variable")
				.script("BEGIN { for (x !y in a) print \"in\" }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A regular expression is not concatenated without parentheses")
				.script("BEGIN { x = \"X\"; print x /a/ }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("A strongly typed regular expression is not concatenated")
				.script("BEGIN { x = \"X\"; print x @/a/ }")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void testConcatenationWithGetlineAsRightOperand() throws Exception {
		AwkTestSupport.awkTest("getline is concatenated as a right operand")
				.script("BEGIN { print \"A\" getline \"B\"; print $0 }")
				.stdin("a b c\n")
				.expectLines("A1B", "a b c")
				.runAndAssert();
		AwkTestSupport.awkTest("getline into a variable is concatenated as a right operand")
				.script("BEGIN { print \"A\" getline x \"B\"; print x }")
				.stdin("a b c\n")
				.expectLines("A1B", "a b c")
				.runAndAssert();
		AwkTestSupport.awkTest("getline is concatenated in an assignment")
				.script("BEGIN { x = \"A\" getline; print x; print $0 }")
				.stdin("a b c\n")
				.expectLines("A1", "a b c")
				.runAndAssert();
		AwkTestSupport.awkTest("A negated getline is concatenated")
				.script("BEGIN { print \"A\" !getline }")
				.stdin("a b c\n")
				.expectLines("A0")
				.runAndAssert();
		AwkTestSupport.awkTest("getline is concatenated with a negated operand")
				.script("BEGIN { r = getline x !0; print r, x }")
				.stdin("a b c\n")
				.expectLines("11 a b c")
				.runAndAssert();
		AwkTestSupport.awkTest("getline at the end of the input is concatenated")
				.script("BEGIN { getline; print \"A\" getline }")
				.stdin("a b c\n")
				.expectLines("A0")
				.runAndAssert();
	}

	@Test
	public void testConcatenationWithIndirectCallAsRightOperand() throws Exception {
		AwkTestSupport.awkTest("An indirect call is concatenated as a right operand")
				.script("function f(a) { return \"F\" a } BEGIN { g = \"f\"; print \"X\" @g(1) }")
				.expectLines("XF1")
				.runAndAssert();
		AwkTestSupport.awkTest("Indirect calls are concatenated")
				.script("function f(a) { return \"F\" a } BEGIN { g = \"f\"; print @g(1) @g(2) }")
				.expectLines("F1F2")
				.runAndAssert();
		AwkTestSupport.awkTest("A negated indirect call is concatenated")
				.script("function f(a) { return \"F\" a } BEGIN { g = \"f\"; print \"X\" !@g(1) }")
				.expectLines("X0")
				.runAndAssert();
	}

	@Test
	public void testConcatenationWithNegatedRightOperandInEval() throws Exception {
		assertEquals("eval() must concatenate a negated operand", "11", AWK.eval("1 !0"));
		assertEquals("eval() must continue the concatenation", "a1c", AWK.eval("\"a\" !\"\" \"c\""));
		assertEquals("eval() must concatenate negated fields", "a01", AWK.eval("$1 !$2 !$4", "a b c"));
		assertEquals("eval() must compare the concatenation", 1, AWK.eval("$1 !$4 == \"a1\"", "a b c"));
		assertEquals("eval() must keep !~ as one operator", 0, AWK.eval("$1 !~ $1", "a b c"));
	}

	@Test
	public void testNoIncDecOfParenthesizedExpression() throws Exception {
		String[] scripts = {
				// variables
				"BEGIN { i = 1; x = (i)++; print x, i }",
				"BEGIN { i = 1; x = (i)--; print x, i }",
				"BEGIN { i = 1; x = ++(i); print x, i }",
				"BEGIN { i = 1; x = --(i); print x, i }",
				"BEGIN { i = 1; (i)++; print i }",
				"BEGIN { i = 1; ++(i); print i }",
				"BEGIN { i = 1; x = (i) ++; print x, i }",
				"BEGIN { i = 1; x = ++ (i); print x, i }",
				"BEGIN { i = 1; x = ((i))++; print x, i }",
				"BEGIN { i = 1; x = -(i)++; print x, i }",
				"BEGIN { i = 1; x = !(i)++; print x, i }",
				// array elements
				"BEGIN { a[1] = 1; x = (a[1])++; print x, a[1] }",
				"BEGIN { a[1] = 1; x = (a[1])--; print x, a[1] }",
				"BEGIN { a[1] = 1; x = ++(a[1]); print x, a[1] }",
				"BEGIN { a[1] = 1; x = --(a[1]); print x, a[1] }",
				// fields: mawk accepts these, gawk does not
				"{ x = ($1)++; print x, $1 }",
				"{ x = ($1)--; print x, $1 }",
				"{ x = ++($1); print x, $1 }",
				"{ x = --($1); print x, $1 }",
				"{ x = ($(1))++; print x, $1 }",
				"{ x = $++(i); print x, i }",
				// ++ and -- that have no operand to apply to once the group is not one
				"BEGIN { i = 1; j = 5; x = (i)++(j); print x, i, j }",
				"BEGIN { i = 1; j = 5; x = (i)++ + j; print x, i, j }",
				"BEGIN { i = 1; j = 5; x = (i)++j++; print x, i, j }",
				"BEGIN { i = 1; x = (i)+++i; print x, i }",
				"BEGIN { i = 1; x = (i)---i; print x, i }",
				"BEGIN { i = 1; j = 2; x = i++ (j)++; print x, i, j }",
				// everywhere an expression is parsed
				"BEGIN { i = 1; print ++(i) }",
				"BEGIN { i = 1; print (i), (i)++ }",
				"BEGIN { i = 1; print((i)++) }",
				"BEGIN { i = 1; printf \"%s\\n\", (i)++ }",
				"BEGIN { i = 1; print length((i)++) }",
				"BEGIN { i = 1; a[(i)++] = 1 }",
				"BEGIN { i = 1; x = (i) ? (i)++ : 2 }",
				"BEGIN { i = 1; if ((i)++) print \"y\" }",
				"BEGIN { i = 1; while ((i)++ < 3); print i }",
				"BEGIN { for (i = 0; i < 2; (i)++) print i }",
				"BEGIN { i = 1; print \"a\" > \"/dev/stdout\" (i)++ }",
				"function f(v) { return (v)++ } BEGIN { print f(3) }",
				"(NR)++ { print \"p\" }" };
		for (String script : scripts) {
			AwkTestSupport.awkTest("A parenthesized expression cannot be incremented or decremented: " + script)
					.script(script)
					.stdin("3 4\n")
					.expectThrow(ParserException.class)
					.runAndAssert();
		}
	}

	@Test
	public void testIncDecAfterParenthesizedOperand() throws Exception {
		AwkTestSupport.awkTest("++ after a parenthesized operand is the pre-increment of the next operand")
				.script("BEGIN { i = 1; j = 5; x = (i)++j; print x, i, j }")
				.expectLines("16 1 6")
				.runAndAssert();
		AwkTestSupport.awkTest("-- after a parenthesized operand is the pre-decrement of the next operand")
				.script("BEGIN { i = 1; j = 5; x = (i)--j; print x, i, j }")
				.expectLines("14 1 4")
				.runAndAssert();
		AwkTestSupport.awkTest("Spaces do not attach ++ to the parenthesized operand before it")
				.script("BEGIN { i = 1; j = 5; x = (i) ++j; y = (i)++ j; print x, y, i, j }")
				.expectLines("16 17 1 7")
				.runAndAssert();
		AwkTestSupport.awkTest("++ after a parenthesized operand is the pre-increment of the next array element")
				.script("BEGIN { i = 1; a[1] = 5; x = (i)++a[1]; print x, i, a[1] }")
				.expectLines("16 1 6")
				.runAndAssert();
		AwkTestSupport.awkTest("++ after a parenthesized operand is the pre-increment of the next field")
				.script("{ i = 1; x = (i)++$1; print x, i, $0 }")
				.stdin("3 4\n")
				.expectLines("14 1 4 4")
				.runAndAssert();
		AwkTestSupport.awkTest("-- after a parenthesized operand is the pre-decrement of the next field")
				.script("{ i = 1; x = (i)--$1; print x, i, $0 }")
				.stdin("3 4\n")
				.expectLines("12 1 2 4")
				.runAndAssert();
		AwkTestSupport.awkTest("++ on the next line is not applied to the parenthesized operand either")
				.script("BEGIN { i = 1; x = (i)\n++i; print x, i }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("++ after print parentheses is the pre-increment of the next operand")
				.script("BEGIN { i = 1; j = 5; print (i)++j; print i, j }")
				.expectLines("16", "1 6")
				.runAndAssert();
	}

	@Test
	public void testNoAssignmentToParenthesizedExpression() throws Exception {
		String[] operators = { "=", "+=", "-=", "*=", "/=", "%=", "^=", "**=" };
		String[] templates = {
				// variables
				"BEGIN { x = 3; (x) OP 2; print x }",
				"BEGIN { x = 3; ((x)) OP 2; print x }",
				"BEGIN { x = 3; y = (x) OP 2; print x, y }",
				"BEGIN { x = 3; y = z = (x) OP 2; print x, y }",
				"BEGIN { x = 3; a[(x) OP 2] = 1; print x }",
				"BEGIN { x = 3; if ((x) OP 2) print x }",
				"function f(v) { (v) OP 9; return v } BEGIN { print f(3) }",
				// array elements
				"BEGIN { a[1] = 3; (a[1]) OP 2; print a[1] }",
				// fields: mawk accepts these, gawk does not
				"{ ($1) OP 2; print }",
				"{ ($(1)) OP 2; print }",
				// after print and printf
				"BEGIN { x = 3; print (x) OP 2; print x }",
				"BEGIN { a[1] = 3; print (a[1]) OP 2; print a[1] }",
				"{ print ($1) OP 2; print }",
				"BEGIN { x = 3; print 1, (x) OP 2; print x }",
				"BEGIN { x = 3; print((x) OP 2); print x }",
				"BEGIN { x = 3; print (x) OP 2, 1; print x }",
				"BEGIN { x = 3; print (x) OP 2 > \"/dev/stdout\" }",
				"BEGIN { x = 3; printf (x) OP 2; print x }",
				"BEGIN { x = 3; printf \"%s\\n\", (x) OP 2; print x }",
				"BEGIN { x = 3; printf(\"%s\\n\", (x) OP 2); print x }" };
		for (String template : templates) {
			for (String operator : operators) {
				String script = template.replace("OP", operator);
				AwkTestSupport.awkTest("A parenthesized expression cannot be assigned to: " + script)
						.script(script)
						.stdin("3 4\n")
						.expectThrow(ParserException.class)
						.runAndAssert();
			}
		}
	}

	@Test
	public void testParenthesesAroundLvalueOperations() throws Exception {
		AwkTestSupport.awkTest("An assignment can be parenthesized")
				.script("BEGIN { x = 3; y = (x = 2); (x += 5); print x, y }")
				.expectLines("7 2")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized assignment can be printed")
				.script("BEGIN { x = 3; print (x = 2); print (x ^= 2), x }")
				.expectLines("2", "4 4")
				.runAndAssert();
		AwkTestSupport.awkTest("An increment can be parenthesized")
				.script("BEGIN { i = 1; x = (i++); y = (++i); print x, y, i; print (i--), (--i) }")
				.expectLines("1 3 3", "3 1")
				.runAndAssert();
		AwkTestSupport.awkTest("An incremented field can be parenthesized")
				.script("{ x = ($1++); y = (++$2); print x, y, $0 }")
				.stdin("3 4\n")
				.expectLines("3 5 4 5")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized variable can be the right-hand side of an assignment")
				.script("BEGIN { x = 3; y = (x); y += (x); z = y = (x) + 1; print x, y, z }")
				.expectLines("3 4 4")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized variable can be the base of a power")
				.script("BEGIN { i = 2; x = (i)^2; print x }")
				.expectLines("4")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized variable can follow a post-increment")
				.script("BEGIN { i = 1; j = 2; x = i++(j); print x, i, j }")
				.expectLines("12 2 2")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized subscript does not prevent the increment of an array element")
				.script("BEGIN { i = 1; a[(i)]++; ++a[(i)]; print a[1] }")
				.expectLines("2")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized subscript does not prevent the assignment of an array element")
				.script("BEGIN { i = 1; a[(i)] = 7; a[(i)] += 1; print a[1] }")
				.expectLines("8")
				.runAndAssert();
		AwkTestSupport.awkTest("A field with a parenthesized number can be post-incremented")
				.script("{ i = 1; x = $(i)++; y = $(i)--; print x, y, $0 }")
				.stdin("3 4\n")
				.expectLines("3 4 3 4")
				.runAndAssert();
		AwkTestSupport.awkTest("A field with a parenthesized number can be pre-incremented")
				.script("{ i = 1; x = ++$(i); y = --$(2); print x, y, $0 }")
				.stdin("3 4\n")
				.expectLines("4 3 4 3")
				.runAndAssert();
		AwkTestSupport.awkTest("A field with a parenthesized number can be assigned")
				.script("{ i = 1; $(i) = 2; $(2) ^= 2; $(i) += 5; print }")
				.stdin("3 4\n")
				.expectLines("7 16")
				.runAndAssert();
		AwkTestSupport.awkTest("A field with a parenthesized number can be post-incremented and concatenated")
				.script("{ i = 1; x = $(i)++ $2; print x, $0 }")
				.stdin("3 4\n")
				.expectLines("34 4 4")
				.runAndAssert();
	}

	@Test
	public void testRegExpConstant() throws Exception {
		AwkTestSupport.awkTest("/\\\\/ must be supported")
				.script("/\\\\/ { printf \"success\" }")
				.stdin("a\\b")
				.expect("success")
				.runAndAssert();
		AwkTestSupport.awkTest("/\\// must be supported")
				.script("/\\// { printf \"success\" }")
				.stdin("a/b")
				.expect("success")
				.runAndAssert();
		AwkTestSupport.awkTest("/=1/ must be supported")
				.script("/=1/ { printf \"success\" }")
				.stdin("a=1\n1\n=")
				.expect("success")
				.runAndAssert();
		AwkTestSupport.awkTest("/\\057/ must be supported")
				.script("/\\057/ { printf \"success\" }")
				.stdin("a/b")
				.expect("success")
				.runAndAssert();
		AwkTestSupport.awkTest("Unfinished regexp by EOF must throw")
				.script("/unfinished { print $0 }")
				.expectThrow(LexerException.class)
				.runAndAssert();
		assertThrows("Unfinished regexp by EOL must throw", LexerException.class, () -> AWK.eval("/unfinished\n/"));
	}

	/**
	 * Asserts that a script is refused when it is compiled, not when it runs,
	 * with an error whose message contains the given text.
	 */
	private static void assertRefusedAtCompileTime(String description, String script, String message) throws Exception {
		AwkTestSupport.TestResult result = AwkTestSupport.awkTest(description)
				.script(script)
				.stdin("3 4")
				.expectThrow(RuntimeException.class)
				.run();
		result.assertExpected();
		Throwable thrown = result.thrownException();
		assertFalse(description + " must be refused at compile time", thrown instanceof AwkRuntimeException);
		assertTrue(description + ": " + thrown.getMessage(), thrown.getMessage().contains(message));
	}

	@Test
	public void testParenthesizedSubTargetIsRefused() throws Exception {
		// Issue #698: (x) is a value, which sub() and gsub() cannot change, as in gawk
		String message = "sub's 3rd argument must be either an id, an array reference, or an input field reference";
		assertRefusedAtCompileTime("sub on (x)", "BEGIN { x = \"abc\"; n = sub(/b/, \"X\", (x)); print n, x }", message);
		assertRefusedAtCompileTime("gsub on (x)", "BEGIN { x = \"abc\"; n = gsub(/b/, \"X\", (x)); print n, x }", message);
		assertRefusedAtCompileTime(
				"sub on ((x))",
				"BEGIN { x = \"abc\"; n = sub(/b/, \"X\", ((x))); print n, x }",
				message);
		assertRefusedAtCompileTime(
				"sub on (a[1])",
				"BEGIN { a[1] = \"abc\"; n = sub(/b/, \"X\", (a[1])); print n, a[1] }",
				message);
		assertRefusedAtCompileTime(
				"gsub on ((a[1]))",
				"BEGIN { a[1] = \"abc\"; n = gsub(/b/, \"X\", ((a[1]))); print n, a[1] }",
				message);
		assertRefusedAtCompileTime("sub on ($1)", "{ n = sub(/3/, \"X\", ($1)); print n, $0 }", message);
		assertRefusedAtCompileTime("gsub on ($0)", "{ n = gsub(/3/, \"X\", ($0)); print n, $0 }", message);
		assertRefusedAtCompileTime(
				"sub on (a) in a function",
				"function g(a) { return sub(/b/, \"X\", (a)) } BEGIN { print g(\"abc\") }",
				message);
	}

	@Test
	public void testUnparenthesizedSubTargetIsChanged() throws Exception {
		AwkTestSupport.awkTest("sub on a variable")
				.script("BEGIN { x = \"abc\"; n = sub(/b/, \"X\", x); print n, x }")
				.expectLines("1 aXc")
				.runAndAssert();
		AwkTestSupport.awkTest("gsub on an array element")
				.script("BEGIN { a[1] = \"abc\"; n = gsub(/b/, \"X\", a[1]); print n, a[1] }")
				.expectLines("1 aXc")
				.runAndAssert();
		AwkTestSupport.awkTest("sub on $(1)")
				.script("{ n = sub(/3/, \"X\", $(1)); print n, $0 }")
				.stdin("3 4")
				.expectLines("1 X 4")
				.runAndAssert();
		AwkTestSupport.awkTest("parenthesized regexp and replacement of sub")
				.script("BEGIN { x = \"abc\"; n = sub(\"b\", (\"X\"), x); print n, x }")
				.expectLines("1 aXc")
				.runAndAssert();
		AwkTestSupport.awkTest("gensub on (x), whose target is a value")
				.script("BEGIN { x = \"abc\"; print gensub(/b/, \"X\", 1, (x)), x }")
				.expectLines("aXc abc")
				.runAndAssert();
	}

	@Test
	public void testParenthesizedSplitArrayIsRefused() throws Exception {
		// Issue #698: (arr) is a value, not an array
		String message = "split needs an array or subarray reference as its 2nd argument";
		assertRefusedAtCompileTime("split into (arr)", "BEGIN { n = split(\"a b\", (arr)); print n, arr[1] }", message);
		assertRefusedAtCompileTime(
				"split into (arr) with a separator",
				"BEGIN { n = split(\"a b\", (arr), \" \"); print n, arr[1] }",
				message);
		assertRefusedAtCompileTime("split into ((arr))", "BEGIN { n = split(\"a b\", ((arr))); print n, arr[1] }", message);
		assertRefusedAtCompileTime("split into ($1)", "{ n = split(\"a b\", ($1)); print n }", message);
		AwkTestSupport.awkTest("patsplit into (arr)")
				.script("BEGIN { n = patsplit(\"a b\", (arr), /[a-z]/); print n, arr[1] }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testParenthesizedSubarrayIsSplit() throws Exception {
		// Like in gawk, (arr[1]) evaluates to the subarray arr[1]
		AwkTestSupport.awkTest("split into (arr[1])")
				.script("BEGIN { n = split(\"a b\", (arr[1])); print n, arr[1][2] }")
				.expectLines("2 b")
				.runAndAssert();
		AwkTestSupport.awkTest("patsplit into (arr[1])")
				.script("BEGIN { n = patsplit(\"a b\", (arr[1]), /[a-z]/); print n, arr[1][2] }")
				.expectLines("2 b")
				.runAndAssert();
		AwkTestSupport.awkTest("split into a parenthesized expression list element")
				.script("BEGIN { n = split((\"a b\"), arr, (\" \")); print n, arr[2] }")
				.expectLines("2 b")
				.runAndAssert();
	}

	@Test
	public void testParenthesizedArrayArgumentFailsAtRunTime() throws Exception {
		// Issue #698: like in gawk, (arr) is a scalar value, so an array fails when
		// the script runs
		AwkTestSupport.awkTest("length((arr))")
				.script("BEGIN { arr[1]; print length((arr)) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("length((ENVIRON))")
				.script("BEGIN { print length((ENVIRON)) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("asort((arr))")
				.script("BEGIN { arr[2] = \"b\"; arr[1] = \"a\"; n = asort((arr)); print n, arr[1] }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("asort into (dest)")
				.script("BEGIN { a[\"x\"] = 1; n = asort(a, (dest)); print n, dest[1] }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("f((arr)) with an array")
				.script("function f(a) { return length(a) } BEGIN { arr[1]; arr[2]; print f((arr)) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("f((arr)) filling the array")
				.script("function f(a) { a[1] = 5 } BEGIN { f((arr)); print arr[1] }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("@fn((arr)) filling the array")
				.script("function f(a) { a[1] = 5 } BEGIN { fn = \"f\"; @fn((arr)); print arr[1] }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("f((arr)) as an extra argument")
				.script("function f() { return 1 } BEGIN { arr[1]; f((arr)); print \"after\" }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("typeof((arr))")
				.script("BEGIN { arr[1]; print typeof((arr)) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("isarray((arr))")
				.script("BEGIN { arr[1]; print isarray((arr)) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("f((a)) with an array parameter")
				.script(
						"function g(a) { return f((a)) } function f(b) { return length(b) } " + "BEGIN { arr[1]; print g(arr) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testParenthesizedScalarArgumentIsPassed() throws Exception {
		AwkTestSupport.awkTest("f((x)) with a scalar")
				.script("function f(a) { return a + 1 } BEGIN { x = 4; print f((x)), f(((x))) }")
				.expectLines("5 5")
				.runAndAssert();
		AwkTestSupport.awkTest("@fn((x)) with a scalar")
				.script("function f(a) { return a + 1 } BEGIN { x = 4; fn = \"f\"; print @fn((x)) }")
				.expectLines("5")
				.runAndAssert();
		AwkTestSupport.awkTest("f((x)) changes no variable")
				.script("function f(a) { a = 1 } BEGIN { x = 4; f((x)); print x }")
				.expectLines("4")
				.runAndAssert();
		AwkTestSupport.awkTest("f((y)) with an untyped variable")
				.script("function f(a) { return typeof(a) } " + "BEGIN { print f(x), f((y)); print typeof(x), typeof(y) }")
				.expectLines("untyped unassigned", "untyped unassigned")
				.runAndAssert();
		AwkTestSupport.awkTest("length of parenthesized scalars")
				.script("BEGIN { x = \"abc\"; $0 = \"a bc\"; print length((x)), length(((x))), length(($2)) }")
				.expectLines("3 3 2")
				.runAndAssert();
		AwkTestSupport.awkTest("typeof() and isarray() of parenthesized variables")
				.script(
						"BEGIN { n = 1; arr[1][1]; print typeof((x)), typeof(x), typeof((n)), isarray((n)), "
								+ "typeof((arr[1])), isarray((arr[1])) }")
				.expectLines("unassigned unassigned number 0 array 1")
				.runAndAssert();
		AwkTestSupport.awkTest("f((x)) as an extra argument with a scalar")
				.script("function f() { return 1 } BEGIN { x = 1; f((x)); print \"after\" }")
				.expectLines("after")
				.runAndAssert();
		AwkTestSupport.awkTest("length((arr)) with an untyped variable")
				.script("BEGIN { print length((arr)) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("length((arr)) that does not run")
				.script("BEGIN { if (0) { arr[1]; print length((arr)) }; print \"ok\" }")
				.expectLines("ok")
				.runAndAssert();
		AwkTestSupport.awkTest("f((arr[1])) with a subarray")
				.script(
						"function f(a) { return length(a) } "
								+ "BEGIN { arr[1][1]; arr[1][2]; print f((arr[1])), length((arr[1])) }")
				.expectLines("2 2")
				.runAndAssert();
	}

	@Test
	public void testAssignmentAsRightOperandOfComparisonAndMatch() throws Exception {
		AwkTestSupport.awkTest("An assignment can be the right operand of <")
				.script("BEGIN { x = 3; z = 1 < x = 2; print z, x }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the right operand of <=")
				.script("BEGIN { x = 3; z = 1 <= x = 2; print z, x }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the right operand of >")
				.script("BEGIN { x = 3; z = 1 > x = 2; print z, x }")
				.expectLines("0 2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the right operand of >=")
				.script("BEGIN { x = 3; z = 1 >= x = 2; print z, x }")
				.expectLines("0 2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the right operand of ==")
				.script("BEGIN { x = 3; z = 1 == x = 2; print z, x }")
				.expectLines("0 2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the right operand of !=")
				.script("BEGIN { x = 3; z = 1 != x = 2; print z, x }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the right operand of ~")
				.script("BEGIN { x = 3; z = \"a\" ~ x = \"a\"; print z, x }")
				.expectLines("1 a")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the right operand of !~")
				.script("BEGIN { x = 3; z = \"a\" !~ x = \"a\"; print z, x }")
				.expectLines("0 a")
				.runAndAssert();
		AwkTestSupport.awkTest("A compound assignment can be the right operand of a comparison")
				.script("BEGIN { x = 3; z = 1 < x += 2; print z, x }")
				.expectLines("1 5")
				.runAndAssert();
		AwkTestSupport.awkTest("The right-hand side of the assignment is the rest of the expression")
				.script("BEGIN { x = 3; z = 1 < x = 2 < 5; print z, x }")
				.expectLines("0 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison can be the left operand of a match whose right operand is an assignment")
				.script("BEGIN { z = 1 < 2 ~ x = 1; print z, x }")
				.expectLines("1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison whose right operand is an assignment can be the right operand of a match")
				.script("BEGIN { z = \"a\" ~ 1 < x = 2; print z, x }")
				.expectLines("0 2")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized comparison can be the left operand of a comparison with an assignment")
				.script("BEGIN { z = (1 < 2) < x = 2; print z, x }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison with an assignment inside parentheses can follow print")
				.script("BEGIN { x = 3; print (1 > x = 2); print x }")
				.expectLines("0", "2")
				.runAndAssert();
	}

	@Test
	public void testAssignmentAsRightOperandOfLogicalOperators() throws Exception {
		AwkTestSupport.awkTest("An assignment can be the right operand of &&")
				.script("BEGIN { x = 3; z = 1 && x = 2; print z, x }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("The assignment on the right of && is skipped when the left operand is false")
				.script("BEGIN { x = 3; z = 0 && x = 2; print z, x }")
				.expectLines("0 3")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the right operand of ||")
				.script("BEGIN { x = 3; z = 0 || x = 2; print z, x }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("The assignment on the right of || is skipped when the left operand is true")
				.script("BEGIN { x = 3; z = 1 || x = 2; print z, x }")
				.expectLines("1 3")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can follow an in expression and &&")
				.script("BEGIN { a[2]; z = 2 in a && x = 7; print z, x }")
				.expectLines("1 7")
				.runAndAssert();
		AwkTestSupport.awkTest("A compound assignment can be the right operand of &&")
				.script("BEGIN { x = 3; z = 1 && x ^= 2; print z, x }")
				.expectLines("1 9")
				.runAndAssert();
		AwkTestSupport.awkTest("An array element can be assigned on the right of &&")
				.script("BEGIN { z = 1 && a[1] = 2; print z, a[1] }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("A field can be assigned on the right of &&")
				.script("{ z = 1 && $1 = 9; print z, $0 }")
				.stdin("3 4\n")
				.expectLines("1 9 4")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment on the right of && can be an if condition")
				.script("BEGIN { x = 3; if (1 && x = 2) print x }")
				.expectLines("2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment on the right of && can be printed")
				.script("BEGIN { x = 3; print 1 && x = 2; print x }")
				.expectLines("1", "2")
				.runAndAssert();
		AwkTestSupport.awkTest("> after an assignment on the right of && is a redirection in print")
				.script("BEGIN { print 1 && x = 2 > \"/dev/stdout\"; print x }")
				.expectLines("1", "2")
				.runAndAssert();
		AwkTestSupport.awkTest("A comma after an assignment on the right of && separates print arguments")
				.script("BEGIN { print 1 && x = 2, 5; print x }")
				.expectLines("1 5", "2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment on the right of && can be parenthesized")
				.script("BEGIN { x = 3; z = (1 && x = 2); print z, x }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment on the right of && can be assigned")
				.script("BEGIN { x = 3; z = y = 1 && x = 2; print z, y, x }")
				.expectLines("1 1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("The right-hand side of the assignment on the right of && is the rest of the expression")
				.script("BEGIN { x = 3; z = 1 && x = 0 || 5; print z, x }")
				.expectLines("1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("|| still has a lower precedence than && before an assignment")
				.script("BEGIN { z = 0 && 1 || x = 3; print z, x }")
				.expectLines("1 3")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment can be the right operand of the second &&")
				.script("BEGIN { z = 1 && x = 2 && y = 3; print z, x, y }")
				.expectLines("1 1 3")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment on the right of && can be a subscript")
				.script("BEGIN { a[1 && x = 2] = 5; for (k in a) print k, x }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment on the right of && can be part of a subscript group")
				.script("BEGIN { a[1, 0] = 1; if ((1 && x = 1, 0) in a) print \"in\", x }")
				.expectLines("in 1")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment on the right of && can be a function argument")
				.script("function f(v) { return v } BEGIN { print f(1 && x = 2), x }")
				.expectLines("1 2")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment on the right of && can start a for loop")
				.script("BEGIN { for (k = 1 && x = 2; k < 2; k++) print k, x }")
				.expectLines("1 2")
				.runAndAssert();
	}

	@Test
	public void testAssignmentInTernaryBranches() throws Exception {
		AwkTestSupport.awkTest("Each branch of ?: can be an assignment")
				.script("BEGIN { c = 1; c ? a = 1 : b = 2; print a \"-\" b; c = 0; c ? d = 1 : e = 2; print d \"-\" e }")
				.expectLines("1-", "-2")
				.runAndAssert();
		AwkTestSupport.awkTest("The false branch of ?: is an assignment, not the whole ?: expression")
				.script("BEGIN { x = 3; z = 1 ? x : y = 2; print z, x, \"[\" y \"]\"; z = 0 ? x : y = 2; print z, x, y }")
				.expectLines("3 3 []", "2 3 2")
				.runAndAssert();
		AwkTestSupport.awkTest("The true branch of ?: can be an assignment")
				.script("BEGIN { x = 3; z = 1 ? y = 2 : x; print z, x, y }")
				.expectLines("2 3 2")
				.runAndAssert();
		AwkTestSupport.awkTest("Both branches of ?: can be assignments")
				.script("BEGIN { x = 3; z = 1 ? x = 5 : y = 2; print z, x, \"[\" y \"]\" }")
				.expectLines("5 5 []")
				.runAndAssert();
		AwkTestSupport.awkTest("The assignment in the true branch takes a nested ?:")
				.script("BEGIN { z = 1 ? b = 0 ? 5 : 6 : 7; print z, b }")
				.expectLines("6 6")
				.runAndAssert();
		AwkTestSupport.awkTest("A nested ?: in the false branch can hold assignments")
				.script("BEGIN { z = 0 ? a : 1 ? b = 1 : c = 2; print z, b, \"[\" c \"]\" }")
				.expectLines("1 1 []")
				.runAndAssert();
		AwkTestSupport.awkTest("An assignment on the right of && can be the condition of ?:")
				.script("BEGIN { z = 1 && x = 2 ? 3 : 4; print z, x }")
				.expectLines("1 3")
				.runAndAssert();
		AwkTestSupport.awkTest("A ?: whose false branch is an assignment can be a subscript group member")
				.script("BEGIN { a[3]; if ((0 ? 1 : x = 3) in a) print \"in\", x }")
				.expectLines("in 3")
				.runAndAssert();
		AwkTestSupport.awkTest("A branch of ?: after a parenthesized print argument can be an assignment")
				.script("BEGIN { x = 3; print (1) ? x = 5 : 2; print x }")
				.expectLines("5", "5")
				.runAndAssert();
		AwkTestSupport.awkTest("A branch of ?: after a parenthesized printf argument can be an assignment")
				.script("BEGIN { printf (0) ? \"a\\n\" : y = \"b\\n\"; printf y }")
				.expectLines("b", "b")
				.runAndAssert();
	}

	@Test
	public void testAssignmentAsOperandInExpressionToEvaluate() throws Exception {
		assertEquals("An expression to evaluate can hold an assignment on the right of &&", 1, AWK.eval("1 && x = 2"));
		assertEquals("An expression to evaluate can hold an assignment in a branch of ?:", 2L, AWK.eval("0 ? 1 : x = 2"));
	}

	@Test
	public void testAssignmentRefusedAfterOtherOperators() throws Exception {
		String[] refused = {
				"1 + x = 2",
				"1 - x = 2",
				"1 * x = 2",
				"2 ^ x = 2",
				"\"a\" x = 2",
				"!x = 2",
				"-x = 2",
				"1 in x = 2",
				"1 && 2 + x = 2",
				"1 && !x = 2",
				"1 && 2 x = 2",
				"1 && x++ = 2",
				"1 && 1 in x = 2",
				"1 < x y = 2",
				"1 < 2 < x = 2",
				"1 < x = 2 < 3 < 4",
				"1 == 2 != x = 1",
				"1 && (x) = 2",
				"1 < (x) = 2",
				"1 ? (x) = 2 : 3",
				"0 ? 3 : (x) = 2",
				"1 ? x + 1 = 2 : 3",
				"1 ? 3 : x + 1 = 2" };
		for (String expression : refused) {
			AwkTestSupport.awkTest("An assignment is refused in z = " + expression)
					.script("BEGIN { z = " + expression + "; print z, x }")
					.expectThrow(RuntimeException.class)
					.runAndAssert();
		}
	}

	@Test
	public void testComparisonsAreNotAssociative() throws Exception {
		String[] refused = {
				"1 < 2 < 3",
				"3 > 2 > 1",
				"3 >= 2 >= 1",
				"1 <= 2 <= 3",
				"1 == 1 == 1",
				"2 == 2 != 0",
				"1 < 2 == 1",
				"\"a\" ~ 1 < 2 < 3",
				"\"x\" in a < 2 < 3" };
		for (String expression : refused) {
			AwkTestSupport.awkTest("A chain of comparisons is refused (#709): " + expression)
					.script("BEGIN { x = " + expression + "; print x }")
					.expectThrow(ParserException.class)
					.runAndAssert();
		}
		AwkTestSupport.awkTest("A chain of comparisons is refused in a condition (#709)")
				.script("BEGIN { if (1 < 2 < 3) print \"yes\"; else print \"no\" }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("Parentheses group a chain of comparisons either way (#709)")
				.script("BEGIN { print (1 < 2) < 3, 1 < (2 < 3), (2 == 2) != 0 }")
				.expectLines("1 0 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison next to a match is not a chain (#709)")
				.script("BEGIN { print 1 < 2 ~ 1, \"1\" ~ 1 < 2 }")
				.expectLines("1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison after a redirected print is not a chain (#709)")
				.script("BEGIN { print 1 < 2 > \"/dev/stdout\" }")
				.expectLines("1")
				.runAndAssert();
	}

	@Test
	public void testMatchesGroupToTheLeft() throws Exception {
		AwkTestSupport.awkTest("A chain of matches is grouped to the left (#710)")
				.script(
						"BEGIN { print \"a\" ~ \"a\" ~ 1, \"a\" ~ \"b\" ~ 0, \"a\" ~ \"a\" !~ 0, "
								+ "\"ab\" ~ \"b\" ~ \"^1$\", \"a\" !~ \"b\" ~ 1 }")
				.expectLines("1 1 1 1 1")
				.runAndAssert();
		AwkTestSupport.awkTest("Parentheses group a chain of matches either way (#710)")
				.script("BEGIN { print (\"a\" ~ \"a\") ~ 1, \"a\" ~ (\"a\" ~ 1) }")
				.expectLines("1 0")
				.runAndAssert();
		AwkTestSupport.awkTest("The right operand of the second match of a chain can be an assignment (#710)")
				.script("BEGIN { z = \"a\" ~ \"a\" ~ x = 1; print z, x }")
				.expectLines("1 1")
				.runAndAssert();
	}

	@Test
	public void testDeleteParenthesizedArrayName() throws Exception {
		AwkTestSupport.awkTest("delete(a) deletes the whole array")
				.script("BEGIN { a[1] = 5; delete(a); print length(a) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("delete (a) with a space deletes the whole array")
				.script("BEGIN { a[1] = 5; delete (a); print length(a) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("delete<TAB>(a) deletes the whole array")
				.script("BEGIN { a[1] = 5; delete\t(a); print length(a) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("delete (a) as the body of an if")
				.script("BEGIN { a[1] = 5; if (1) delete (a); print length(a) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("delete (arr) on an array parameter")
				.script("function f(arr) { delete (arr) } BEGIN { a[1] = 5; f(a); print length(a) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("delete (a) as the increment of a for loop")
				.script("BEGIN { a[1] = 5; for (i = 0; i < 1; delete (a)) i++; print length(a) }")
				.expectLines("0")
				.runAndAssert();
	}

	@Test
	public void testDeleteParenthesesTakeOnlyAnArrayName() throws Exception {
		AwkTestSupport.awkTest("delete(a[1]) is refused")
				.script("BEGIN { a[1] = 5; a[2] = 6; delete(a[1]); print length(a) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("delete (a[1]) is refused")
				.script("BEGIN { a[1] = 5; a[2] = 6; delete (a[1]); print length(a) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("delete(a[1]) is refused as the increment of a for loop")
				.script("BEGIN { a[1] = 5; for (i = 0; i < 1; delete(a[1])) i++; print length(a) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("delete ((a)) is refused")
				.script("BEGIN { a[1] = 5; delete ((a)); print length(a) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("delete (a)[1] is refused")
				.script("BEGIN { a[1] = 5; delete (a)[1]; print length(a) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("delete (f(a)) is refused")
				.script("function f(x) { return x } BEGIN { a[1] = 5; delete (f(a)); print length(a) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("delete () is refused")
				.script("BEGIN { a[1] = 5; delete (); print length(a) }")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void testDeleteWithoutParentheses() throws Exception {
		AwkTestSupport.awkTest("delete a deletes the whole array")
				.script("BEGIN { a[1] = 5; delete a; print length(a) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("delete a[1] deletes one element")
				.script("BEGIN { a[1] = 5; a[2] = 6; delete a[1]; print length(a) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("delete a[(1)] deletes one element")
				.script("BEGIN { a[1] = 5; a[2] = 6; delete a[(1)]; print length(a) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("delete a[1,2] deletes one element")
				.script("BEGIN { a[1,2] = 5; a[2] = 6; delete a[1,2]; print length(a) }")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("delete a as the increment of a for loop")
				.script("BEGIN { a[1] = 5; for (i = 0; i < 1; delete a) i++; print length(a) }")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("delete a[1] as the increment of a for loop")
				.script("BEGIN { a[1] = 5; a[2] = 6; for (i = 0; i < 1; delete a[1]) i++; print length(a) }")
				.expectLines("1")
				.runAndAssert();
	}
}
