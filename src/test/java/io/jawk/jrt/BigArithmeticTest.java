package io.jawk.jrt;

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
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.Test;

/**
 * Tests the arithmetic, the comparisons and the conversions of integers beyond
 * 64 bits and of decimal numbers, in {@link JRT}, {@link BigArithmetic},
 * {@link StrNum} and {@link AwkPrintf}.
 */
public class BigArithmeticTest {

	private static final BigInteger LONG_MIN = BigInteger.valueOf(Long.MIN_VALUE);

	private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

	/** What a computed integer must be: a Long when it fits, a BigInteger otherwise. */
	private static Number canonical(BigInteger value) {
		return value.compareTo(LONG_MIN) >= 0 && value.compareTo(LONG_MAX) <= 0 ?
				(Number) Long.valueOf(value.longValue()) :
				value;
	}

	private static String toAwkString(Object number) {
		return AwkPrintf.toAwkString(number, "%.6g", Locale.US);
	}

	private static BigDecimal decimal(String digits) {
		return new BigDecimal(digits);
	}

	private static BigInteger integer(String digits) {
		return new BigInteger(digits);
	}

	private static void assertNumberEquals(String expected, Object actual) {
		assertTrue(actual + " should be a BigDecimal", actual instanceof BigDecimal);
		assertEquals(expected, AwkPrintf.toAwkString(actual, "%.6g", Locale.US));
	}

	@Test
	public void integerArithmeticMatchesBigInteger() {
		Random random = new Random(42);
		List<BigInteger> values = new ArrayList<BigInteger>();
		for (long limit : new long[] {
				0L,
				1L,
				2L,
				1L << 31,
				1L << 32,
				3037000499L,
				1L << 53,
				1L << 62,
				Long.MAX_VALUE,
				Long.MIN_VALUE }) {
			for (int delta = -2; delta <= 2; delta++) {
				values.add(BigInteger.valueOf(limit).add(BigInteger.valueOf(delta)));
				values.add(BigInteger.valueOf(limit).add(BigInteger.valueOf(delta)).negate());
			}
		}
		for (int bits = 1; bits <= 200; bits += 3) {
			BigInteger value = new BigInteger(bits, random);
			values.add(value);
			values.add(value.negate());
		}
		for (BigInteger a : values) {
			Number x = canonical(a);
			for (BigInteger b : values) {
				Number y = canonical(b);
				String operands = a + ", " + b;
				assertEquals(operands, canonical(a.add(b)), JRT.add(x, y));
				assertEquals(operands, canonical(a.subtract(b)), JRT.subtract(x, y));
				assertEquals(operands, canonical(a.multiply(b)), JRT.multiply(x, y));
				if (b.signum() != 0) {
					BigInteger[] quotientAndRemainder = a.divideAndRemainder(b);
					assertEquals(operands, canonical(quotientAndRemainder[1]), JRT.mod(x, y));
					Object quotient = JRT.divide(x, y);
					if (quotientAndRemainder[1].signum() == 0) {
						assertEquals(operands, canonical(quotientAndRemainder[0]), quotient);
					} else {
						// The integer part of x / y is exact, also when x / y is not
						assertEquals(
								operands,
								quotientAndRemainder[0].toString(),
								AwkPrintf.toAwkString(integerQuotient(x, y), "%.6g", Locale.US));
						// a - int(a / b) * b is a % b
						Object product = JRT.multiply(integerQuotient(x, y), y);
						assertTrue(operands, JRT.compare2(JRT.subtract(x, product), JRT.mod(x, y), 0));
					}
				}
				for (int mode = -1; mode <= 1; mode++) {
					assertEquals(operands, Integer.signum(a.compareTo(b)) == mode, JRT.compare2(x, y, mode));
				}
				assertEquals(operands, Integer.signum(a.compareTo(b)), Integer.signum(JRT.orderNumbers(x, y)));
				// The text of an input computes as the number does
				assertEquals(operands, canonical(a.add(b)), JRT.add(new StrNum(a.toString()), new StrNum(b.toString())));
				assertEquals(operands, canonical(a.multiply(b)), JRT.multiply(x, new StrNum(b.toString())));
				assertEquals(operands, a.equals(b), JRT.compare2(new StrNum(a.toString()), y, 0));
			}
			assertEquals(canonical(a.negate()), JRT.negate(x));
			assertEquals(canonical(a.add(BigInteger.ONE)), JRT.inc(x));
			assertEquals(canonical(a.subtract(BigInteger.ONE)), JRT.dec(x));
			assertEquals(x, JRT.truncate(x));
			assertEquals(x, JRT.toNumber(a.toString()));
			assertEquals(a.toString(), AwkPrintf.toAwkString(x, "%.6g", Locale.US));
			assertEquals(a.toString(), AwkPrintf.sprintf("%d", x));
			assertEquals(a.toString(), AwkPrintf.sprintf("%.0f", x));
		}
	}

