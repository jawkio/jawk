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

import io.jawk.backend.AVM;
import io.jawk.ext.GawkExtension;
import io.jawk.jrt.JavaStringFormatAwkSink;
import io.jawk.util.AwkSettings;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Locale;
import java.util.Map;
import org.junit.Test;

/**
 * Tests that AWK scripts compute with integers of any size, without any option,
 * and with the decimal numbers that Java hands over.
 */
public class BigNumberTest {

	private static final String FACTORIAL_30 = "265252859812191058636308480000000";

	@Test
	public void integersGrowBeyond64Bits() throws Exception {
		AwkTestSupport.awkTest("30! is exact")
				.script("BEGIN { f = 1; for (i = 2; i <= 30; i++) f *= i; print f; print f / (29 * 30), f % 1000007 }")
				.expectLines(FACTORIAL_30, "304888344611713860501504000000 790627")
				.runAndAssert();
		AwkTestSupport.awkTest("++ and -- cross the 64-bit limits both ways")
				.script(
						"BEGIN { x = 9223372036854775807; print x++, x++, x; print --x, --x, --x; a[1] = x; a[1] += 2; print a[1]++, a[1];"
								+ " y = -9223372036854775808; print --y, ++y }")
				.expectLines(
						"9223372036854775807 9223372036854775808 9223372036854775809",
						"9223372036854775808 9223372036854775807 9223372036854775806",
						"9223372036854775808 9223372036854775809",
						"-9223372036854775809 -9223372036854775808")
				.runAndAssert();
		AwkTestSupport.awkTest("Powers are exact, folded or not")
				.script("BEGIN { n = 3; print 3 ^ 50, n ^ 50, (3 ^ 50 == n ^ 50), 2 ^ 53 + 1; n ^= 41; print n }")
				.expectLines("717897987691852588770249 717897987691852588770249 1 9007199254740993", "36472996377170786403")
				.runAndAssert();
		AwkTestSupport.awkTest("gawk's sum of three cubes, which takes -M there")
				.script("BEGIN { x = -80538738812075974; y = 80435758145817515; z = 12602123297335631; print x^3 + y^3 + z^3 }")
				.expectLines("42")
				.runAndAssert();
		AwkTestSupport.awkTest("gawk's 5^4^3^2, which takes -M there")
				.script("BEGIN { x = 5^4^3^2; print length(x), substr(x, 1, 20), substr(x, length(x) - 19) }")
				.expectLines("183231 62060698786608744707 92256259918212890625")
				.runAndAssert();
	}

	@Test
	public void integersOfTheInputAreExact() throws Exception {
		AwkTestSupport.awkTest("Large identifiers do not collide, and add up exactly")
				.script("{ s += $1; print ($1 == $2), ($1 < $2) } END { print s; printf \"%d\\n\", $2 }")
				.stdin("12345678901234567890 12345678901234567891\n9007199254740993 9007199254740992\n")
				.expectLines("0 1", "0 0", "12354686100489308883", "9007199254740992")
				.runAndAssert();
		AwkTestSupport.awkTest("The text of a field does not change")
				.script("{ x = $1; print x, x + 0, $2 + 0, -$2, $3 + 0 }")
				.stdin("00123456789012345678901234567890 +5 1e3\n")
				.expectLines("00123456789012345678901234567890 123456789012345678901234567890 5 -5 1000")
				.runAndAssert();
		AwkTestSupport.awkTest("A variable assigned on the command line is an exact integer")
				.script("{ print v * 10 }")
				.stdin("x\n")
				.preassign("v", "12345678901234567890")
				.expectLines("123456789012345678900")
				.runAndAssert();
	}

	@Test
	public void ordinaryNumbersAreUnchanged() throws Exception {
		AwkTestSupport.awkTest("Fractions remain floating-point numbers, printed with OFMT and CONVFMT")
				.script(
						"{ print 0.1 + 0.2 == 0.3, 1 / 3, 1234567.891 + 0, $1 * 2, 2 ^ 0.5, 2 ^ -1, 1e300 * 1e300, 2 ^ 64 * 0.5; printf \"%.1f %.1f\\n\", -$2, -undefined }")
				.stdin("3.14159265358979323846 0\n")
				.expectLines("0 0.333333 1.23457e+06 6.28319 1.41421 0.5 inf 9223372036854775808", "-0.0 -0.0")
				.runAndAssert();
	}

