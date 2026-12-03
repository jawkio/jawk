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
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.junit.Test;
import io.jawk.backend.AVM;
import io.jawk.frontend.ast.ParserException;
import io.jawk.jrt.AwkRuntimeException;
import io.jawk.jrt.AppendableAwkSink;
import io.jawk.jrt.AwkSink;
import io.jawk.jrt.InputSource;
import io.jawk.jrt.OutputStreamAwkSink;
import io.jawk.util.AwkSettings;
import io.jawk.Cli;
import io.jawk.AwkSandboxException;
import io.jawk.SandboxedAwk;

public class AwkTest {

	private static final boolean IS_WINDOWS = (System.getProperty("os.name").contains("Windows"));

	@SafeVarargs
	static <T> T[] array(T... vals) {
		return vals;
	}

	static String[] monotoneArray(final String val, final int num) {
		return Collections.nCopies(num, val).toArray(new String[num]);
	}

	static File classpathFile(final Class<?> c, String path) {
		final URL resource = c.getResource(path);
		try {
			final File relative = resource == null ? new File(path) : Paths.get(resource.toURI()).toFile();
			return relative.getAbsoluteFile();
		} catch (final URISyntaxException e) {
			throw new IllegalStateException("Illegal URL " + resource, e);
		}
	}

	static String pathTo(String name) throws IOException {
		final File file = classpathFile(AwkTest.class, name);
		if (!file.exists())
			throw new FileNotFoundException(file.toString());
		return file.getPath();
	}

	private static final Awk AWK = new Awk();

	/**
	 * Tests the program
	 *
	 * <pre>
	 * $ awk 1 /dev/null
	 * </pre>
	 *
	 * @see <a href="http://www.gnu.org/software/gawk/manual/gawk.html#Names>A Rose by Any Other Name</a>
	 */
	@Test
	public void test1() throws Exception {
		final String devnull = IS_WINDOWS ? pathTo("empty.txt") : "/dev/null";
		AwkTestSupport.cliTest("awk 1 /dev/null").script("1").operand(devnull).runAndAssert();
	}

	/**
	 * Tests the program
	 *
	 * <pre>
	 * $ awk 'BEGIN { print "Don\47t Panic!" }'
	 * </pre>
	 *
	 * @see <a href="http://www.gnu.org/software/gawk/manual/gawk.html#Read-Terminal">Running awk Without Input Files</a>
	 */
	@Test
	public void testDontPanic() throws Exception {
		AwkTestSupport.cliTest("print don't panic")
				.script("BEGIN { print \"Don\\47t Panic!\" }")
				.expectLines("Don't Panic!")
				.runAndAssert();
	}

	/**
	 * Tests the program
	 *
	 * <pre>
	 * $ awk -f advice.awk
	 * </pre>
	 *
	 * It should output
	 *
	 * <pre>
	 * Don't Panic!
	 * </pre>
	 *
	 * @see <a href="http://www.gnu.org/software/gawk/manual/gawk.html#Read-Terminal>Running awk Without Input Files</a>
	 */
	@Test
	public void testDontPanicAdvice() throws Exception {
		AwkTestSupport.cliTest("advice.awk script")
				.argument("-f", pathTo("advice.awk"))
				.expectLines("Don't Panic!")
				.runAndAssert();
	}

	/**
	 * Tests the program
	 *
	 * <pre>
	 * awk '/li/ { print $0 }' mail-list
	 * </pre>
	 *
	 * It should output 4 records containing the string "li".
	 *
	 * @see <a href="http://www.gnu.org/software/gawk/manual/gawk.html#Very-Simple>Some Simple Examples</a>
	 */
	@Test
	public void testMailListLiList() throws Exception {
		AwkTestSupport.cliTest("mail-list li filter")
				.script("/li/ {print $0}")
				.operand(pathTo("mail-list"))
				.expectLines(
						"Amelia       555-5553     amelia.zodiacusque@gmail.com    F",
						"Broderick    555-0542     broderick.aliquotiens@yahoo.com R",
						"Julie        555-6699     julie.perscrutabor@skeeve.com   F",
						"Samuel       555-3430     samuel.lanceolis@shu.edu        A")
				.runAndAssert();
	}

	/**
	 * @see <a hef="http://www.gnu.org/software/gawk/manual/gawk.html#Two-Rules">Two Rules</a>
	 */
	@Test
	public void testTwoRules() throws Exception {
		AwkTestSupport.cliTest("two-rule filter")
				.script("/12/ {print $0} /21/ {print $0}")
				.operand(pathTo("mail-list"), pathTo("inventory-shipped"))
				.expectLines(
						"Anthony      555-3412     anthony.asserturo@hotmail.com   A",
						"Camilla      555-2912     camilla.infusarum@skynet.be     R",
						"Fabius       555-1234     fabius.undevicesimus@ucb.edu    F",
						"Jean-Paul    555-2127     jeanpaul.campanorum@nyu.edu     R",
						"Jean-Paul    555-2127     jeanpaul.campanorum@nyu.edu     R",
						"Jan  21  36  64 620",
						"Apr  21  70  74 514")
				.runAndAssert();
	}

	@Test
	public void testEmptyPattern() throws Exception {
		AwkTestSupport.cliTest("empty pattern")
				.script("//")
				.operand(pathTo("inventory-shipped"))
				.expectLines(
						"Jan  13  25  15 115",
						"Feb  15  32  24 226",
						"Mar  15  24  34 228",
						"Apr  31  52  63 420",
						"May  16  34  29 208",
						"Jun  31  42  75 492",
						"Jul  24  34  67 436",
						"Aug  15  34  47 316",
						"Sep  13  55  37 277",
						"Oct  29  54  68 525",
						"Nov  20  87  82 577",
						"Dec  17  35  61 401",
						"",
						"Jan  21  36  64 620",
						"Feb  26  58  80 652",
						"Mar  24  75  70 495",
						"Apr  21  70  74 514")
				.runAndAssert();
	}

	@Test
	public void testUninitializedVarible() throws Exception {
		AwkTestSupport.cliTest("uninitialized variable prints message")
				.script("//{ if (v == 0) {print \"uninitialize variable\"} else {print}}")
				.operand(pathTo("inventory-shipped"))
				.expectLines(monotoneArray("uninitialize variable", 17))
				.runAndAssert();
	}

	@Test
	public void testUninitializedVarible2() throws Exception {
		AwkTestSupport.cliTest("initialized variable prints record")
				.script("//{ v = 1; if (v == 0) {print \"uninitialize variable\"} else {print}}")
				.operand(pathTo("inventory-shipped"))
				.expectLines(
						"Jan  13  25  15 115",
						"Feb  15  32  24 226",
						"Mar  15  24  34 228",
						"Apr  31  52  63 420",
						"May  16  34  29 208",
						"Jun  31  42  75 492",
						"Jul  24  34  67 436",
						"Aug  15  34  47 316",
						"Sep  13  55  37 277",
						"Oct  29  54  68 525",
						"Nov  20  87  82 577",
						"Dec  17  35  61 401",
						"",
						"Jan  21  36  64 620",
						"Feb  26  58  80 652",
						"Mar  24  75  70 495",
						"Apr  21  70  74 514")
				.runAndAssert();
	}

	@Test
	public void testArrayStringKey() throws Exception {
		AwkTestSupport.cliTest("array string key")
				.script("//{i=1; j=\"1\"; v[i] = 100; print v[i] v[j];}")
				.operand(pathTo("inventory-shipped"))
				.expectLines(monotoneArray("100100", 17))
				.runAndAssert();
	}

	@Test
	public void testArrayStringKey2() throws Exception {
		AwkTestSupport.cliTest("array string key via j")
				.script("//{i=1; j=\"1\"; v[j] = 100; print v[i] v[j];}")
				.operand(pathTo("inventory-shipped"))
				.expectLines(monotoneArray("100100", 17))
				.runAndAssert();
	}

	@Test
	public void testNot() throws Exception {
		assertEquals("!0 must return 1", 1, AWK.eval("!0"));
		assertEquals("!1 must return 0", 0, AWK.eval("!1"));
		assertEquals("!0.0 must return 1", 1, AWK.eval("!0.0"));
		assertEquals("!0.1 must return 0", 0, AWK.eval("!0.1"));
		assertEquals("!2^31 must return 0", 0, AWK.eval("!2^31"));
		assertEquals("!2^33 must return 0", 0, AWK.eval("!2^33"));
		assertEquals("!\"\" must return 1", 1, AWK.eval("!\"\""));
		assertEquals("!\"a\" must return 0", 0, AWK.eval("!\"a\""));
		assertEquals("!uninitialized must return true", 1, AWK.eval("!uninitialized"));
	}

	@Test
	public void testExit() throws Exception {
		AwkTestSupport.awkTest("exit with code").script("BEGIN { exit 17 }").stdin("").expectExit(17).runAndAssert();

		AwkTestSupport.awkTest("exit in BEGIN prevents rules")
				.script("BEGIN { exit 0 }\n{ print $0 }")
				.stdin("failure")
				.expect("")
				.runAndAssert();

		AwkTestSupport.awkTest("exit jumps to END")
				.script("BEGIN { exit 0 ; printf \"failure\" }\nEND { printf \"success\" }")
				.stdin("")
				.expect("success")
				.runAndAssert();

		AwkTestSupport.awkTest("exit in END stops immediately")
				.script("END { printf \"success\" ; exit 0 ; printf \"failure\" }")
				.stdin("")
				.expect("success")
				.runAndAssert();

		AwkTestSupport.awkTest("exit without code")
				.script("BEGIN { exit }\n{ print $0 }")
				.stdin("failure")
				.expect("")
				.runAndAssert();

		AwkTestSupport.awkTest("exit retains previous code")
				.script("BEGIN { exit 2 }\nEND { exit }")
				.stdin("")
				.expectExit(2)
				.runAndAssert();
	}