	@Test
	public void powersOfIntegersMatchBigInteger() {
		for (long base : new long[] {
				-10,
				-3,
				-2,
				-1,
				0,
				1,
				2,
				3,
				7,
				10,
				31,
				1000003,
				94906267,
				1L << 32,
				1L << 53,
				Long.MAX_VALUE }) {
			for (int exponent = 0; exponent < 70; exponent++) {
				assertEquals(
						base + "^" + exponent,
						canonical(BigInteger.valueOf(base).pow(exponent)),
						JRT.pow(base, (long) exponent));
			}
		}
		assertEquals(new AwkDecimal(5, 1), JRT.pow(2L, -1L));
		assertEquals(Double.valueOf(Math.sqrt(2)), JRT.pow(2L, 0.5));
		// The parity of an exponent that a double does not hold
		assertEquals(-1L, JRT.pow(-1L, 9007199254740993L));
		assertEquals(1L, JRT.pow(-1L, integer("100000000000000000000")));
		assertEquals(0L, JRT.pow(0L, integer("100000000000000000001")));
		assertEquals(1L, JRT.pow(1L, integer("100000000000000000001")));
	}

	@Test
	public void integersTooLargeToStayExactAreDoubles() {
		assertEquals(BigInteger.ONE.shiftLeft(1000000), JRT.pow(2L, 1000000L));
		assertEquals(Double.POSITIVE_INFINITY, JRT.pow(2L, 2000000L));
		assertEquals(Double.POSITIVE_INFINITY, JRT.pow(9L, 999999999999L));
		assertEquals(Double.NEGATIVE_INFINITY, JRT.pow(-9L, 999999999999L));
		assertEquals(Double.POSITIVE_INFINITY, JRT.pow(9L, integer("999999999999999999999")));
		Object x = JRT.pow(2L, 600000L);
		assertEquals(Double.POSITIVE_INFINITY, JRT.multiply(x, x));
		assertEquals(Double.NEGATIVE_INFINITY, JRT.multiply(x, JRT.negate(x)));
		Object largest = JRT.subtract(JRT.pow(2L, 1048575L), 1L);
		assertTrue(JRT.add(largest, largest) instanceof BigInteger);
		assertEquals(Double.POSITIVE_INFINITY, JRT.multiply(largest, 4L));
		char[] digits = new char[400000];
		Arrays.fill(digits, '7');
		assertEquals(Double.POSITIVE_INFINITY, JRT.toNumber(new String(digits)));
		assertEquals(Double.NEGATIVE_INFINITY, JRT.toNumber("-" + new String(digits)));
	}

	/** Computes {@code int(a / b)}. */
	private static Object integerQuotient(Object a, Object b) {
		return JRT.truncate(JRT.divide(a, b));
	}

	@Test
	public void divisionGivesTheMostUsefulType() {
		assertEquals(new AwkDecimal(25, 1), JRT.divide(5L, 2L));
		assertEquals(Double.valueOf(1.0 / 3.0), JRT.divide(1L, 3L));
		assertEquals(Double.valueOf(1e30 / 7e29), JRT.divide(JRT.pow(10L, 30L), JRT.multiply(7L, JRT.pow(10L, 29L))));
		assertEquals(Long.valueOf(10L), JRT.divide(JRT.pow(10L, 30L), JRT.pow(10L, 29L)));
		// Neither operand fits in a double, but the quotient does
		assertEquals(new AwkDecimal(4, 1), JRT.divide(JRT.pow(10L, 400L), JRT.multiply(25L, JRT.pow(10L, 399L))));
		// A double has no fractional part from 2^53
		assertEquals(922337203685477580L, JRT.divide(Long.MAX_VALUE, 10L));
		assertEquals(Double.valueOf(9007199254740991.0), JRT.divide(18014398509481983L, 2L));
		assertEquals(9007199254740992L, JRT.divide(18014398509481985L, 2L));
		assertEquals(922337203685477580L, integerQuotient(Long.MAX_VALUE, 10L));
		assertEquals(Double.POSITIVE_INFINITY, JRT.divide(JRT.pow(10L, 30L), 0L));
		assertEquals(Double.NEGATIVE_INFINITY, JRT.divide(decimal("-1.5"), 0L));
		assertTrue(((Double) JRT.mod(JRT.pow(10L, 30L), 0L)).isNaN());
		assertTrue(((Double) JRT.mod(decimal("1.5"), 0L)).isNaN());
	}

	@Test
	public void decimalArithmeticIsDecimal() {
		assertNumberEquals("0.3", JRT.add(decimal("0.1"), decimal("0.2")));
		// A double is the decimal number it prints as
		assertNumberEquals("0.3", JRT.add(decimal("0.1"), 0.2));
		assertNumberEquals("0.3", JRT.add(0.1, decimal("0.2")));
		assertNumberEquals("-0.1", JRT.subtract(decimal("0.1"), 0.2));
		assertNumberEquals("1358024.6801", JRT.multiply(decimal("1234567.891"), 1.1));
		assertNumberEquals("25", JRT.multiply(decimal("12.50"), 2L));
		assertNumberEquals("0.3333333333333333333333333333333333", JRT.divide(decimal("1.0"), 3L));
		assertNumberEquals("0.5", JRT.mod(decimal("12.5"), 3L));
		assertNumberEquals("-0.5", JRT.mod(decimal("-12.5"), 3L));
		assertNumberEquals("2.25", JRT.pow(decimal("1.5"), 2L));
		assertNumberEquals("0.25", JRT.pow(decimal("2.0"), -2L));
		assertNumberEquals("-1.5", JRT.negate(decimal("1.5")));
		assertNumberEquals("-1", JRT.truncate(decimal("-1.9")));
		assertNumberEquals("0", JRT.truncate(decimal("-0.9")));
		assertNumberEquals("100000000000000000000.5", JRT.add(integer("100000000000000000000"), decimal("0.5")));
		assertNumberEquals("2.5", JRT.add(new StrNum(decimal("1.50")), "1"));
	}