	@Test
	public void digitsOfALargeIntegerCanBeExtracted() throws Exception {
		AwkTestSupport.awkTest("int(n / 10) and n % 10 lose no digit")
				.script("BEGIN { for (n = 123456789012345678901234567890; n > 0; n = int(n / 10)) s = s (n % 10); print s }")
				.expectLines("098765432109876543210987654321")
				.runAndAssert();
		AwkTestSupport.awkTest("A 64-bit hash (FNV-1a) is exact")
				.script(
						"BEGIN { h = 14695981039346656037; s = \"foobar\"; m = 2 ^ 32;"
								+ " c[\"f\"] = 102; c[\"o\"] = 111; c[\"b\"] = 98; c[\"a\"] = 97; c[\"r\"] = 114;"
								+ " for (i = 1; i <= length(s); i++) { b = h % 256; x = xor(b, c[substr(s, i, 1)]); h = ((h - b + x) * 1099511628211) % 2 ^ 64 }"
								+ " printf \"%x\\n\", h }"
								+ " function xor(a, b,   r, p) { r = 0; for (p = 1; p < 256; p *= 2) { if (a % 2 != b % 2) r += p; a = int(a / 2); b = int(b / 2) } return r }")
				.expectLines("85944171f73967e8")
				.runAndAssert();
	}

	@Test
	public void quotientsOfConstantsAreThoseOfVariables() throws Exception {
		AwkTestSupport.awkTest("Constant folding does not round a quotient")
				.script(
						"BEGIN { x = 9223372036854775807; y = 2 ^ 100 + 1;"
								+ " print int(9223372036854775807 / 10), int(x / 10), 9223372036854775807 / 2 == x / 2;"
								+ " print int((2 ^ 100 + 1) / 3), int(y / 3) }")
				.expectLines(
						"922337203685477580 922337203685477580 1",
						"422550200076076467165567735125 422550200076076467165567735125")
				.runAndAssert();
		AwkTestSupport.awkTest("int(a / b) and a % b agree next to a multiple")
				.script("{ q = $1 / $2; q = int(q); print q, $1 - q * $2, $1 % $2, int($1 / $2), int(1 + $1 / $2) - 1 }")
				.stdin("2946959183520392373 686142404\n2102433049559646863 700811016519882288\n")
				.expectLines("4294967293 1 1 4294967293 4294967293", "2 700811016519882287 700811016519882287 2 2")
				.runAndAssert();
	}

	@Test
	public void quotientsHaveAnExactIntegerPart() throws Exception {
		AwkTestSupport.awkTest("int() gives the same integer whatever the expression around the quotient")
				.script(
						"BEGIN { OFMT = \"%.2f\"; t = int(1766700000123456789 / 10); print t, t / 1e8, 176670000012345678 / 1e8;"
								+ " x = 10 ^ 17 / 7; print x, typeof(x), int(x), int(10 ^ 17 / 7), int(1 + 10 ^ 17 / 7); a[x] = 1; for (k in a) print k;"
								+ " y = int(10 ^ 30 / 7); print (sqrt(y * y) == y), y * 0.1 }")
				.withExtensions(new GawkExtension())
				.expectLines(
						"176670000012345678 1766700000.12 1766700000.12",
						"14285714285714285 number 14285714285714285 14285714285714285 14285714285714286",
						"14285714285714285",
						"1 14285714285714287003619557376")
				.runAndAssert();
		Awk awk = new Awk();
		assertEquals(14285714285714285L, awk.eval("10 ^ 17 / 7"));
		assertEquals(4611686018427387903L, awk.compileExpression("9223372036854775807 / 2").getConstantValue());
		assertEquals(new BigInteger("393530540239137101141"), awk.eval("2 ^ 70 / 3"));
		assertEquals(Double.valueOf(1000000 / 3.0), awk.eval("10 ^ 6 / 3"));
	}