	@Test
	public void testRanges() throws Exception {
		String input = "aa\nbb\ncc\ndd\nee\naa\nbb\ncc\ndd\nee";
		AwkTestSupport.awkTest("range of regexp")
				.script("/b/, /d/")
				.stdin(input)
				.expect("bb\ncc\ndd\nbb\ncc\ndd\n")
				.runAndAssert();

		AwkTestSupport.awkTest("range of conditions")
				.script("NR == 2, NR == 4")
				.stdin(input)
				.expect("bb\ncc\ndd\n")
				.runAndAssert();

		AwkTestSupport.awkTest("non matching start range").script("/zz/, /cc/").stdin(input).expect("").runAndAssert();

		AwkTestSupport.awkTest("non matching end range")
				.script("/cc/, /zz/")
				.stdin(input)
				.expect("cc\ndd\nee\naa\nbb\ncc\ndd\nee\n")
				.runAndAssert();

		AwkTestSupport.awkTest("mixed range").script("NR == 2, /d/").stdin(input).expect("bb\ncc\ndd\n").runAndAssert();

		AwkTestSupport.awkTest("invalid range")
				.script("/a/, /b/, NR == 4")
				.stdin(input)
				.expectThrow(ParserException.class)
				.runAndAssert();

		AwkTestSupport.awkTest("enter and leave range").script("/b/, /b/").stdin(input).expect("bb\nbb\n").runAndAssert();

		AwkTestSupport.awkTest("range comma precedence")
				.script("/b/, /d/ || /c/")
				.stdin(input)
				.expect("bb\ncc\nbb\ncc\n")
				.runAndAssert();

		String numbers = "1\n2\n3\n4\n5\n6\n7\n8\n9\n10";

		// The end condition must not be evaluated until the range starts matching,
		// and the start condition must not be evaluated while within the range
		// (https://github.com/jawkio/jawk/issues/115)
		AwkTestSupport.awkTest("range with side effects")
				.script("a++ == 2, a++ == 5")
				.stdin(numbers)
				.expect("3\n4\n5\n")
				.runAndAssert();

		AwkTestSupport.awkTest("range end side effect on start record")
				.script("NR == 2, b++ == 2 { print $0, b }")
				.stdin(numbers)
				.expect("2 1\n3 2\n4 3\n")
				.runAndAssert();

		AwkTestSupport.awkTest("multiple independent ranges")
				.script("NR == 2, NR == 3 { print \"r1\", $0 } NR == 3, NR == 4 { print \"r2\", $0 }")
				.stdin(numbers)
				.expect("r1 2\nr1 3\nr2 3\nr2 4\n")
				.runAndAssert();
	}

	@Test
	public void testDavideBrini() throws Exception {
		AwkTestSupport.awkTest("Davide Brini signature")
				.script(
						"BEGIN{O=\"~\"~\"~\";o=\"==\"==\"==\";o+=+o;x=O\"\"O;while(X++<=x+o+o){c=c\"%c\";}"
								+ "printf c,(x-O)*(x-O),x*(x-o)-o,x*(x-O)+x-O-o,+x*(x-O)-x+o,X*(o*o+O)+x-O,"
								+ "X*(X-x)-o*o,(x+X)*o*o+o,x*(X-x)-O-O,x-O+(O+o+X+x)*(o+O),X*X-X*(x-O)-x+O,"
								+ "O+X*(o*(o+O)+O),+x+O+X*o,x*(x-o),(o+X+x)*o*o-(x-O-O),O+(X-x)*(X+O),x-O}")
				.expect("dave_br@gmx.com\n")
				.runAndAssert();
	}

	@Test
	public void testIncDec() throws Exception {
		AwkTestSupport.awkTest("pre increment outputs 2").script("BEGIN { a = 1; printf ++a }").expect("2").runAndAssert();

		AwkTestSupport.awkTest("post increment twice")
				.script("BEGIN { a = 1; printf a++ ; printf a++; }")
				.expect("12")
				.runAndAssert();

		AwkTestSupport.awkTest("pre decrement outputs 0").script("BEGIN { a = 1; printf --a }").expect("0").runAndAssert();

		AwkTestSupport.awkTest("post decrement twice")
				.script("BEGIN { a = 1; printf a-- ; printf a--; }")
				.expect("10")
				.runAndAssert();

		AwkTestSupport.awkTest("pre increment uninitialized").script("BEGIN { printf ++a }").expect("1").runAndAssert();

		AwkTestSupport.awkTest("post increment uninitialized twice")
				.script("BEGIN { printf a++ ; printf a++; }")
				.expect("01")
				.runAndAssert();
	}

	@Test
	public void testPrintfC() throws Exception {
		assertEquals("A", AWK.eval("sprintf(\"%c\", 65)"));
	}

	@Test
	public void testConcatenationLeftAssociativity() throws Exception {
		assertEquals("Concatenated elements must be eval'ed from left to right", "0123", AWK.eval("a++ a++ a++ a++"));
	}

	@Test
	public void testFunctionArgumentsLeftAssociativity() throws Exception {
		AwkTestSupport.awkTest("function arguments left to right")
				.script("BEGIN { print a++, a++, a++, a++ }")
				.expect("0 1 2 3\n")
				.runAndAssert();
	}

	@Test
	public void testAtan2ArgumentsLeftAssociativity() throws Exception {
		AwkTestSupport.awkTest("atan2 arguments left to right")
				.script("BEGIN { print atan2(a++, a++) }")
				.expect("0\n")
				.runAndAssert();
	}

	@Test
	public void testComparisonArgumentsLeftAssociativity() throws Exception {
		AwkTestSupport.awkTest("comparison arguments left to right")
				.script("BEGIN { r = (a++ < a++); printf r }")
				.expect("1")
				.runAndAssert();
	}

	@Test
	public void testAssignmentRightToLeft() throws Exception {
		AwkTestSupport.awkTest("assignment evaluated right to left")
				.script("BEGIN { arr[a++] = a++; printf arr[1] }")
				.expect("0")
				.runAndAssert();
	}

	@Test
	public void testBinaryExpressionLeftAssociativity() throws Exception {
		AwkTestSupport.awkTest("binary expression left to right")
				.script("BEGIN { a = 1; printf a++ / a++ }")
				.expect("0.5")
				.runAndAssert();
	}

	@Test
	public void testChainedAdditionsAndSubtractionsLeftAssociativity() throws Exception {
		assertEquals(
				"Chained additions and subtractions must be eval'ed from left to right",
				6L,
				AWK.eval("10 - 3 - 2 + 1"));
	}

	@Test
	public void testChainedMultiplicationsAndDivisionsLeftAssociativity() throws Exception {
		assertEquals("Chained multiplies and divides must be eval'ed from left to right", 5L, AWK.eval("12 / 3 / 4 * 5"));
	}

	@Test
	public void testChainedExponentiationRightAssociativity() throws Exception {
		assertEquals("Chained powers must be eval'ed from right to left", 4L, AWK.eval("256 ^ 0.5 ^ 4 ^ 0.5"));
	}

	// Additional tests to further cover left associativity:

	@Test
	public void testChainedLogicalAndLeftAssociativity() throws Exception {
		AwkTestSupport.awkTest("logical and left to right")
				.script("BEGIN { a = 0; r = (a++ && a++ && a++); printf r }")
				.expect("0")
				.runAndAssert();
	}

	@Test
	public void testChainedLogicalOrLeftAssociativity() throws Exception {
		AwkTestSupport.awkTest("logical or left to right")
				.script("BEGIN { a = 1; r = (a++ || a++ || a++); printf r }")
				.expect("1")
				.runAndAssert();
	}

	@Test
	public void testParenthesizedComparisonChainEvaluatesLeftToRight() throws Exception {
		AwkTestSupport.awkTest("comparison chaining left to right")
				.script("BEGIN { a = 1; r = ((a++ < a++) < a++); printf r }")
				.expect("1")
				.runAndAssert();
	}

	@Test
	public void testChainedStringConcatenationLeftAssociativity() throws Exception {
		assertEquals(
				"Chained string concatenation must be eval'ed from left to right",
				"abcde",
				AWK.eval("\"a\" \"b\" \"c\" \"d\" \"e\""));
	}

	@Test
	public void testComplexExpressionLeftAssociativity() throws Exception {
		assertEquals(
				"Complex expression with mixed operators must be eval'ed from left to right",
				8L,
				AWK.eval("10 + 12 / 3 * 2 - 6 / 3 * 5"));
	}

	@Test
	public void testSubstr() throws Exception {
		assertEquals("234", AWK.eval("substr(\"12345\", 2, 3)"));
		assertEquals("2345", AWK.eval("substr(\"12345\", 2, 10)"));
		assertEquals("123", AWK.eval("substr(\"12345\", 0, 3)"));
		assertEquals("123", AWK.eval("substr(\"12345\", -1, 3)"));
		assertEquals("", AWK.eval("substr(\"12345\", 2, 0)").toString());
		assertEquals("", AWK.eval("substr(\"12345\", 2, -1)").toString());
		assertEquals("", AWK.eval("substr(\"12345\", -1, -1)").toString());
		assertEquals("", AWK.eval("substr(\"12345\", 10, 3)").toString());
		assertEquals("2345", AWK.eval("substr(\"12345\", 2)"));
		assertEquals("12345", AWK.eval("substr(\"12345\", 0)"));
		assertEquals("12345", AWK.eval("substr(\"12345\", -1)"));
	}

	@Test
	public void testPrintComparison() throws Exception {
		AwkTestSupport.awkTest("print comparison less than")
				.script("BEGIN { print 1 < \"2\" }")
				.expect("1\n")
				.runAndAssert();
		AwkTestSupport.awkTest("print comparison greater equal")
				.script("BEGIN { print 1 >= \"2\" }")
				.expect("0\n")
				.runAndAssert();
		AwkTestSupport.awkTest("print redirection suppresses stdout")
				.script("BEGIN { print 1 > TEMPDIR\"/printRedirect\" }")
				.withTempDir()
				.expect("")
				.runAndAssert();
		assertTrue(
				"> in a print statement must write to the specified file",
				Files.exists(Paths.get(AwkTestSupport.sharedTempDirectory().toString(), "printRedirect")));
		AwkTestSupport.awkTest("print parenthesized comparison")
				.script("BEGIN { print(1 > 0) }")
				.expect("1\n")
				.runAndAssert();
		AwkTestSupport.awkTest("print concatenated comparison")
				.script("BEGIN { print \"test\" (1 > 0) \"test\" }")
				.expect("test1test\n")
				.runAndAssert();
	}

	@Test
	public void testPrintParenthesizedExpressionConcatenation() throws Exception {
		AwkTestSupport.awkTest("print parenthesized concatenation")
				.script("{ print ($1 - $2) \";\" $3 }")
				.stdin("10 5 99")
				.expect("5;99\n")
				.runAndAssert();
	}