	@Test
	public void decimalPrecisionIsBounded() {
		// As many digits as the operands have, or 34
		String digits = "1234567890123456789012345678901234567890.5";
		assertNumberEquals(digits, JRT.add(decimal(digits), 0L));
		Object x = decimal("1.1");
		for (int i = 0; i < 1000; i++) {
			x = JRT.divide(JRT.multiply(x, decimal("1.0123456789")), decimal("1.0123456788"));
		}
		assertTrue(((BigDecimal) x).precision() <= 34);
	}

	@Test
	public void decimalIntegersComputeExactly() {
		Object a = decimal("999999999999999999999999999999999999999999999999999999999999");
		Object b = decimal("70000000000000000000000000000000000000000001");
		Object quotient = integerQuotient(a, b);
		assertNumberEquals(integer(a.toString()).divide(integer(b.toString())).toString(), quotient);
		assertTrue(JRT.compare2(JRT.subtract(a, JRT.multiply(quotient, b)), JRT.mod(a, b), 0));
		assertEquals(integer(a.toString()).pow(3).toString(), JRT.pow(a, 3L).toString());
		assertNumberEquals("1428571428571428571428571428571428571428", JRT.truncate(JRT.divide(decimal("1E+40"), 7L)));
		assertEquals("1E+400000", toAwkString(JRT.add(decimal("1E+400000"), 1L)));
	}

	@Test
	public void quotientsAreRoundedOnce() {
		assertEquals(
				Math.nextUp(1.0),
				JRT.divide(JRT.add(JRT.add(JRT.pow(2L, 200L), JRT.pow(2L, 147L)), 1L), JRT.pow(2L, 200L)));
		Random random = new Random(147);
		for (int i = 0; i < 20000; i++) {
			// halfway * 2^exponent is halfway between two doubles
			boolean subnormal = i % 4 == 0;
			int precision = subnormal ? 1 + random.nextInt(52) : 53;
			// Below 1, for no quotient to be next to an integer
			int exponent = subnormal ? -1075 : random.nextInt(300) - 400;
			long halfway = 1L << precision | random.nextLong() & (1L << precision) - 1 | 1;
			BigInteger divisor = new BigInteger(200 + random.nextInt(200), random).setBit(199);
			BigInteger dividend = BigInteger.valueOf(halfway).multiply(divisor);
			divisor = divisor.shiftLeft(-exponent);
			long even = halfway / 2 + (halfway / 2 & 1);
			long[] expected = { halfway / 2, even, halfway / 2 + 1 };
			for (int j = -1; j <= 1; j++) {
				double rounded = Math.scalb((double) expected[j + 1], exponent + 1);
				BigInteger near = dividend.add(BigInteger.valueOf(j));
				String quotient = near + " / " + divisor;
				assertEquals(quotient, rounded, ((Number) JRT.divide(near, divisor)).doubleValue(), 0.0);
				assertEquals(quotient, -rounded, ((Number) JRT.divide(near.negate(), divisor)).doubleValue(), 0.0);
			}
		}
		assertEquals(0.0, JRT.divide(1L, JRT.pow(2L, 1076L)));
		assertEquals(Double.MIN_VALUE, JRT.divide(3L, JRT.pow(2L, 1076L)));
	}

	@Test
	public void leadingZerosDoNotMakeALargeNumber() {
		char[] zeros = new char[BigArithmetic.MAX_INTEGER_DIGITS + 1];
		Arrays.fill(zeros, '0');
		String padding = new String(zeros);
		assertEquals(1L, JRT.parseInteger(padding + "1", 16));
		assertEquals(0L, JRT.parseInteger(padding, 8));
		assertEquals(9007199254740993L, JRT.toNumber(padding + "9007199254740993"));
		assertEquals(-9007199254740993L, JRT.toNumber("-" + padding + "9007199254740993"));
	}

	@Test
	public void textsConvertUpToTheSizeLimit() {
		char[] zeros = new char[400_000];
		Arrays.fill(zeros, '0');
		String text = new String(zeros);
		// The largest integers have 1,048,576 bits, whatever the radix
		int[] bits = { 3, 4 };
		for (int bitsPerDigit : bits) {
			int radix = 1 << bitsPerDigit;
			int length = (BigArithmetic.MAX_INTEGER_BITS - 1) / bitsPerDigit;
			BigInteger power = BigInteger.ONE.shiftLeft(length * bitsPerDigit);
			assertEquals(power, JRT.parseInteger("1" + text.substring(0, length), radix));
			assertEquals(power.negate(), JRT.parseInteger("-1" + text.substring(0, length), radix));
			assertEquals(Double.POSITIVE_INFINITY, JRT.parseInteger("1" + text.substring(0, length + 1), radix));
		}
		assertEquals(BigInteger.TEN.pow(315_652), JRT.toNumber("1" + text.substring(0, 315_652)));
		assertEquals(Double.POSITIVE_INFINITY, JRT.toNumber("1" + text.substring(0, 315_653)));
		assertEquals(Double.NEGATIVE_INFINITY, JRT.toNumber("-1" + text.substring(0, 315_653)));
	}