	@Test
	public void bigIntegersWorkWhereverNumbersDo() throws Exception {
		AwkTestSupport.awkTest("Subscripts, strings, truth, fields and types")
				.script(
						"{ n = 10 ^ 20; a[n] = \"x\"; print a[\"100000000000000000000\"], (n in a), n \"\", length(n), (n ? \"true\" : \"false\"), typeof(n);"
								+ " $2 = n; $2 += 1; print; print index(n, 1), substr(n, 1, 3), int(n), sqrt(n * n), -n, !n;"
								+ " a[1, n] = 1; for (k in a) if (split(k, p, SUBSEP) == 2) print p[2] + 1 }")
				.stdin("a b\n")
				.withExtensions(new GawkExtension())
				.expectLines(
						"x 1 100000000000000000000 21 true number",
						"a 100000000000000000001",
						"1 100 100000000000000000000 100000000000000000000 -100000000000000000000 0",
						"100000000000000000001")
				.runAndAssert();
		AwkTestSupport.awkTest("strtonum() and asort() of the gawk extension")
				.script(
						"BEGIN { print strtonum(\"0x1F12233445566778DFEF\"), strtonum(\"12345678901234567890\"), typeof(strtonum(\"0xFFFFFFFFFFFFFFFFFF\"));"
								+ " n = split(\"12345678901234567892 9 12345678901234567890 12345678901234567891\", a); asort(a);"
								+ " for (i = 1; i <= n; i++) printf \"%s \", a[i]; print \"\" }")
				.withExtensions(new GawkExtension())
				.expectLines(
						"146727939091013295464431 12345678901234567890 number",
						"9 12345678901234567890 12345678901234567891 12345678901234567892 ")
				.runAndAssert();
	}

	@Test
	public void decimalsComputeAsDecimals() throws Exception {
		AwkTestSupport.awkTest("A BigDecimal, and what is computed from it, is a decimal number")
				.script(
						"BEGIN { print price, price + 0, price * 3, price * 1.1, price / 3; t += price; t += 0.01; print t, (t == 0.21), typeof(t);"
								+ " print int(big * 100 + 0.5) / 100; a[price * 5] = 1; print (1 in a); printf \"%.3f %d\\n\", big, big }")
				.withExtensions(new GawkExtension())
				.preassign("price", new BigDecimal("0.20"))
				.preassign("big", new BigDecimal("1234567.891"))
				.expectLines(
						"0.20 0.2 0.6 0.22 0.06666666666666666666666666666666667",
						"0.21 1 number",
						"1234567.89",
						"1",
						"1234567.891 1234567")
				.runAndAssert();
		AwkSettings settings = new AwkSettings();
		settings.setLocale(Locale.FRANCE);
		AwkTestSupport.awkTest("A computed decimal prints with the separator of the locale, as any number")
				.script("BEGIN { print price, price * 2, 1.5 }")
				.withAwk(new Awk(settings))
				.preassign("price", new BigDecimal("0.20"))
				.expectLines("0.20 0,4 1,5")
				.runAndAssert();
	}

	@Test
	public void computedDecimalsFollowTheOfmtOfTheScript() throws Exception {
		AwkTestSupport.awkTest("OFMT applies to a computed BigDecimal once the script changes it")
				.script(
						"BEGIN { old = OFMT; q = n / 3; print q; OFMT = \"%.15g\"; print q, -q, q * 3, n * 1, n * 2, d, d * 1, 1 / 4;"
								+ " print q > \"/dev/stdout\"; OFMT = \"%.2f\"; print q, n * 2, d, d * 1; print q \"\"; OFMT = old; print q }")
				.preassign("n", new BigDecimal("212.00"))
				.preassign("d", new BigDecimal("0.12345678901234567890"))
				.expectLines(
						"70.66666666666666666666666666666667",
						"70.6666666666667 -70.6666666666667 212 212 424 0.12345678901234567890 0.123456789012346 0.25",
						"70.6666666666667",
						"70.67 424 0.12345678901234567890 0.12",
						"70.66666666666666666666666666666667",
						"70.66666666666666666666666666666667")
				.runAndAssert();
		AwkSettings settings = new AwkSettings();
		settings.setLocale(Locale.FRANCE);
		AwkTestSupport.awkTest("OFMT set from outside applies too, with the separator of the locale")
				.script("BEGIN { print n / 3 }")
				.withAwk(new Awk(settings))
				.preassign("OFMT", "%.3f")
				.preassign("n", new BigDecimal("212"))
				.expectLines("70,667")
				.runAndAssert();
	}