	@Test
	public void testPrintParenthesizedExpressionOperators() throws Exception {
		AwkTestSupport.awkTest("print arithmetic multiplication")
				.script("{ print ($1 - $2) * $3 }")
				.stdin("10 5 4\n")
				.expect("20\n")
				.runAndAssert();
		AwkTestSupport.awkTest("print equality comparison")
				.script("{ print ($1 - $2) == $3 }")
				.stdin("10 5 5\n")
				.expect("1\n")
				.runAndAssert();
		AwkTestSupport.awkTest("print ternary expression")
				.script("{ print ($1 - $2) ? \"yes\" : \"no\" }")
				.stdin("10 5\n")
				.expect("yes\n")
				.runAndAssert();
		AwkTestSupport.awkTest("print regex match")
				.script("{ print ($1) ~ /foo/ }")
				.stdin("foo\n")
				.expect("1\n")
				.runAndAssert();
		AwkTestSupport.awkTest("print in operator")
				.script("BEGIN { arr[\"foo\"] = 1 } { print ($1) in arr }")
				.stdin("foo\n")
				.expect("1\n")
				.runAndAssert();
		AwkTestSupport.awkTest("print logical expression")
				.script("{ print ($1) && ($2) }")
				.stdin("1 1\\n0 1\\n")
				.expect("1\n")
				.runAndAssert();
		AwkTestSupport.awkTest("print redirection with parentheses")
				.script("{ print ($1) > TEMPDIR\"/printParenRedirect\" }")
				.stdin("value\n")
				.withTempDir()
				.expect("")
				.runAndAssert();
		assertTrue(
				"Parenthesized expressions must redirect output to files",
				Files.exists(Paths.get(AwkTestSupport.sharedTempDirectory().toString(), "printParenRedirect")));
	}

	@Test
	public void testSubArray() throws Exception {
		AwkTestSupport.awkTest("sub modifies array element")
				.script("BEGIN { a[1] = \"ab:c:d\"; sub(/:/, \"\", a[1]); print a[1]; }")
				.expect("abc:d\n")
				.runAndAssert();

		AwkTestSupport.awkTest("gsub modifies array element")
				.script("BEGIN { a[1] = \"ab:c:d\"; gsub(/:/, \"\", a[1]); print a[1]; }")
				.expect("abcd\n")
				.runAndAssert();
	}

	@Test
	public void testSubDollarReference() throws Exception {
		AwkTestSupport.awkTest("sub modifies field")
				.script("{ sub(/d/, \"Z\", $4); print $1, $2, $3, $4; }")
				.stdin("aa bb cc dd")
				.expect("aa bb cc Zd\n")
				.runAndAssert();

		AwkTestSupport.awkTest("gsub modifies field")
				.script("{ gsub(/d/, \"Z\", $4); print $1, $2, $3, $4; }")
				.stdin("aa bb cc dd")
				.expect("aa bb cc ZZ\n")
				.runAndAssert();
	}

	@Test
	public void testSubDollarZero() throws Exception {
		AwkTestSupport.awkTest("sub modifies $0")
				.script("{ sub(/d/, \"Z\"); print $0; print $4; }")
				.stdin("aa bb cc dd")
				.expect("aa bb cc Zd\nZd\n")
				.runAndAssert();

		AwkTestSupport.awkTest("gsub modifies $0")
				.script("{ gsub(/d/, \"Z\"); print $0; print $4; }")
				.stdin("aa bb cc dd")
				.expect("aa bb cc ZZ\nZZ\n")
				.runAndAssert();

		AwkTestSupport.awkTest("sub modifies $0 with target")
				.script("{ sub(/d/, \"Z\", $0); print $0; print $4; }")
				.stdin("aa bb cc dd")
				.expect("aa bb cc Zd\nZd\n")
				.runAndAssert();

		AwkTestSupport.awkTest("gsub modifies $0 with target")
				.script("{ gsub(/d/, \"Z\", $0); print $0; print $4; }")
				.stdin("aa bb cc dd")
				.expect("aa bb cc ZZ\nZZ\n")
				.runAndAssert();
	}

	@Test
	public void testSubVariable() throws Exception {
		AwkTestSupport.awkTest("sub modifies variable")
				.script("BEGIN { v = \"aa bb cc dd\"; sub(/d/, \"Z\", v); print v; }")
				.expect("aa bb cc Zd\n")
				.runAndAssert();
		AwkTestSupport.awkTest("gsub modifies variable")
				.script("BEGIN { v = \"aa bb cc dd\"; gsub(/d/, \"Z\", v); print v; }")
				.expect("aa bb cc ZZ\n")
				.runAndAssert();
	}

	@Test
	public void testSubReplaceWithMatchReference() throws Exception {
		AwkTestSupport.awkTest("gsub replaces ampersand")
				.script("{ gsub(/[b-c]/, \"_&_\"); print $0; }")
				.stdin("a b c d e")
				.expect("a _b_ _c_ d e\n")
				.runAndAssert();

		AwkTestSupport.awkTest("gsub escapes ampersand")
				.script("{ gsub(/[b-c]/, \"_\\\\&_\"); print $0; }")
				.stdin("a b c d e")
				.expect("a _&_ _&_ d e\n")
				.runAndAssert();

		AwkTestSupport.awkTest("gsub replaces dollar zero")
				.script("{ gsub(/[b-c]/, \"_$0_\"); print $0; }")
				.stdin("a b c d e")
				.expect("a _$0_ _$0_ d e\n")
				.runAndAssert();

		// issue #613: a backslash before an ordinary character is kept
		AwkTestSupport.awkTest("gsub keeps backslash before ordinary character")
				.script("BEGIN { s = \"'\"; gsub(/'/, \"'\\\\''\", s); print s }")
				.expect("'\\''\n")
				.runAndAssert();

		AwkTestSupport.awkTest("gsub keeps backslash before dollar, digit and at end")
				.script("BEGIN { s = \"x x x\"; gsub(/x/, \"\\\\$\\\\1\\\\\", s); print s }")
				.expect("\\$\\1\\ \\$\\1\\ \\$\\1\\\n")
				.runAndAssert();

		// issue #614: the replacement text \\\&|\\\\|\\&|\\q|\\ follows gawk's
		// rules by default and the POSIX rules (as in mawk) with --posix
		String backslashes = "BEGIN { s = \"x\"; gsub(/x/, \"\\\\\\\\\\\\&|\\\\\\\\\\\\\\\\|\\\\\\\\&|\\\\\\\\q|\\\\\\\\\", s); print s }";
		AwkTestSupport.awkTest("gsub follows gawk's backslash rules")
				.script(backslashes)
				.expect("\\&|\\\\|\\x|\\\\q|\\\\\n")
				.runAndAssert();

		AwkTestSupport.cliTest("gsub follows the POSIX backslash rules with --posix")
				.argument("--posix")
				.script(backslashes)
				.expect("\\&|\\\\|\\x|\\q|\\\n")
				.runAndAssert();
	}

	@Test
	public void testMultiDimensionalArrayWithSubsep() throws Exception {
		AwkTestSupport.awkTest("multi-dimensional array with subsep")
				.script("BEGIN { SUBSEP=\"@\"; a[1,2]=42; print a[1 SUBSEP 2]; }")
				.expect("42\n")
				.runAndAssert();
	}