	@Test
	public void extremeExponentsGiveTheDoubles() {
		assertEquals(0.0, JRT.pow(decimal("2"), Long.MIN_VALUE));
		assertEquals(Double.POSITIVE_INFINITY, JRT.pow(decimal("2"), Long.MAX_VALUE));
		assertEquals(Double.POSITIVE_INFINITY, JRT.pow(decimal("0.5"), Long.MIN_VALUE));
		assertEquals(0.0, JRT.pow(decimal("2"), integer("-100000000000000000000")));
	}

	@Test
	public void quotientsAreNotRoundedToAnInteger() {
		// The nearest double is 1000000000
		assertEquals(Math.nextDown(1e9), JRT.divide(999999999999999999L, 1000000000L));
		assertEquals(-Math.nextDown(1e9), JRT.divide(999999999999999999L, -1000000000L));
		assertEquals(Math.nextDown(1.0), JRT.divide(Long.MAX_VALUE - 1, Long.MAX_VALUE));
		assertEquals(-Math.nextDown(1.0), JRT.divide(JRT.negate(JRT.pow(10L, 40L)), JRT.add(JRT.pow(10L, 40L), 1L)));
		// 999999900000009999999000000099.9999990..., with 34 digits
		assertNumberEquals("999999900000009999999000000099", integerQuotient(1L, decimal("1.0000001E-30")));
		assertEquals(Double.valueOf(0), JRT.toNumber(JRT.divide(1L, JRT.pow(10L, 400L))));
	}

	@Test
	public void textsConvertToExactNumbers() {
		String[][] texts = {
				{ "", "0" },
				{ "abc", "0" },
				{ " 12 ", "12" },
				{ "12abc", "12" },
				{ "+7", "7" },
				{ "-7x", "-7" },
				{ "-", "0" },
				{ "1e", "1" },
				{ "1e2", "100" },
				{ "5.", "5" },
				{ ".5", "0.5" },
				{ "-.5x", "-0.5" },
				{ ".", "0" },
				{ "-0", "-0.0" },
				{ "0000000000000000000000", "0" },
				{ "-0000000000000000000000", "-0.0" },
				{ "9223372036854775807", "9223372036854775807" },
				{ "9223372036854775808", "9223372036854775808" },
				{ "-9223372036854775808", "-9223372036854775808" },
				{ "18446744073709551616", "18446744073709551616" },
				{ "-36893488147419103232 W", "-36893488147419103232" },
				{ "00000000000000000000042", "42" },
				{ "-inf", "-Infinity" },
				{ "+nan", "NaN" },
				{ "nano", "0" },
				{ "-info", "0" },
				{ "12345678901234567890.5", "1.2345678901234567E19" }, };
		for (String[] text : texts) {
			assertEquals(text[0], text[1], JRT.toNumber(text[0]).toString());
			assertEquals(text[0], JRT.toDouble(text[0]), JRT.toNumber(text[0]).doubleValue(), 0.0);
		}
	}

	@Test
	public void shortDecimalTextsReadAsParseDoubleDoes() {
		Random random = new Random(42);
		for (int i = 0; i < 200_000; i++) {
			long digits = random.nextLong() >>> 1 + random.nextInt(62);
			StringBuilder text = new StringBuilder(Long.toString(digits));
			while (random.nextInt(4) == 0) {
				text.insert(0, '0');
			}
			text.insert(random.nextInt(text.length() + 1), '.');
			if (random.nextBoolean()) {
				text.insert(0, random.nextBoolean() ? '-' : '+');
			}
			String number = text.toString();
			double expected = Double.parseDouble(number);
			assertEquals(number, expected, JRT.toNumber(number).doubleValue(), 0.0);
			assertEquals(number, expected, JRT.toDouble(number), 0.0);
			StrNum strNum = new StrNum(number.replace('.', ','), ',');
			assertTrue(number, strNum.isNumber());
			assertEquals(number, JRT.toNumber(number), strNum.numberValue());
		}
	}

	@Test
	public void integerPartsOfLongQuotientsAreExact() {
		Random random = new Random(7);
		for (int i = 0; i < 300_000; i++) {
			long b = random.nextLong() >> random.nextInt(63);
			long a = random.nextLong() >> random.nextInt(63);
			if (random.nextBoolean() && b != 0) {
				// Next to a multiple, where rounding crosses an integer
				a = a / b * b + random.nextInt(5) - 2;
			}
			if (b == 0 || a == Long.MIN_VALUE && b == -1) {
				continue;
			}
			Object quotient = integerQuotient(a, b);
			assertEquals(a + " / " + b, a / b, quotient);
			assertEquals(a + " / " + b, JRT.divide(a, b), JRT.divide(Long.toString(a), Long.toString(b)));
			assertEquals(a + " / " + b, quotient, integerQuotient(Long.toString(a), Long.toString(b)));
		}
	}