	@Test
	public void computedDecimalsAreNumbersWhereverTheyGo() throws Exception {
		AwkTestSupport.awkTest("A special variable takes the text of a computed number, and that of a Java number")
				.script(
						"BEGIN { print 1, 2; OFS = price * 2; print 1, 2; SYMTAB[\"OFS\"] = price * 4; print 1, 2; OFS = price; print 1, 2;"
								+ " FS = thousand * 1; $0 = \"a1000b\"; print $2 }")
				.preassign("OFS", new BigDecimal("0.50"))
				.preassign("price", new BigDecimal("12.50"))
				.preassign("thousand", new BigDecimal("1E+3"))
				.expectLines("10.502", "1252", "1502", "112.502", "b")
				.runAndAssert();
		AwkTestSupport.awkTest("strtonum() returns a number")
				.script(
						"BEGIN { print strtonum(price), typeof(strtonum(price)), strtonum(price * 3), typeof(strtonum(price * 3)) }")
				.withExtensions(new GawkExtension())
				.preassign("price", new BigDecimal("12.50"))
				.expectLines("12.5 number 37.5 number")
				.runAndAssert();
	}

	@Test
	public void javaGetsBigNumbersBack() throws Exception {
		Awk awk = new Awk();
		BigInteger integer = new BigInteger("12345678901234567890");
		BigDecimal decimal = new BigDecimal("12.50");
		try (AVM avm = awk.createAvm()) {
			avm.assignVariable("i", integer);
			avm.assignVariable("d", decimal);
			avm.assignVariable("small", BigInteger.TEN);
			assertEquals(integer, avm.eval(awk.compileExpression("i")));
			assertEquals(integer.add(BigInteger.ONE), avm.eval(awk.compileExpression("i + 1")));
			assertEquals(10L, avm.eval(awk.compileExpression("small")));
			assertEquals(decimal, avm.eval(awk.compileExpression("d")));
			assertEquals(new BigDecimal("12.75"), avm.eval(awk.compileExpression("d + 0.25")));
			assertEquals(25L, avm.eval(awk.compileExpression("d * 2")));
			assertEquals("a12.50", avm.eval(awk.compileExpression("\"a\" d")));
		}
		AwkExpression constant = awk.compileExpression("10 ^ 20 + 1");
		assertEquals(new BigInteger("100000000000000000001"), constant.getConstantValue());
	}

	@Test
	public void bigNumbersSurviveSerialization() throws Exception {
		Awk awk = new Awk();
		Map<String, Object> memory;
		try (AVM avm = awk.createAvm()) {
			avm.assignVariable("d", new BigDecimal("12.50"));
			awk.script("BEGIN { i = 2 ^ 70; e = d * 1.1; a[1] = i }").avm(avm).execute();
			memory = roundTrip(avm.snapshotPersistentMemory());
		}
		try (AVM avm = awk.createAvm()) {
			avm.restorePersistentMemory(memory);
			AwkExpression text = roundTrip(awk.compileExpression("i + 1000000000000000000000 \" \" d \" \" e \" \" a[1]"));
			assertEquals("2180591620717411303424 12.50 13.75 1180591620717411303424", avm.eval(text));
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> T roundTrip(T value) throws Exception {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
			out.writeObject(value);
		}
		try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
			return (T) in.readObject();
		}
	}

	@Test(timeout = 30000)
	public void numbersThatGrowWithoutEndBecomeInfinite() throws Exception {
		AwkTestSupport.awkTest("The usual search for the largest number ends")
				.script("BEGIN { x = 2; while (x * x > x) x = x * x; print x * x }")
				.expectLines("inf")
				.runAndAssert();
		AwkTestSupport.awkTest("A hash without a modulus")
				.script("BEGIN { for (i = 0; i < 1000000; i++) h = h * 65599 + 97; print h }")
				.expectLines("inf")
				.runAndAssert();
	}

	@Test
	public void bigNumbersReachStringFormat() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		JavaStringFormatAwkSink sink = new JavaStringFormatAwkSink(out, Locale.US);
		assertEquals(
				"100000000000000000000 25 12.50 12.50",
				sink.sprintf(
						"%.6g",
						"%d %d %.2f %s",
						new BigInteger("100000000000000000000"),
						new BigDecimal("25.00"),
						new BigDecimal("12.5"),
						new BigDecimal("12.50")));
	}
}