	@Test
	public void testSubsepChangeAfterIndexCreation() throws Exception {
		AwkTestSupport.awkTest("subsep change after index creation")
				.script("BEGIN { SUBSEP=\"@\"; idx = 1 SUBSEP 2; a[idx]=42; SUBSEP=\":\"; print a[idx]; print a[1,2]; }")
				.expect("42\n\n")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysAssignmentAndLookup() throws Exception {
		AwkTestSupport.awkTest("arrays of arrays assignment and lookup")
				.script("BEGIN { a[1][2] = 42; print a[1][2] }")
				.expect("42\n")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysSupportsMixedCommaSubscripts() throws Exception {
		AwkTestSupport.awkTest("arrays of arrays mixed with comma subscripts")
				.script("BEGIN { SUBSEP = \"@\"; a[1][2,3] = 42; print a[1][2 SUBSEP 3]; print a[1][2,3] }")
				.expect("42\n42\n")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysRejectScalarAsArray() throws Exception {
		AwkTestSupport.awkTest("arrays of arrays reject scalar as array")
				.script("BEGIN { a[1] = 5; print a[1][2] }")
				.expectThrow(RuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testDiscardedArrayExpressionRejectsScalarContext() throws Exception {
		AwkTestSupport.awkTest("discarded array expression rejects scalar context")
				.script("BEGIN { a[1] = 1; a; print \"continued\" }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testAssignedBlankRejectsForInArrayContext() throws Exception {
		AwkTestSupport.awkTest("assigned blank rejects for-in array context")
				.script("BEGIN { print \"[\" a \"]\"; for (i in a); print \"continued\" }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testAssignedBlankRejectsMembershipArrayContext() throws Exception {
		AwkTestSupport.awkTest("assigned blank rejects membership array context")
				.script("BEGIN { print \"[\" a \"]\"; print (1 in a); print \"continued\" }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testSpecialScalarRejectsArrayElementAssignment() throws Exception {
		AwkTestSupport.awkTest("special scalar rejects array element assignment")
				.script("BEGIN { FS[1] = 2; print FS }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testSpecialScalarRejectsArrayOnlyContexts() throws Exception {
		AwkTestSupport.awkTest("special scalar rejects array membership")
				.script("BEGIN { print (1 in FS) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();

		AwkTestSupport.awkTest("special scalar rejects for-in")
				.script("BEGIN { for (key in NR); print \"continued\" }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();

		AwkTestSupport.awkTest("special scalar rejects split destination")
				.script("BEGIN { split(\"a\", FS) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testArrayParameterDefersUntypedActualUntilScalarUse() throws Exception {
		AwkTestSupport.awkTest("untyped array parameter follows caller scalarization")
				.script("function f(x) { a = 1; x[1] = 2 } BEGIN { f(a) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testArrayParameterDefersUntypedActualUntilArrayUse() throws Exception {
		AwkTestSupport.awkTest("untyped array parameter follows caller array materialization")
				.script("function f(x) { x[1] = 2; a = 1 } BEGIN { f(a) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testScalarParameterRejectsCallerArrayTransition() throws Exception {
		AwkTestSupport.awkTest("scalar parameter rejects caller array transition")
				.script("function f(x, y) { x[1] = 1; print y } BEGIN { f(a, a) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testLengthParameterObservesCallerArrayTransition() throws Exception {
		AwkTestSupport.awkTest("length parameter observes caller array transition")
				.script("function f(x, y) { y[1] = 1; print length(x) } BEGIN { f(a, a) }")
				.expectLines("1")
				.runAndAssert();
	}

	@Test
	public void testUntypedScalarParameterKeepsCallTimeValue() throws Exception {
		AwkTestSupport.awkTest("untyped scalar parameter keeps its call-time value")
				.script("function f(x) { a = 5; print \"[\" x \"]\"; print a } BEGIN { f(a) }")
				.expectLines("[]", "5")
				.runAndAssert();
	}

	@Test
	public void testUntypedScalarParameterScalarizesUnchangedCaller() throws Exception {
		AwkTestSupport.awkTest("untyped scalar parameter scalarizes its unchanged caller")
				.script("function f(x) { print x } BEGIN { f(a); a[1] = 1 }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testUntypedScalarParameterPreservesChangedArrayElement() throws Exception {
		AwkTestSupport.awkTest("untyped scalar parameter preserves a changed array element")
				.script("function f(x) { a[1] = 7; print \"[\" x \"]\" } " + "BEGIN { f(a[1]); print a[1] }")
				.expectLines("[]", "7")
				.runAndAssert();
	}

	@Test
	public void testUntypedScalarParameterRejectsChangedSubarrayElement() throws Exception {
		AwkTestSupport.awkTest("untyped scalar parameter rejects a changed subarray element")
				.script("function f(x) { a[1][2] = 7; print \"[\" x \"]\" } " + "BEGIN { f(a[1]); print a[1][2] }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testDeletedUntypedSubarrayParameterRemainsDetached() throws Exception {
		AwkTestSupport.awkTest("deleted untyped subarray parameter remains detached")
				.script("function f(x) { delete a[1]; x[2] = 3; print x[2] } " + "BEGIN { f(a[1]); print (1 in a) }")
				.expectLines("3", "0")
				.runAndAssert();
	}

	@Test
	public void testReinsertedUntypedSubarrayParameterRemainsDetached() throws Exception {
		AwkTestSupport.awkTest("reinserted untyped subarray parameter remains detached")
				.script(
						"function f(x) { delete a[1]; a[1][9] = 9; x[2] = 2; print x[2] } "
								+ "BEGIN { f(a[1]); print (2 in a[1]); print a[1][9] }")
				.expectLines("2", "0", "9")
				.runAndAssert();
	}

	@Test
	public void testArrayParameterRejectsAlreadyScalarActualAtRuntime() throws Exception {
		AwkTestSupport.awkTest("scalar actual remains scalar in array parameter")
				.script("function f(x) { x[1] = 2 } BEGIN { a = 1; f(a) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testFunctionResultCannotOverwriteSubarray() throws Exception {
		AwkTestSupport.awkTest("function result cannot overwrite a subarray")
				.script("function f(x) { x[1] = 42 } BEGIN { a[0] = f(a[0]) }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test(timeout = 30000)
	public void testElementArgumentTrackingStaysLinear() throws Exception {
		// Element arguments passed in a hot loop, combined with delete, must not
		// accumulate tracking state across calls (quadratic before the
		// frame-scoped reference lifecycle).
		AwkTestSupport.awkTest("untyped element argument tracking stays linear")
				.script(
						"function f(x) { delete c[1]; c[1] = 1 } "
								+ "BEGIN { c[1] = 1; for (i = 0; i < 50000; i++) f(a[i]); print \"done\" }")
				.expectLines("done")
				.runAndAssert();

		AwkTestSupport.awkTest("typed element argument tracking stays linear")
				.script(
						"function f(x) { delete c[1]; c[1] = 1 } "
								+ "BEGIN { c[1] = 1; for (i = 0; i < 50000; i++) { a[i] = i; f(a[i]) } print \"done\" }")
				.expectLines("done")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysReportLineNumberWhenScalarUsedAsArray() throws Exception {
		assertRuntimeExceptionLineNumber(
				"arrays of arrays scalar used as array line number",
				3,
				"Attempting to use a scalar as an array.",
				"BEGIN {", // 1
				"  a[1] = 5", // 2
				"  print a[1][2]", // 3
				"}"); // 4
	}

	@Test
	public void testArraysOfArraysReportLineNumberWhenArrayUsedAsScalarSubscript() throws Exception {
		assertRuntimeExceptionLineNumber(
				"arrays of arrays array used as scalar subscript line number",
				5,
				"Attempting to use an array in a scalar context.",
				"BEGIN {", // 1
				"  a[1][1] = 1", // 2
				"", // 3
				"  b[1][1] = 2", // 4
				"  print b[a[1]]", // 5
				"}"); // 6
	}

	@Test
	public void testSharedIdentifierSubscriptReportsCurrentLineNumber() throws Exception {
		assertRuntimeExceptionLineNumber(
				"shared identifier used as scalar subscript reports the subscript line",
				5,
				"Attempting to use an array in a scalar context.",
				"BEGIN {", // 1
				"  a[1] = 1", // 2
				"", // 3
				"  b[1] = 2", // 4
				"  print b[a]", // 5
				"}"); // 6
	}

	@Test
	public void testMultilineGroupedInKeyReportsSubscriptStartLineNumber() throws Exception {
		assertRuntimeExceptionLineNumber(
				"multi-line grouped in key reports the line where the subscript starts",
				5,
				"Attempting to use an array in a scalar context.",
				"BEGIN {", // 1
				"  a[1] = 1", // 2
				"  b[1, 2] = 2", // 3
				"", // 4
				"  if ((a,", // 5
				"       1) in b) print \"member\"", // 6
				"}"); // 7
	}

	@Test
	public void testMultilinePrintGroupedInKeyReportsSubscriptStartLineNumber() throws Exception {
		assertRuntimeExceptionLineNumber(
				"multi-line print grouped in key reports the line where the subscript starts",
				5,
				"Attempting to use an array in a scalar context.",
				"BEGIN {", // 1
				"  a[1] = 1", // 2
				"  b[1, 2] = 2", // 3
				"", // 4
				"  print (a,", // 5
				"         1) in b", // 6
				"}"); // 7
	}

	@Test
	public void testArraysOfArraysReadAutovivifiesMissingParentSubarray() throws Exception {
		AwkTestSupport.awkTest("arrays of arrays read autovivifies missing parent subarray")
				.script(
						"BEGIN { print \"[\" a[1][2] \"]\"; print (((1 in a) ? \"yes\" : \"no\") \" \" ((2 in a[1]) ? \"yes\" : \"no\")) }")
				.expectLines("[]", "yes yes")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysMembershipDeleteAndIteration() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.setUseSortedArrayKeys(true);

		AwkTestSupport.awkTest("arrays of arrays membership delete and iteration")
				.withAwk(new Awk(settings))
				.script(
						"BEGIN { a[1][\"x\"] = 1; a[1][\"y\"] = 2; print ((\"x\" in a[1]) ? \"yes\" : \"no\"); delete a[1][\"x\"]; print ((\"x\" in a[1]) ? \"yes\" : \"no\"); for (k in a[1]) print k \":\" a[1][k] }")
				.expectLines("yes", "no", "y:2")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysInDoesNotAutovivifyMissingSubarray() throws Exception {
		AwkTestSupport.awkTest("arrays of arrays in does not autovivify missing subarray")
				.script("BEGIN { print ((\"x\" in a[1]) ? \"yes\" : \"no\"); print ((1 in a) ? \"yes\" : \"no\") }")
				.expectLines("no", "no")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysForInDoesNotAutovivifyMissingSubarray() throws Exception {
		AwkTestSupport.awkTest("arrays of arrays for-in does not autovivify missing subarray")
				.script("BEGIN { for (k in a[1]) print k; print ((1 in a) ? \"yes\" : \"no\") }")
				.expectLines("no")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysSupportsNestedIncrement() throws Exception {
		AwkTestSupport.awkTest("arrays of arrays nested increment")
				.script("BEGIN { old = a[1][2]++; print old, a[1][2]; ++a[1][2]; print a[1][2] }")
				.expectLines("0 1", "2")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysPostfixOperatorsUseNumericOldValue() throws Exception {
		AwkTestSupport.awkTest("arrays of arrays postfix operators use numeric old value")
				.script(
						"BEGIN { a[1][1] = \"abc\"; oldInc = a[1][1]++; a[1][2] = \"abc\"; oldDec = a[1][2]--; print oldInc, a[1][1]; print oldDec, a[1][2] }")
				.expectLines("0 1", "0 -1")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysSupportsSplitIntoSubarray() throws Exception {
		AwkTestSupport.awkTest("split into subarray")
				.script("BEGIN { print split(\"x y\", a[1]), a[1][1], a[1][2] }")
				.expectLines("2 x y")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysSupportsGetlineIntoSubarray() throws Exception {
		AwkTestSupport.awkTest("getline into subarray")
				.script("BEGIN { getline a[1][2]; print a[1][2] }")
				.stdin("hello\n")
				.expect("hello\n")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysSupportsSubOnNestedElement() throws Exception {
		AwkTestSupport.awkTest("sub on nested array element")
				.script("BEGIN { a[1][2] = \"abc\"; print sub(/b/, \"x\", a[1][2]), a[1][2] }")
				.expectLines("1 axc")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysSupportsFunctionArrayParameters() throws Exception {
		AwkTestSupport.awkTest("subarray passed as array parameter")
				.script("function fill(arr) { arr[\"key\"] = \"value\" } BEGIN { fill(a[1]); print a[1][\"key\"] }")
				.expectLines("value")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysSupportsDeletingPassedSubarrays() throws Exception {
		AwkTestSupport.awkTest("delete passed subarray")
				.script(
						"function f(c, b) { delete b; b[1] = 1; print c[1][1], b[1]; delete c[2] } BEGIN { a[1][1] = 11; a[1][2] = 12; a[2] = 2; delete a[1][1]; f(a, a[1]); print a[1][1]; print length(a), length(a[1]); delete a; print length(a), length(a[1]), length(a); a[1][1] = 11 }")
				.expectLines("1 1", "1", "1 1", "0 0 1")
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysRejectArrayAsScalarSubscript() throws Exception {
		AwkTestSupport.awkTest("array value cannot be used as scalar subscript")
				.script("function f(arr, s) { delete arr[s[1]][1] } BEGIN { a[1][1] = 1; b[1][1] = 11; f(b, a) }")
				.expectThrow(RuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void testArraysOfArraysHandlesNestedLengthIterationAndMutation() throws Exception {
		AwkTestSupport.awkTest("gawk-style arrays of arrays flow")
				.script(
						"function f(x, i) { for (i = 1; i <= length(x); i++) print x[i]; x[1] = 1001 } BEGIN { a[1][1] = 10; a[1][2] = 20; a[1][3] = 30; a[2] = \"hello world! we have multi-dimensional array\"; a[3, \"X\"] = \"Y\"; print length(a), length(a[1]); delete a[2]; delete a[3, \"X\"]; a[2][1] = 100; a[2][2] = 200; a[2][3] = 300; for (i in a) { sum[i] = 0; for (j in a[i]) sum[i] += a[i][j] } print sum[1], sum[2]; f(a[1]); print a[1][1] }")
				.expectLines("3 3", "60 600", "10", "20", "30", "1001")
				.runAndAssert();
	}

	@Test
	public void testGetlineDefaultVariable() throws Exception {
		String script = "BEGIN { while (getline && n++ < 2) print; exit }";
		AwkTestSupport.awkTest("getline default variable")
				.script(script)
				.stdin("a\nb\nc\n")
				.expect("a\nb\n")
				.runAndAssert();
	}

	@Test
	public void testOperationEndingItsLineReportsItsLine() throws Exception {
		assertRuntimeExceptionLineNumber(
				"an operation ending its line reports that line, not the next one",
				4,
				"Attempting to use a scalar as an array.",
				"BEGIN {", // 1
				"  x = 1", // 2
				"  y = x + a", // 3
				"  a[1] = 2", // 4
				"}"); // 5
		assertRuntimeExceptionLineNumber(
				"an operation followed by '}' on its line reports that line",
				3,
				"Unclosed group",
				"BEGIN {", // 1
				"  r = \"(\"", // 2
				"  y = \"a\" ~ r }"); // 3
		assertRuntimeExceptionLineNumber(
				"a one-line program without a final newline reports line 1",
				1,
				"Unclosed group",
				"BEGIN { r = \"(\"; y = \"a\" ~ r }");
	}

	@Test
	public void testPatternFollowedByBlankLinesReportsItsLine() throws Exception {
		AwkTestSupport.TestResult result = AwkTestSupport.awkTest("a rule pattern reports its own line")
				.script("BEGIN { r = \"(\" }\n\"a\" ~ r {\n\n  print\n}\n")
				.stdin("a\n")
				.expectThrow(AwkRuntimeException.class)
				.run();
		result.assertExpected();
		assertEquals(2, ((AwkRuntimeException) result.thrownException()).getLineNumber());
	}

	@Test
	public void testControlStatementReportsItsHeaderLine() throws Exception {
		assertRuntimeExceptionLineNumber(
				"if reports the line of its condition, not the end of its body",
				3,
				"Attempting to use an array in a scalar context.",
				"BEGIN {", // 1
				"  a[1] = 1", // 2
				"  if (a) {", // 3
				"    w = 1", // 4
				"  }", // 5
				"  w = 2", // 6
				"}"); // 7
		assertRuntimeExceptionLineNumber(
				"while reports the line of its condition, not the end of its body",
				3,
				"Attempting to use an array in a scalar context.",
				"BEGIN {", // 1
				"  a[1] = 1", // 2
				"  while (a) {", // 3
				"    w = 1", // 4
				"  }", // 5
				"}"); // 6
	}

	@Test
	public void testMultilineForAndPrintfReportGawkLines() throws Exception {
		assertRuntimeExceptionLineNumber(
				"for reports the line of its condition when its header spans lines",
				3,
				"Attempting to use an array in a scalar context.",
				"function f(p,  i) {", // 1
				"  for (i = 0;", // 2
				"    p;", // 3
				"    i++)", // 4
				"    break", // 5
				"  z = 1", // 6
				"}", // 7
				"BEGIN { a[1] = 1; f(a) }"); // 8
		assertRuntimeExceptionLineNumber(
				"printf spread over two lines reports the line of the keyword",
				2,
				"not enough arguments",
				"BEGIN {", // 1
				"  printf \"%d %d\",", // 2
				"     1", // 3
				"  y = 3", // 4
				"}"); // 5
	}

	@Test
	public void testMultilineCallAndSubscriptReportGawkLines() throws Exception {
		assertRuntimeExceptionLineNumber(
				"a call spread over two lines reports the line of the function name",
				2,
				"not enough arguments",
				"BEGIN {", // 1
				"  y = sprintf(\"%d %d\",", // 2
				"    1)", // 3
				"  w = 1", // 4
				"}"); // 5
		assertRuntimeExceptionLineNumber(
				"an indirect call ending its line reports that line",
				3,
				"is not defined",
				"BEGIN {", // 1
				"  f = \"nope\"", // 2
				"  y = @f()", // 3
				"  w = 1", // 4
				"}"); // 5
		assertRuntimeExceptionLineNumber(
				"a subscript spread over two lines reports the line where it ends",
				4,
				"Attempting to use a scalar as an array.",
				"BEGIN {", // 1
				"  a = 1", // 2
				"  y = a[1,", // 3
				"    2]", // 4
				"  w = 1", // 5
				"}"); // 6
	}

	@Test
	public void testLineIsCountedInItsOwnSource() throws Exception {
		AwkTestSupport.TestResult result = AwkTestSupport.cliTest("a second -f source counts its own lines")
				.file("t1.awk", "BEGIN {\n  r = \"(\"\n}\n")
				.file("t2.awk", "BEGIN {\n  y = \"a\" ~ r\n  w = 1\n}\n")
				.argument("-f", "{{t1.awk}}", "-f", "{{t2.awk}}")
				.expectThrow(AwkRuntimeException.class)
				.run();
		result.assertExpected();
		assertEquals(2, ((AwkRuntimeException) result.thrownException()).getLineNumber());

		result = AwkTestSupport.cliTest("an included file without a final newline counts its own lines")
				.file("main.awk", "@include \"inc.awk\"\n\n\n{ print }\n")
				.file("inc.awk", "BEGIN { r = \"(\" }\n\"a\" ~ r")
				.argument("-f", "{{main.awk}}")
				.stdin("a\n")
				.expectThrow(AwkRuntimeException.class)
				.run();
		result.assertExpected();
		assertEquals(2, ((AwkRuntimeException) result.thrownException()).getLineNumber());
	}

	private void assertRuntimeExceptionLineNumber(
			String description,
			int expectedLineNumber,
			String expectedMessage,
			String... scriptLines)
			throws Exception {
		AwkTestSupport.TestResult result = AwkTestSupport.awkTest(description)
				.script(String.join("\n", scriptLines))
				.expectThrow(AwkRuntimeException.class)
				.run();
		result.assertExpected();
		AwkRuntimeException ex = (AwkRuntimeException) result.thrownException();
		assertEquals(expectedLineNumber, ex.getLineNumber());
		assertTrue(ex.getMessage(), ex.getMessage().contains(expectedMessage));
	}

	@Test
	public void testEvalNumericExpression() throws Exception {
		Object result = AWK.eval("1 + 2", (String) null);
		assertTrue(result instanceof Number);
		assertEquals(3, ((Number) result).intValue());
	}

	@Test
	public void testEvalFieldExtraction() throws Exception {
		Object result = AWK.eval("$2", "my text input");
		assertEquals("text", result);
	}

	@Test
	public void testEvalNF() throws Exception {
		Object result = AWK.eval("NF", "a b c");
		assertEquals(3, ((Number) result).intValue());
	}

	@Test
	public void testEvalFailsStatement() throws Exception {
		assertThrows(ParserException.class, () -> AWK.eval("print 3.14", (String) null));
		assertThrows(ParserException.class, () -> AWK.eval("1 + 2, 3", (String) null));
		assertThrows(ParserException.class, () -> AWK.eval("1 + 2 ; 3 + 4", (String) null));
		assertThrows(ParserException.class, () -> AWK.eval("BEGIN { print 5 }", (String) null));
	}

	@Test
	public void compileRejectsEmptyParenthesizedPrintStatements() {
		RuntimeException printEx = assertThrows(RuntimeException.class, () -> AWK.compile("BEGIN { print() }"));
		assertTrue(printEx.getMessage(), printEx.getMessage().contains("print() requires at least 1 argument"));

		RuntimeException printfEx = assertThrows(RuntimeException.class, () -> AWK.compile("BEGIN { printf() }"));
		assertTrue(printfEx.getMessage(), printfEx.getMessage().contains("printf requires at least 1 argument"));
	}

	@Test
	public void compileRejectsPrintfWithoutArguments() {
		RuntimeException ex = assertThrows(RuntimeException.class, () -> AWK.compile("BEGIN { printf }"));
		assertTrue(ex.getMessage(), ex.getMessage().contains("printf requires at least 1 argument"));
	}

	/**
	 * Verifies that a script provided as a {@link String} can be compiled to an
	 * {@link AwkProgram} and executed.
	 */
	@Test
	public void compileFromString() throws Exception {
		String script = "{ print $0 }";
		AwkProgram program = AWK.compile(script);

		String result = new Awk().script(program).input("foo\nbar\n").execute();

		assertEquals("foo\nbar\n", result);
	}

	@Test
	public void captureCollectsOutput() throws Exception {
		String result = new Awk().script("BEGIN { print \"alpha\"; printf(\"beta\") }").execute();

		assertEquals("alpha\nbeta", result);
	}

	@Test
	public void localeAffectsCapturedOutput() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.setLocale(java.util.Locale.FRANCE);

		String result = new Awk(settings).script("BEGIN { print 1.5 }").execute();

		assertEquals("1,5\n", result);
	}

	@Test
	public void executeWithSinkCapturesStructuredPrintArguments() throws Exception {
		StructuredOutputSink sink = new StructuredOutputSink();
		Awk awk = new Awk();

		awk.script("BEGIN { print 1, \"two\", 3; printf(\"<%s>\", \"done\") }").execute(sink);

		assertEquals(1, sink.printedValues.size());
		assertEquals(3, sink.printedValues.get(0).size());
		assertTrue(sink.printedValues.get(0).get(0) instanceof Number);
		assertEquals(1, ((Number) sink.printedValues.get(0).get(0)).intValue());
		assertEquals("two", sink.printedValues.get(0).get(1));
		assertTrue(sink.printedValues.get(0).get(2) instanceof Number);
		assertEquals(3, ((Number) sink.printedValues.get(0).get(2)).intValue());
		assertEquals(Collections.singletonList("<%s>"), sink.printfFormats);
		assertEquals(Collections.singletonList(Collections.<Object>singletonList("done")), sink.printfValues);
	}

	@Test
	public void executeToOutputStream() throws Exception {
		ByteArrayOutputStream output = new ByteArrayOutputStream();

		new Awk().script("BEGIN { print \"alpha\" }").execute(output);

		assertEquals("alpha\n", output.toString(StandardCharsets.UTF_8.name()));
	}

	@Test
	public void executeToAppendable() throws Exception {
		StringBuilder output = new StringBuilder();

		new Awk().script("BEGIN { print \"alpha\" }").execute(output);

		assertEquals("alpha\n", output.toString());
	}

	@Test
	public void perExecutionSinkOverridesDefault() throws Exception {
		StringBuilder perCallOutput = new StringBuilder();

		new Awk().script("BEGIN { print \"alpha\" }").execute(new AppendableAwkSink(perCallOutput, java.util.Locale.US));

		assertEquals("alpha\n", perCallOutput.toString());
	}

	@Test
	public void appendableSinkHandlesSplitMultiByteUtf8() throws Exception {
		StringBuilder output = new StringBuilder();
		AppendableAwkSink sink = new AppendableAwkSink(output);
		PrintStream ps = sink.getPrintStream();

		// "café" in UTF-8: 63 61 66 C3 A9
		byte[] utf8 = "café".getBytes(StandardCharsets.UTF_8);
		// Write bytes one-by-one to force a split inside the 2-byte é sequence
		for (byte b : utf8) {
			ps.write(new byte[] { b }, 0, 1);
		}
		ps.flush();

		assertEquals("café", output.toString());
	}

	@Test
	public void crlfInputFileProducesCleanRecords() throws Exception {
		AwkTestSupport.awkTest("CRLF input produces clean records")
				.script("{ print $0 }")
				.file("input.txt", "alpha\r\nbeta\r\ngamma\r\n")
				.operand("{{input.txt}}")
				.expectLines("alpha", "beta", "gamma")
				.runAndAssert();
	}

	@Test
	public void executeDefaultOrsIsNewline() throws Exception {
		String result = new Awk().script("BEGIN { print \"alpha\" }").execute();

		assertEquals("alpha\n", result);
	}

	@Test
	public void publicRunSuppressesZeroExitCode() throws Exception {
		String result = new Awk().script("BEGIN { print \"alpha\"; exit 0 }").execute();

		assertEquals("alpha\n", result);
	}

	@Test
	public void avmCanReuseSameRuntimeAcrossProgramRunsWithPerExecutionOutput() throws Exception {
		Awk awk = new Awk();
		AwkProgram program = awk.compile("BEGIN { print \"value\" }");
		InputSource emptyInput = new InputSource() {
			@Override
			public boolean nextRecord() {
				return false;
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

		StringBuilder firstOutput = new StringBuilder();
		StringBuilder secondOutput = new StringBuilder();
		try (AVM avm = awk.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(firstOutput, java.util.Locale.US));
			avm.execute(program, emptyInput, Collections.<String>emptyList(), null);
			avm.setAwkSink(new AppendableAwkSink(secondOutput, java.util.Locale.US));
			avm.execute(program, emptyInput, Collections.<String>emptyList(), null);
		}

		assertEquals("value\n", firstOutput.toString());
		assertEquals("value\n", secondOutput.toString());
	}

	/**
	 * Verifies that a script provided as a {@link java.io.Reader} can be compiled
	 * and executed.
	 */
	@Test
	public void compileFromReader() throws Exception {
		String script = "{ print $0 }";
		AwkProgram program = AWK.compile(new StringReader(script));

		String result = new Awk().script(program).input("one\n").execute();

		assertEquals("one\n", result);
	}

	/**
	 * Verifies that {@link AwkTestSupport} can execute a script loaded directly
	 * from a file path without first materializing it as a {@link String}.
	 */
	@Test
	public void awkTestSupportCanExecuteScriptFromPath() throws Exception {
		Path scriptPath = Files.createTempFile("jawk-script", ".awk");
		try {
			Files.write(scriptPath, "{ print toupper($0) }\n".getBytes(StandardCharsets.UTF_8));
			AwkTestSupport.awkTest("script from path")
					.script(scriptPath)
					.stdin("alpha\n")
					.expectLines("ALPHA")
					.runAndAssert();
		} finally {
			Files.deleteIfExists(scriptPath);
		}
	}

	/**
	 * Ensures that a nullable regular-expression record separator does not loop
	 * forever and instead falls back to consuming the remaining input as a
	 * single record.
	 */
	@Test
	public void zeroLengthRegexRecordSeparatorConsumesWholeInput() throws Exception {
		AwkTestSupport.awkTest("zero-length regex RS")
				.script("BEGIN { RS = \"()\" }\n{ printf(\"<<%s>>\\n<%s>\\n\", $0, RT) }")
				.stdin("foo\n")
				.expect("<<foo\n>>\n<>\n")
				.runAndAssert();
	}

	/**
	 * Ensures that providing explicit extensions to the {@link Awk} constructor
	 * does not interfere with tuple execution.
	 */
	@Test
	public void invokeWithExplicitExtensions() throws Exception {
		String script = "{ print $0 }";
		AwkProgram program = AWK.compile(script);

		String result = new Awk().script(program).input("value\n").execute();

		assertEquals("value\n", result);
	}

	/**
	 * Loads a precompiled program from disk via the <code>-L</code> option and
	 * executes it through the CLI.
	 */
	@Test
	public void loadSerializedProgram() throws Exception {
		String script = "{ print toupper($0) }";
		AwkProgram program = AWK.compile(script);

		File tmp = File.createTempFile("jawk", ".tpl");
		try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(tmp))) {
			oos.writeObject(program);
		}

		Cli cli = Cli.parseCommandLineArguments(new String[] { "-L", tmp.getAbsolutePath() });

		String result = new Awk().script(cli.getPrecompiledProgram()).input("abc\n").execute();

		assertEquals("ABC\n", result);
	}

	/**
	 * Compiles a script to tuples using the <code>-K</code> option and then loads
	 * the generated file for execution.
	 */
	@Test
	public void compileTuplesViaCLI() throws Exception {
		File tmp = File.createTempFile("jawk", ".tpl");
		// Cli.main is reserved for the process launch (its children may inherit
		// the JVM's standard input); programmatic callers go through create()
		Cli.create(
				new String[]
				{ "-K", tmp.getAbsolutePath(), "{ print toupper($0) }" },
				new ByteArrayInputStream(new byte[0]),
				System.out,
				System.err);

		Cli cli = Cli.parseCommandLineArguments(new String[] { "-L", tmp.getAbsolutePath() });

		String result = new Awk().script(cli.getPrecompiledProgram()).input("abc\n").execute();

		assertEquals("ABC\n", result);
	}

	/**
	 * A program compiled with <code>--posix -K</code> keeps the POSIX
	 * sub()/gsub() replacement rules when loaded with <code>-L</code>, which
	 * cannot be combined with <code>--posix</code> (issue #614).
	 */
	@Test
	public void loadedProgramKeepsPosixMode() throws Exception {
		File tmp = File.createTempFile("jawk", ".tpl");
		// the replacement \\ is a single backslash in POSIX mode, \\ in gawk's
		String script = "BEGIN { s = \"x\"; gsub(/x/, \"\\\\\\\\\", s); print s }";
		AwkTestSupport.cliTest("gsub follows gawk's backslash rules by default")
				.script(script)
				.expect("\\\\\n")
				.runAndAssert();

		AwkTestSupport.cliTest("--posix -K compiles the program to a file")
				.argument("--posix", "-K", tmp.getAbsolutePath())
				.script(script)
				.expect("")
				.runAndAssert();

		AwkTestSupport.cliTest("-L keeps the POSIX backslash rules of the compiled program")
				.argument("-L", tmp.getAbsolutePath())
				.expect("\\\n")
				.runAndAssert();
	}

	/**
	 * Ensures that the CLI rejects variable assignments with invalid identifiers.
	 */
	@Test
	public void rejectsInvalidVariableName() {
		assertThrows(
				IllegalArgumentException.class,
				() -> Cli.parseCommandLineArguments(new String[]
				{ "-v", "1foo=bar", "{ print }" }));
	}

	/**
	 * The <code>-K</code> option must be accompanied by a filename; otherwise the
	 * CLI should throw an {@link IllegalArgumentException}.
	 */
	@Test
	public void compileTuplesRequiresFilename() {
		assertThrows(
				IllegalArgumentException.class,
				() -> Cli.create(new String[]
				{ "-K" },
						new ByteArrayInputStream(new byte[0]),
						new PrintStream(new ByteArrayOutputStream(), false, StandardCharsets.UTF_8.name()),
						new PrintStream(new ByteArrayOutputStream(), false, StandardCharsets.UTF_8.name())));
	}

	@Test
	public void sandboxRejectsSystemFunction() {
		Awk awk = new SandboxedAwk();
		assertThrows(AwkSandboxException.class, () -> awk.compile("BEGIN { system(\"true\") }"));
	}

	@Test
	public void sandboxRejectsOutputRedirectionDuringCompile() {
		Awk awk = new SandboxedAwk();
		assertThrows(AwkSandboxException.class, () -> awk.compile("{ print \"hi\" > \"file\" }"));
	}

	@Test
	public void sandboxRejectsInputRedirectionDuringCompile() {
		Awk awk = new SandboxedAwk();
		assertThrows(AwkSandboxException.class, () -> awk.compile("BEGIN { getline x < \"file\" }"));
	}

	@Test
	public void sandboxRejectsSourceInclusionDuringCompile() throws Exception {
		AwkTestSupport.awkTest("sandbox rejects source inclusion")
				.withAwk(new SandboxedAwk())
				.file("included.awk", "BEGIN { print \"included\" }\n")
				.script("@include \"{{included.awk}}\"\nBEGIN { print \"main\" }")
				.expectThrow(AwkSandboxException.class)
				.runAndAssert();
	}

	@Test
	public void sandboxRejectsRedirectionAtRuntime() throws Exception {
		AwkProgram program = AWK.compile("BEGIN { print \"hi\" > \"sandbox_out.txt\" } ");

		Awk sandboxAwk = new SandboxedAwk();
		assertThrows(AwkSandboxException.class, () -> sandboxAwk.script(program).execute());
	}

	@Test
	public void cliEnablesSandboxMode() {
		Cli cli = Cli.parseCommandLineArguments(new String[] { "-S", "{ print }" });
		assertTrue(cli.isSandbox());
	}

	@Test
	public void sandboxRejectsArgcAssignment() {
		Awk awk = new SandboxedAwk();
		assertThrows(AwkSandboxException.class, () -> awk.compile("BEGIN { ARGC = 5 }"));
	}

	@Test
	public void sandboxAllowsReadingArgc() throws Exception {
		AwkTestSupport.awkTest("sandbox allows reading ARGC")
				.withAwk(new SandboxedAwk())
				.script("BEGIN { print ARGC }")
				.expect("1\n")
				.runAndAssert();
	}

	@Test
	public void sandboxAllowsReadingArgv() throws Exception {
		// In sandbox mode ARGV is not materialized as a global variable, so
		// direct references to ARGV[n] in the script see an empty array.
		// The JRT input traversal still works correctly through the
		// AVM.getARGV() fallback.
		AwkTestSupport.awkTest("sandbox ARGV reads return empty strings")
				.withAwk(new SandboxedAwk())
				.script("BEGIN { print ARGV[0] }")
				.expect("\n")
				.runAndAssert();
	}

	/**
	 * Returns an environment variable of the process with a name usable in an
	 * AWK string literal and a non-empty value, and skips the test when the
	 * process has none.
	 */
	private static Map.Entry<String, String> someEnvironmentVariable() {
		Optional<Map.Entry<String, String>> variable = System.getenv()
				.entrySet()
				.stream()
				.filter(e -> e.getKey().matches("[A-Za-z_][A-Za-z0-9_]*") && !e.getValue().isEmpty())
				.findFirst();
		assumeTrue("no usable environment variable", variable.isPresent());
		return variable.get();
	}

	@Test
	public void sandboxEnvironIsEmpty() throws Exception {
		String name = someEnvironmentVariable().getKey();
		AwkTestSupport.awkTest("sandbox ENVIRON is empty")
				.withAwk(new SandboxedAwk())
				.script(
						"BEGIN { n = 0; for (k in ENVIRON) n++; l = length(ENVIRON); print \"[\" ENVIRON[\"" + name
								+ "\"] \"]\", n, l }")
				.expect("[] 0 0\n")
				.runAndAssert();
	}

	@Test
	public void sandboxEvalEnvironIsEmpty() throws Exception {
		String name = someEnvironmentVariable().getKey();
		Awk awk = new SandboxedAwk();
		assertEquals(0L, awk.eval("length(ENVIRON)"));
		assertEquals("", awk.eval("ENVIRON[\"" + name + "\"]").toString());
	}

	@Test
	public void evalInOperatorOnEnviron() throws Exception {
		String name = someEnvironmentVariable().getKey();
		String isSet = "\"" + name + "\" in ENVIRON";

		Awk awk = new Awk();
		assertEquals(1, awk.eval(isSet));
		assertEquals(1, awk.eval("$1 in ENVIRON", name));
		assertEquals("set", awk.eval("(" + isSet + ") ? \"set\" : \"unset\""));
		assertEquals(0, awk.eval("!(" + isSet + ")"));
		assertEquals(0, awk.eval("\"JAWK=NO=SUCH=KEY\" in ENVIRON"));

		Awk sandboxed = new SandboxedAwk();
		assertEquals(0, sandboxed.eval(isSet));
		assertEquals(1, sandboxed.eval("!(" + isSet + ")"));
	}

	@Test
	public void sandboxEnvironIsEmptyForProgramsCompiledOutsideSandbox() throws Exception {
		// A program or an expression compiled by a plain Awk (or loaded with -L)
		// references ENVIRON without the sandbox: the sandboxed runtime must
		// still keep it empty.
		String name = someEnvironmentVariable().getKey();
		AwkProgram program = AWK.compile("BEGIN { n = 0; for (k in ENVIRON) n++; printf \"%d\", n }");
		Awk sandboxAwk = new SandboxedAwk();
		assertEquals("0", sandboxAwk.script(program).execute());
		AwkExpression expression = AWK.compileExpression("ENVIRON[\"" + name + "\"]");
		assertEquals("", sandboxAwk.eval(expression).toString());
	}

	@Test
	public void sandboxEnvironIsTheHostValue() throws Exception {
		AwkTestSupport.awkTest("sandbox ENVIRON is the map passed by the host")
				.withAwk(new SandboxedAwk())
				.preassign("ENVIRON", Collections.singletonMap("TZ", "UTC"))
				.script("BEGIN { for (k in ENVIRON) print k \"=\" ENVIRON[k] }")
				.expect("TZ=UTC\n")
				.runAndAssert();
	}

	@Test
	public void sandboxEvalEnvironIsTheHostValue() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("ENVIRON", Collections.singletonMap("TZ", "UTC"));
		Awk awk = new SandboxedAwk(settings);
		assertEquals("UTC", awk.eval("ENVIRON[\"TZ\"]"));
		assertEquals(1L, awk.eval("length(ENVIRON)"));
	}

	@Test
	public void environHoldsTheProcessEnvironmentOutsideSandbox() throws Exception {
		Map.Entry<String, String> variable = someEnvironmentVariable();
		AwkTestSupport.awkTest("ENVIRON holds the environment of the process")
				.script("BEGIN { printf \"%s\", ENVIRON[\"" + variable.getKey() + "\"] }")
				.expect(variable.getValue())
				.runAndAssert();
		assertEquals(variable.getValue(), new Awk().eval("ENVIRON[\"" + variable.getKey() + "\"]"));
	}

	@Test
	public void executePersistingGlobalsSharesUserGlobalsAcrossPrograms() throws Exception {
		Awk awk = new Awk();
		AwkProgram first = awk.compile("BEGIN { A = 1; B = 2; C = 3; print A, B, C }");
		AwkProgram second = awk.compile("BEGIN { D = C + 1; C = C + 10; print C, D }");
		AwkProgram third = awk.compile("BEGIN { print A, B, C, D }");

		try (AVM avm = awk.createAvm()) {
			assertEquals("1 2 3\n", executePersistent(avm, first));
			assertEquals("13 4\n", executePersistent(avm, second));
			assertEquals("1 2 13 4\n", executePersistent(avm, third));
		}
	}

	@Test
	public void executePersistingGlobalsRetainsGlobalsAcrossRepeatedRunsOfSameProgram() throws Exception {
		AwkProgram program = AWK.compile("BEGIN { count++; print count }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("1\n", executePersistent(avm, program));
			assertEquals("2\n", executePersistent(avm, program));
		}
	}

	@Test
	public void executeKeepsGlobalsUntilTheyAreCleared() throws Exception {
		AwkProgram assign = AWK.compile("BEGIN { A = 1 }");
		AwkProgram read = AWK.compile("BEGIN { print A }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("", executeNormally(avm, assign));
			assertEquals("1\n", executeNormally(avm, read));
			avm.clearGlobals();
			assertEquals("\n", executeNormally(avm, read));
		}
	}

	@Test
	public void executePersistingGlobalsImportsGlobalsFromPreviousExecute() throws Exception {
		AwkProgram first = AWK.compile("BEGIN { A = 1; B = 2; C = 3 }");
		AwkProgram second = AWK.compile("BEGIN { D = C + 1; C = C + 10 }");
		AwkProgram third = AWK.compile("BEGIN { print A, B, C, D }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("", executeNormally(avm, first));
			assertEquals("", executePersistent(avm, second));
			assertEquals("1 2 13 4\n", executePersistent(avm, third));
		}
	}

	@Test
	public void executePersistingGlobalsPersistsSeededCompiledAndUncompiledUserGlobals() throws Exception {
		AwkProgram seedNothing = AWK.compile("BEGIN { }");
		AwkProgram readValues = AWK.compile("BEGIN { print x, y }");
		Map<String, Object> overrides = new LinkedHashMap<String, Object>();
		overrides.put("x", Long.valueOf(4L));
		overrides.put("y", Long.valueOf(5L));

		try (AVM avm = AWK.createAvm()) {
			assertEquals(
					"",
					executePersistent(avm, seedNothing, Collections.<String>emptyList(), overrides, emptyInputSource()));
			assertEquals("4 5\n", executePersistent(avm, readValues));
		}
	}

	@Test
	public void executePersistingGlobalsIgnoresRuntimeArgumentAssignmentsWithCustomInput() throws Exception {
		// name=value runtime arguments belong to the ARGV file-list traversal,
		// which a custom InputSource replaces entirely: they are never applied,
		// so nothing is persisted for them either.
		AwkProgram seedFromRuntimeArguments = AWK.compile("BEGIN { print x } { x = x } END { print x }");
		AwkProgram readValue = AWK.compile("BEGIN { print x }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals(
					"\n\n",
					executePersistent(
							avm,
							seedFromRuntimeArguments,
							Collections.singletonList("x=1"),
							Collections.<String, Object>emptyMap(),
							new SingleRecordInputSource("record")));
			assertEquals("\n", executePersistent(avm, readValue));
		}
	}

	@Test
	public void settingsVariableIsTheInitialValueOfAGlobal() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("x", Long.valueOf(5L));
		Awk configuredAwk = new Awk(settings);
		AwkProgram mutate = configuredAwk.compile("BEGIN { print x; x++ }");
		AwkProgram read = configuredAwk.compile("BEGIN { print x }");

		try (AVM avm = configuredAwk.createAvm()) {
			assertEquals("5\n", executePersistent(avm, mutate));
			// what the program assigned is not replaced by the settings again
			assertEquals("6\n", executePersistent(avm, read));
			assertEquals("6\n", executePersistent(avm, mutate));
			avm.clearGlobals();
			assertEquals("5\n", executePersistent(avm, mutate));
		}
	}

	@Test
	public void executePersistingGlobalsRejectedBaselineFunctionNameDoesNotNormalizeMapValue() throws Exception {
		Map<Object, Object> data = new LinkedHashMap<>();
		data.put("items", Arrays.asList("aaa", "bbb", "ccc"));
		AwkSettings settings = new AwkSettings();
		settings.putVariable("payload", data);
		Awk configuredAwk = new Awk(settings);
		AwkProgram program = configuredAwk.compile("function payload(){ return 1 } BEGIN { print \"unused\" }");

		// refused like by any execution: a failure of the script, caused by the refusal
		try (AVM avm = configuredAwk.createAvm()) {
			AwkRuntimeException refused = assertThrows(AwkRuntimeException.class, () -> executePersistent(avm, program));
			assertTrue(refused.getCause() instanceof IllegalArgumentException);
		}

		assertTrue(data.get("items") instanceof List);
	}

	@Test
	public void executePersistingGlobalsRejectedOverrideFunctionNameDoesNotNormalizeMapValue() throws Exception {
		Map<Object, Object> data = new LinkedHashMap<>();
		data.put("items", Arrays.asList("aaa", "bbb", "ccc"));
		Map<String, Object> overrides = new LinkedHashMap<>();
		overrides.put("payload", data);
		AwkProgram program = AWK.compile("function payload(){ return 1 } BEGIN { print \"unused\" }");

		try (AVM avm = AWK.createAvm()) {
			AwkRuntimeException refused = assertThrows(
					AwkRuntimeException.class,
					() -> executePersistent(avm, program, Collections.<String>emptyList(), overrides, emptyInputSource()));
			assertTrue(refused.getCause() instanceof IllegalArgumentException);
		}

		assertTrue(data.get("items") instanceof List);
	}

	@Test
	public void executePersistingGlobalsAcceptsListSeedForArrayGlobal() throws Exception {
		Map<String, Object> overrides = new LinkedHashMap<>();
		overrides.put("arr", Arrays.asList("aaa", "bbb", "ccc"));
		AwkProgram program = AWK.compile("BEGIN { print arr[0], arr[2] }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals(
					"aaa ccc\n",
					executePersistent(avm, program, Collections.<String>emptyList(), overrides, emptyInputSource()));
		}
	}

	@Test
	public void executePersistingGlobalsDoesNotPersistBuiltInsAndKeepsArraysOnlyForGlobals() throws Exception {
		AwkProgram writeBuiltIn = AWK.compile("BEGIN { NR = 99; print NR }");
		AwkProgram readBuiltIn = AWK.compile("BEGIN { print NR }");
		AwkProgram readIgnoreCase = AWK.compile("BEGIN { print IGNORECASE + 0, match(\"Abc\", \"abc\") }");
		AwkProgram seedArrayAndLocal = AWK.compile("function seed(tmp) { tmp = 7; arr[\"x\"] = 9 } BEGIN { seed() }");
		AwkProgram readArrayAndLocal = AWK.compile("BEGIN { print arr[\"x\"]; print tmp }");
		Map<String, Object> ignoreCaseOverride = new LinkedHashMap<String, Object>();
		ignoreCaseOverride.put("IGNORECASE", Long.valueOf(1L));

		try (AVM avm = AWK.createAvm()) {
			assertEquals("99\n", executePersistent(avm, writeBuiltIn));
			assertEquals("0\n", executePersistent(avm, readBuiltIn));
			assertEquals(
					"1 1\n",
					executePersistent(
							avm,
							readIgnoreCase,
							Collections.<String>emptyList(),
							ignoreCaseOverride,
							emptyInputSource()));
			assertEquals("0 0\n", executePersistent(avm, readIgnoreCase));
			assertEquals("", executePersistent(avm, seedArrayAndLocal));
			assertEquals("9\n\n", executePersistent(avm, readArrayAndLocal));
		}
	}

	@Test
	public void executePersistingGlobalsPersistsMutationsBeforeExitAndIoFailure() throws Exception {
		AwkProgram exitProgram = AWK.compile("BEGIN { A = 3; exit 7 }");
		AwkProgram increment = AWK.compile("{ A++ }");
		AwkProgram readA = AWK.compile("BEGIN { print A }");

		try (AVM avm = AWK.createAvm()) {
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), java.util.Locale.US));
			ExitException exit = assertThrows(
					ExitException.class,
					() -> avm.executePersistingGlobals(exitProgram, emptyInputSource()));
			assertEquals(7, exit.getCode());
			assertEquals("3\n", executePersistent(avm, readA));

			avm.clearPersistentGlobals();
			avm.setAwkSink(new AppendableAwkSink(new StringBuilder(), java.util.Locale.US));
			IOException io = assertThrows(
					IOException.class,
					() -> avm.executePersistingGlobals(increment, new ThrowingAfterFirstRecordInputSource()));
			assertEquals("boom", io.getMessage());
			assertEquals("1\n", executePersistent(avm, readA));
		}
	}

	@Test
	public void clearPersistentGlobalsRemovesOnlyPersistentUserGlobals() throws Exception {
		AwkProgram assign = AWK.compile("BEGIN { A = 1 }");
		AwkProgram read = AWK.compile("BEGIN { print A }");

		try (AVM avm = AWK.createAvm()) {
			assertEquals("", executePersistent(avm, assign));
			avm.clearPersistentGlobals();
			assertEquals("\n", executePersistent(avm, read));
			assertEquals("\n", executeNormally(avm, read));
		}
	}

	@Test
	public void persistentMemorySnapshotRestoresGlobalsIntoAnotherAvm() throws Exception {
		AwkProgram assign = AWK.compile("BEGIN { arr[\"x\"] = 9; total = 7 }");
		AwkProgram read = AWK.compile("BEGIN { print total, arr[\"x\"] }");

		Map<String, Object> snapshot;
		try (AVM writer = AWK.createAvm()) {
			assertEquals("", executePersistent(writer, assign));
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			try (ObjectOutputStream oos = new ObjectOutputStream(bytes)) {
				oos.writeObject(writer.snapshotPersistentMemory());
			}
			try (ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
				@SuppressWarnings("unchecked")
				Map<String, Object> restoredSnapshot = (Map<String, Object>) ois.readObject();
				snapshot = restoredSnapshot;
			}
		}

		try (AVM reader = AWK.createAvm()) {
			reader.restorePersistentMemory(snapshot);
			assertEquals("7 9\n", executePersistent(reader, read));
		}
	}

	private static String executePersistent(AVM avm, AwkProgram program) throws Exception {
		return executePersistent(
				avm,
				program,
				Collections.<String>emptyList(),
				Collections.<String, Object>emptyMap(),
				emptyInputSource());
	}

	private static String executePersistent(
			AVM avm,
			AwkProgram program,
			List<String> arguments,
			Map<String, Object> variableOverrides,
			InputSource inputSource)
			throws Exception {
		StringBuilder out = new StringBuilder();
		avm.setAwkSink(new AppendableAwkSink(out, java.util.Locale.US));
		avm.executePersistingGlobals(program, inputSource, arguments, variableOverrides);
		return out.toString();
	}

	private static String executeNormally(AVM avm, AwkProgram program) throws Exception {
		StringBuilder out = new StringBuilder();
		avm.setAwkSink(new AppendableAwkSink(out, java.util.Locale.US));
		avm.execute(program, emptyInputSource(), Collections.<String>emptyList(), null);
		return out.toString();
	}

	private static final InputSource EMPTY_INPUT_SOURCE = new InputSource() {
		@Override
		public boolean nextRecord() {
			return false;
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

	private static InputSource emptyInputSource() {
		return EMPTY_INPUT_SOURCE;
	}

	private static final class ThrowingAfterFirstRecordInputSource implements InputSource {
		private boolean firstRecordAvailable = true;

		@Override
		public boolean nextRecord() throws IOException {
			if (firstRecordAvailable) {
				firstRecordAvailable = false;
				return true;
			}
			throw new IOException("boom");
		}

		@Override
		public String getRecordText() {
			return "row";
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

	private static final class SingleRecordInputSource implements InputSource {
		private final String record;
		private boolean consumed;

		private SingleRecordInputSource(String record) {
			this.record = record;
		}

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
			return consumed ? record : null;
		}

		@Override
		public List<String> getFields() {
			return consumed ? Collections.singletonList(record) : null;
		}

		@Override
		public boolean isFromFilenameList() {
			return false;
		}
	}

	private static final class StructuredOutputSink extends AwkSink {

		private final List<List<Object>> printedValues = new ArrayList<>();
		private final List<String> printfFormats = new ArrayList<>();
		private final List<List<Object>> printfValues = new ArrayList<>();
		private final ByteArrayOutputStream rawOutput = new ByteArrayOutputStream();
		private final PrintStream printStream = new PrintStream(rawOutput, true);

		@Override
		public void print(String ofs, String ors, String ofmt, Object... values) {
			printedValues.add(Arrays.asList(Arrays.copyOf(values, values.length)));
		}

		@Override
		public void printf(String ofs, String ors, String ofmt, String convfmt, String format, Object... values) {
			printfFormats.add(format);
			printfValues.add(Arrays.asList(Arrays.copyOf(values, values.length)));
		}

		@Override
		public PrintStream getPrintStream() {
			return printStream;
		}
	}

	@Test
	public void sandboxSkipsArgcAndArgvOffsetsWhenUnreferenced() throws Exception {
		AwkTestSupport.awkTest("sandbox with unreferenced ARGC/ARGV still processes stdin")
				.withAwk(new SandboxedAwk())
				.script("{ print \"got:\" $0 }")
				.stdin("hello\n")
				.expect("got:hello\n")
				.runAndAssert();
	}

	@Test
	public void systemStderrMergesIntoOutputByDefault() throws Exception {
		String output = new Awk().script("BEGIN { system(\"echo stderrText >&2\") }").execute();
		assertTrue("subprocess stderr should be merged into main output", output.contains("stderrText"));
	}

	@Test
	public void systemStderrGoesToExplicitErrorStream() throws Exception {
		ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
		PrintStream errStream = new PrintStream(errBytes, true, StandardCharsets.UTF_8.name());
		String output = new Awk().script("BEGIN { system(\"echo stderrText >&2\") }").errorStream(errStream).execute();
		assertFalse("subprocess stderr should not appear in main output", output.contains("stderrText"));
		assertTrue(
				"subprocess stderr should appear in error stream",
				errBytes.toString(StandardCharsets.UTF_8.name()).contains("stderrText"));
	}

	/**
	 * An array given to the script is copied once when the script uses it,
	 * whether it is a per-call variable (issue #726) or a settings-level one
	 * (issue #728), and a settings-level one is not copied at all when the
	 * script does not use it.
	 */
	@Test
	public void variableArrayIsCopiedOnce() throws Exception {
		java.lang.management.ThreadMXBean bean = java.lang.management.ManagementFactory.getThreadMXBean();
		assumeTrue(bean instanceof com.sun.management.ThreadMXBean);
		com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) bean;
		assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());

		List<List<String>> table = new ArrayList<>();
		for (int r = 0; r < 20_000; r++) {
			table.add(Arrays.asList("1", "2", "3", "4", "5", "6", "7", "8", "9", "10"));
		}
		Map<String, Object> variables = Collections.<String, Object>singletonMap("t", table);
		AwkSettings settings = new AwkSettings();
		settings.setVariables(variables);
		Awk perCall = new Awk();
		Awk settingsLevel = new Awk(settings);
		AwkProgram unused = perCall.compile("BEGIN { x = 1 }");
		AwkProgram used = perCall.compile("BEGIN { x = t[0][0] }");

		long perCallUnused = leastAllocation(threads, () -> perCall.script(unused).variables(variables).execute());
		long perCallUsed = leastAllocation(threads, () -> perCall.script(used).variables(variables).execute());
		long settingsUnused = leastAllocation(threads, () -> settingsLevel.script(unused).execute());
		long settingsUsed = leastAllocation(threads, () -> settingsLevel.script(used).execute());

		// one copy: a per-call array is copied whether it is used or not
		assertTrue(perCallUsed + " bytes allocated, against " + perCallUnused, perCallUsed < perCallUnused * 1.3);
		assertTrue(settingsUsed + " bytes allocated, against " + perCallUsed, settingsUsed < perCallUsed * 1.3);
		// no copy
		assertTrue(settingsUnused + " bytes allocated, against " + perCallUnused, settingsUnused < perCallUnused * 0.3);
	}

	/**
	 * Returns the least number of bytes that the current thread allocates in
	 * one of several runs: no JIT warm-up or stray allocation in it.
	 */
	private static long leastAllocation(com.sun.management.ThreadMXBean threads, Callable<?> run) throws Exception {
		long thread = Thread.currentThread().getId();
		long least = Long.MAX_VALUE;
		for (int i = 0; i < 5; i++) {
			long start = threads.getThreadAllocatedBytes(thread);
			run.call();
			least = Math.min(least, threads.getThreadAllocatedBytes(thread) - start);
		}
		return least;
	}
}