	@Test
	public void integerPartsOfBigQuotientsAreExact() {
		Random random = new Random(13);
		for (int i = 0; i < 20_000; i++) {
			BigInteger y = new BigInteger(1 + random.nextInt(170), random).add(BigInteger.ONE);
			BigInteger expected = new BigInteger(1 + random.nextInt(170), random).add(BigInteger.ONE);
			// Just below a multiple, where rounding gives the next integer
			BigInteger x = expected.multiply(y).subtract(BigInteger.ONE);
			expected = x.divide(y);
			assertEquals(canonical(expected), integerQuotient(canonical(x), canonical(y)));
			assertEquals(canonical(expected.negate()), integerQuotient(canonical(x.negate()), canonical(y)));
			assertNumberEquals(expected.toString(), integerQuotient(new BigDecimal(x), canonical(y)));
			// Also from the quotient, when it is a decimal number
			assertNumberEquals(expected.toString(), JRT.truncate(JRT.divide(new BigDecimal(x), canonical(y))));
			int scale = random.nextInt(40) - 20;
			assertNumberEquals(expected.toString(), integerQuotient(new BigDecimal(x, scale), new BigDecimal(y, scale)));
		}
		assertNumberEquals("99999999000000009999999900000000", integerQuotient(decimal("1E+40"), 100000001L));
		assertNumberEquals("7", integerQuotient(decimal("0.75"), 0.1));
		assertNumberEquals("0", integerQuotient(decimal("-0.75"), 1L));
		assertEquals(integer("9223372036854775808"), integerQuotient(Long.MIN_VALUE, -1L));
		assertEquals(-5L, integerQuotient(5L, -1L));
		assertEquals(3L, integerQuotient(7.5, 2L));
		assertEquals(Double.POSITIVE_INFINITY, integerQuotient(5L, 0L));
		assertEquals(Double.NEGATIVE_INFINITY, integerQuotient(decimal("-5"), 0L));
		assertEquals("1E+400000", toAwkString(integerQuotient(decimal("1E+400000"), 1L)));
	}

	@Test
	public void powersThatFitIn64BitsAreExact() {
		for (long base = -12; base <= 12; base++) {
			for (int exponent = 0; exponent < 70; exponent++) {
				assertEquals(canonical(BigInteger.valueOf(base).pow(exponent)), JRT.pow(base, (long) exponent));
			}
		}
		assertEquals(9223372030926249001L, JRT.pow(3037000499L, 2L));
		assertEquals(integer("9223372037000250000"), JRT.pow(3037000500L, 2L));
	}

	@Test(timeout = 30_000)
	public void longNumbersTakeAReasonableTime() {
		StringBuilder text = new StringBuilder();
		for (int i = 0; i < 300_000; i++) {
			text.append((char) ('1' + i % 9));
		}
		String digits = text.toString();
		Number number = JRT.toNumber(digits);
		assertEquals(digits, number.toString());
		for (int i = 0; i < 20; i++) {
			assertEquals(number, JRT.negate(JRT.toNumber("-" + digits)));
		}
		assertEquals(
				digits.substring(0, 200_000),
				((BigInteger) JRT.parseInteger(digits.substring(0, 200_000), 16)).toString(16));

		Object huge = decimal("1E+300000");
		assertNumberEquals("0", JRT.mod(huge, 2L));
		assertEquals(300_001, toAwkString(JRT.add(huge, 0L)).length());
		assertNumberEquals("1", JRT.mod(JRT.add(huge, 1L), 10L));
		Object power = JRT.pow(10L, 300_000L);
		assertEquals(power, integerQuotient(JRT.add(JRT.multiply(3L, power), 1L), 3L));
		assertEquals(0L, JRT.toJavaScalar(JRT.divide(1L, power)));
		assertEquals("1E-300000", toAwkString(JRT.divide(decimal("1"), power)));
		assertEquals("1E-300000", toAwkString(JRT.pow(new BigDecimal((BigInteger) power), -1L)));
		assertEquals("1", toAwkString(JRT.divide(new BigDecimal((BigInteger) power), power)));
		assertEquals("0.5", toAwkString(new BigDecimal("0.5").setScale(200_000)));
		assertEquals("25", toAwkString(new BigDecimal("25").setScale(200_000)));
	}

	@Test
	public void longDecimalQuotientsRoundAsBigDecimalDoes() {
		Random random = new Random(11);
		for (int i = 0; i < 200; i++) {
			BigDecimal x = new BigDecimal(
					new BigInteger(3500 + random.nextInt(600), random).add(BigInteger.ONE),
					random.nextInt(50) - 25);
			BigDecimal y = new BigDecimal(
					new BigInteger(1 + random.nextInt(4000), random).add(BigInteger.ONE),
					random.nextInt(50) - 25);
			Object quotient = JRT.divide(i % 2 == 0 ? x : x.negate(), y);
			BigDecimal exact = (i % 2 == 0 ? x : x.negate())
					.divide(y, ((BigDecimal) quotient).scale() + 5, RoundingMode.HALF_EVEN);
			BigDecimal error = exact.subtract((BigDecimal) quotient).abs();
			assertTrue(error.compareTo(((BigDecimal) quotient).ulp()) <= 0);
			assertTrue(((BigDecimal) quotient).precision() <= Math.max(x.precision(), y.precision()) + 30);
		}
	}

	@Test
	public void extremeExponentsHaveAText() {
		Object largest = JRT.multiply(new BigDecimal("1E+2147483647"), 100L);
		assertEquals("1.00E+2147483649", toAwkString(largest));
		assertEquals(largest, JRT.toJavaScalar(largest));
	}

	@Test
	public void infinitiesAndNanStayDoubles() {
		for (Object big : new Object[] { JRT.pow(10L, 400L), decimal("1.5") }) {
			assertEquals(Double.POSITIVE_INFINITY, JRT.add(big, Double.POSITIVE_INFINITY));
			assertEquals(Double.NEGATIVE_INFINITY, JRT.multiply(Double.NEGATIVE_INFINITY, decimal("2")));
			assertTrue(((Double) JRT.subtract(Double.NaN, big)).isNaN());
			assertTrue(JRT.compare2(big, Double.POSITIVE_INFINITY, -1));
			assertFalse(JRT.compare2(big, Double.POSITIVE_INFINITY, 0));
			assertTrue(JRT.compare2(Double.NEGATIVE_INFINITY, big, -1));
			for (int mode = -1; mode <= 1; mode++) {
				assertFalse(JRT.compare2(big, Double.NaN, mode));
				assertFalse(JRT.compare2(Double.NaN, big, mode));
			}
		}
	}

	@Test
	public void bigNumbersCompareWithOtherTypes() {
		assertTrue(JRT.compare2(decimal("0.10"), 0.1, 0));
		assertTrue(JRT.compare2(decimal("25.0"), 25L, 0));
		assertTrue(JRT.compare2(new StrNum(decimal("25.0")), new StrNum("25"), 0));
		assertTrue(JRT.compare2(decimal("0.1000000000000000000000001"), 0.1, 1));
		assertTrue(JRT.compare2(JRT.pow(10L, 25L), 1e25, 0));
		assertTrue(JRT.compare2(JRT.pow(10L, 25L), decimal("1e25"), 0));
		// Against a string, the text of the number
		assertTrue(JRT.compare2(JRT.pow(10L, 25L), "10000000000000000000000000", 0));
		assertTrue(JRT.compare2(decimal("25.0"), "25", 0));
	}

	@Test
	public void orderIsTotal() {
		List<Object> sorted = Arrays.<Object>asList(
				Double.NEGATIVE_INFINITY,
				JRT.negate(JRT.pow(10L, 400L)),
				-1e300,
				Long.MIN_VALUE,
				-1.5,
				0L,
				decimal("1E-400"),
				0.1,
				decimal("0.1000000000000000055511151231257827021181583404541015626"),
				decimal("0.2"),
				9007199254740992.0,
				9007199254740993L,
				9007199254740994.0,
				Long.MAX_VALUE,
				9.223372036854775808e18,
				integer("9223372036854775809"),
				1e300,
				JRT.pow(10L, 400L),
				Double.POSITIVE_INFINITY,
				Double.NaN);
		for (int i = 0; i < sorted.size(); i++) {
			for (int j = 0; j < sorted.size(); j++) {
				assertEquals(
						sorted.get(i) + ", " + sorted.get(j),
						Integer.compare(i, j),
						Integer.signum(JRT.orderNumbers(sorted.get(i), sorted.get(j))));
			}
		}
		List<Object> shuffled = new ArrayList<Object>(sorted);
		Collections.shuffle(shuffled, new Random(1));
		Collections.sort(shuffled, JRT::orderNumbers);
		assertEquals(sorted, shuffled);
		assertEquals(0, JRT.orderNumbers(-0.0, 0L));
		assertEquals(0, JRT.orderNumbers(-0.0, decimal("0.00")));
	}

	@Test
	public void squareRootsAndLogarithms() {
		Object n = JRT.toNumber("11111111111111111111111111111111111111111111111111111111111");
		assertEquals(n, JRT.sqrt(JRT.multiply(n, n)));
		assertEquals(Long.valueOf(4294967297L), JRT.sqrt(JRT.multiply(4294967297L, 4294967297L)));
		assertEquals(Double.valueOf(Math.sqrt(1e25)), JRT.sqrt(JRT.pow(10L, 25L)));
		assertEquals(JRT.pow(10L, 500L), JRT.sqrt(JRT.pow(10L, 1000L)));
		assertEquals(1.4142135623730951e200, (Double) JRT.sqrt(JRT.multiply(2L, JRT.pow(10L, 400L))), 1e185);
		assertTrue(((Double) JRT.sqrt(JRT.negate(JRT.pow(10L, 25L)))).isNaN());
		assertEquals(Double.valueOf(1.5), JRT.sqrt(decimal("2.25")));
		assertEquals(Double.valueOf(3.0), JRT.sqrt(9L));
		assertEquals(Math.log(1e25), JRT.log(JRT.pow(10L, 25L)), 1e-12);
		assertEquals(400 * Math.log(10), JRT.log(JRT.pow(10L, 400L)), 1e-9);
		assertEquals(-400 * Math.log(10), JRT.log(decimal("1E-400")), 1e-9);
		assertEquals(400 * Math.log(10), JRT.log(decimal("1E+400")), 1e-9);
		assertTrue(Double.isNaN(JRT.log(JRT.negate(JRT.pow(10L, 400L)))));
		assertEquals(Double.NEGATIVE_INFINITY, JRT.log(decimal("0.0")), 0);
	}

	@Test(timeout = 20000)
	public void extremeExponentsNeitherFailNorWriteTheirDigits() {
		BigDecimal huge = new BigDecimal(BigInteger.ONE, Integer.MIN_VALUE);
		BigDecimal tiny = new BigDecimal(BigInteger.ONE, Integer.MAX_VALUE);
		for (BigDecimal x : Arrays
				.asList(huge, tiny, huge.negate(), tiny.negate(), new BigDecimal(BigInteger.ZERO, Integer.MIN_VALUE))) {
			for (Object y : new Object[] { huge, tiny, 3L, 0.5, 0L, decimal("1.5"), JRT.pow(10L, 30L) }) {
				JRT.add(x, y);
				JRT.subtract(x, y);
				JRT.multiply(x, y);
				JRT.divide(x, y);
				JRT.divide(y, x);
				JRT.mod(x, y);
				JRT.mod(y, x);
				JRT.pow(x, y);
				JRT.pow(y, x);
				JRT.compare2(x, y, 0);
				JRT.orderNumbers(x, y);
			}
			JRT.truncate(x);
			JRT.sqrt(x);
			JRT.log(x);
			JRT.toLong(x);
			assertTrue(AwkPrintf.toAwkString(x, "%.6g", Locale.US).length() < 20);
			assertTrue(AwkPrintf.toAwkString(JRT.toJavaScalar(x), "%.6g", Locale.US).length() < 20);
			for (String format : new String[] { "%d", "%x", "%f", "%e", "%g", "%.0f", "%c", "%s", "%a" }) {
				AwkPrintf.sprintf(format, x);
			}
		}
		assertTrue(JRT.compare2(huge, tiny, 1));
		assertEquals(Long.MAX_VALUE, JRT.toLong(huge));
		assertEquals(0L, JRT.toLong(tiny));
	}

	@Test
	public void toLongSaturates() {
		assertEquals(Long.MAX_VALUE, JRT.toLong(JRT.pow(2L, 64L)));
		assertEquals(Long.MIN_VALUE, JRT.toLong(JRT.negate(JRT.pow(2L, 100L))));
		assertEquals(Long.MAX_VALUE, JRT.toLong(decimal("9223372036854775808.5")));
		assertEquals(Long.MIN_VALUE, JRT.toLong(decimal("-9999999999999999999")));
		assertEquals(9007199254740993L, JRT.toLong(decimal("9007199254740993.9")));
		assertEquals(0L, JRT.toLong(decimal("0E+30")));
	}

	@Test
	public void toNumberReadsTexts() {
		assertEquals(7L, JRT.toNumber("007"));
		assertEquals(5L, JRT.toNumber(" +5 "));
		assertEquals(-5L, JRT.toNumber("-5kg"));
		assertEquals(Long.MAX_VALUE, JRT.toNumber("9223372036854775807"));
		assertEquals(Long.MIN_VALUE, JRT.toNumber("-9223372036854775808"));
		assertEquals(integer("9223372036854775808"), JRT.toNumber("9223372036854775808"));
		assertEquals(integer("9999999999999999999"), JRT.toNumber("9999999999999999999"));
		assertEquals(12L, JRT.toNumber("0000000000000000000000000000000012"));
		assertEquals(0L, JRT.toNumber("abc"));
		assertEquals(0L, JRT.toNumber(""));
		assertEquals(0L, JRT.toNumber("+"));
		assertEquals(0L, JRT.toNumber(null));
		assertEquals(-0.0, JRT.toNumber("-0"));
		assertEquals(-0.0, JRT.toNumber("-00000000000000000000000000"));
		assertEquals(new AwkDecimal(1000, 0), JRT.toNumber("1e3"));
		assertEquals(new AwkDecimal(2, 0), JRT.toNumber("2."));
		assertEquals(Double.NEGATIVE_INFINITY, JRT.toNumber("-inf"));
		assertEquals(1L, JRT.toNumber(new GawkBool(true)));
		// A decimal text with too many digits is a double
		assertEquals(3.141592653589793, JRT.toNumber("3.14159265358979323846264338327950288"));
	}

	@Test
	public void strNumReadsTheSeparatorOfItsLocale() {
		assertEquals(new AwkDecimal(15, 1), new StrNum("1,5", ',').numberValue());
		assertEquals(15L, new StrNum(" 15 ", ',').numberValue());
		assertFalse(new StrNum("1.5", ',').isNumber());
		assertNull(new StrNum("x").numberValue());
		assertEquals(0, new StrNum("x").doubleValue(), 0);
	}

	@Test
	public void strNumOfJavaNumberSurvivesSerialization() throws Exception {
		StrNum number = new StrNum(decimal("12.50"));
		assertEquals(decimal("12.50"), number.toJavaValue());
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
			out.writeObject(number);
			out.writeObject(new StrNum("12345678901234567890"));
		}
		try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
			StrNum copy = (StrNum) in.readObject();
			assertTrue(copy.isJavaNumber());
			assertEquals("12.50", copy.toString());
			assertEquals(decimal("12.50"), copy.numberValue());
			assertEquals(integer("12345678901234567890"), ((StrNum) in.readObject()).numberValue());
		}
	}

	@Test
	public void printfFormatsExactValues() {
		BigInteger n = integer("123456789012345678901234567890");
		assertEquals("123456789012345678901234567890", AwkPrintf.sprintf("%d", n));
		assertEquals("-123456789012345678901234567890", AwkPrintf.sprintf("%i", n.negate()));
		assertEquals("123,456,789,012,345,678,901,234,567,890", AwkPrintf.sprintf("%'d", n));
		assertEquals("000123456789012345678901234567890", AwkPrintf.sprintf("%033d", n));
		assertEquals(n.toString(16), AwkPrintf.sprintf("%x", n));
		assertEquals("0X" + n.toString(16).toUpperCase(Locale.ROOT), AwkPrintf.sprintf("%#X", n));
		assertEquals(n.toString(8), AwkPrintf.sprintf("%o", n));
		assertEquals(n.toString(), AwkPrintf.sprintf("%u", n));
		assertEquals("-1.23457e+29", AwkPrintf.sprintf("%x", n.negate()));
		assertEquals("123456789012345678901234567890.00", AwkPrintf.sprintf("%.2f", n));
		assertEquals("1.23457e+29", AwkPrintf.sprintf("%g", n));
		assertEquals("1.234567890123456789012e+29", AwkPrintf.sprintf("%.21e", n));
		assertEquals("9007199254740993.0", AwkPrintf.sprintf("%.1f", 9007199254740993L));
		assertEquals("9007199254740993", AwkPrintf.sprintf("%d", new StrNum("9007199254740993")));
		BigDecimal d = decimal("-1234567.895");
		assertEquals("-1234567", AwkPrintf.sprintf("%d", d));
		assertEquals("-1234567.90", AwkPrintf.sprintf("%.2f", d));
		assertEquals("-1234567,90", AwkPrintf.sprintf(Locale.GERMANY, null, "%.2f", d));
		assertEquals("-1.235e+06", AwkPrintf.sprintf("%.3e", d));
		assertEquals("-1234567.895", AwkPrintf.sprintf("%s", d));
		assertEquals("ffffffffffed2979", AwkPrintf.sprintf("%x", d));
		assertEquals("0", AwkPrintf.sprintf("%.0f", decimal("0.5")));
		assertEquals("0.000", AwkPrintf.sprintf("%.3f", decimal("0.000000")));
		assertEquals(
				"0.1000000000000000000000000000001",
				AwkPrintf.sprintf("%.31f", decimal("0.1000000000000000000000000000001")));
		String thousandDigits = JRT.pow(10L, 1000L).toString();
		assertEquals(thousandDigits, AwkPrintf.sprintf("%d", JRT.pow(10L, 1000L)));
		assertEquals(thousandDigits + ".0", AwkPrintf.sprintf("%.1f", JRT.pow(10L, 1000L)));
		assertEquals("1e+1000", AwkPrintf.sprintf("%g", JRT.pow(10L, 1000L)));
	}

	@Test
	public void printfRoundsDecimalsHalfEven() {
		Random random = new Random(7);
		for (int i = 0; i < 2000; i++) {
			BigDecimal value = new BigDecimal(new BigInteger(1 + random.nextInt(100), random), random.nextInt(30));
			int precision = random.nextInt(12);
			assertEquals(
					value.setScale(precision, RoundingMode.HALF_EVEN).toPlainString(),
					AwkPrintf.sprintf("%." + precision + "f", value));
		}
	}

	@Test
	public void textsOfDecimals() {
		assertEquals("25", AwkPrintf.toAwkString(decimal("25.00"), "%.2g", Locale.US));
		assertEquals("1000", AwkPrintf.toAwkString(decimal("1E+3"), "%.2g", Locale.US));
		assertEquals("12.5", AwkPrintf.toAwkString(decimal("12.50"), "%.2g", Locale.US));
		assertEquals("12,5", AwkPrintf.toAwkString(decimal("12.50"), "%.2g", Locale.GERMANY));
		assertEquals("0", AwkPrintf.toAwkString(decimal("0.000"), "%.2g", Locale.US));
		assertEquals("1E-20", AwkPrintf.toAwkString(decimal("1E-20"), "%.2g", Locale.US));
	}

	@Test
	public void keysAreTheTextOfTheNumber() {
		AssocArray array = AssocArray.createHash();
		array.put(JRT.pow(10L, 20L), "integer");
		array.put(decimal("2.0"), "two");
		array.put(decimal("2.50"), "decimal");
		array.put(BigInteger.TEN, "ten");
		assertEquals("integer", array.get("100000000000000000000"));
		assertEquals("two", array.get(2L));
		assertEquals("decimal", array.get("2.5"));
		assertEquals("ten", array.get("10"));
		assertEquals(4, array.size());
	}

	@Test
	public void javaScalars() {
		assertEquals(Long.valueOf(25L), JRT.toJavaScalar(decimal("25.00")));
		assertEquals(integer("100000000000000000000"), JRT.toJavaScalar(decimal("1E+20")));
		assertEquals(decimal("2.50"), JRT.toJavaScalar(decimal("2.50")));
		assertEquals(decimal("25.00"), JRT.toJavaScalar(new StrNum(decimal("25.00"))));
		assertEquals("25.00", JRT.toJavaScalar(new StrNum("25.00")));
	}
}
