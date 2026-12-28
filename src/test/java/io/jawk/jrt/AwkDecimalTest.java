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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Random;

import org.junit.Test;

/**
 * Checks {@link AwkDecimal} against {@link BigDecimal}, on random numbers of any
 * length.
 */
public class AwkDecimalTest {

	private static final int ROUNDS = 200_000;

	private final Random random = new Random(20240601);

	/** Returns a {@link Long} or an {@link AwkDecimal}. */
	private Number randomNumber() {
		long unscaled = random.nextLong() >> random.nextInt(64);
		switch (random.nextInt(8)) {
		case 0:
			return Long.valueOf(unscaled);
		case 1:
			unscaled = random.nextInt(2000) - 1000;
			break;
		case 2:
			unscaled = random.nextBoolean() ? Long.MIN_VALUE + random.nextInt(2) : Long.MAX_VALUE;
			break;
		case 3:
			unscaled = unscaled / 1_000_000 * 1_000_000;
			break;
		default:
			break;
		}
		return new AwkDecimal(unscaled, random.nextInt(4) == 0 ? random.nextInt(19) : random.nextInt(5));
	}

	private static BigDecimal exact(Number number) {
		return number instanceof AwkDecimal ? ((AwkDecimal) number).toBigDecimal() : BigDecimal.valueOf(number.longValue());
	}

	/** Returns whether an {@link AwkDecimal} holds a number. */
	private static boolean fits(BigDecimal value) {
		BigDecimal stripped = value.signum() == 0 ? BigDecimal.ZERO : value.stripTrailingZeros();
		return stripped.scale() <= 18 && stripped.setScale(Math.max(0, stripped.scale())).unscaledValue().bitLength() < 64;
	}

	private static boolean isInteger(Number number) {
		return number instanceof Long || ((AwkDecimal) number).isIntegral();
	}

	/** Checks a result: the exact number, or the double when its digits do not fit. */
	private static void check(String operation, BigDecimal expected, double expectedDouble, Number actual) {
		if (!(actual instanceof Double)) {
			assertEquals(operation, 0, expected.compareTo(exactResult(actual)));
		} else {
			assertEquals(operation, Double.valueOf(expectedDouble), actual);
		}
	}

	@Test
	public void sumsDifferencesAndProductsAreExact() {
		int exact = 0;
		for (int i = 0; i < ROUNDS; i++) {
			Number a = randomNumber();
			Number b = randomNumber();
			String operands = a + " " + b;
			check(operands, exact(a).add(exact(b)), a.doubleValue() + b.doubleValue(), AwkDecimal.add(a, b));
			check(operands, exact(a).subtract(exact(b)), a.doubleValue() - b.doubleValue(), AwkDecimal.subtract(a, b));
			BigDecimal product = exact(a).multiply(exact(b));
			Number actual = AwkDecimal.multiply(a, b);
			check(operands, product, a.doubleValue() * b.doubleValue(), actual);
			boolean integers = isInteger(a) && isInteger(b);
			assertEquals(
					operands,
					integers || fits(product) || product.stripTrailingZeros().scale() <= 0,
					!(actual instanceof Double));
			if (actual instanceof AwkDecimal) {
				exact++;
			}
			if (a instanceof AwkDecimal && b instanceof AwkDecimal) {
				AwkDecimal x = (AwkDecimal) a;
				AwkDecimal y = (AwkDecimal) b;
				check(operands, exact(a).add(exact(b)), a.doubleValue() + b.doubleValue(), AwkDecimal.add(x, y));
				check(operands, exact(a).subtract(exact(b)), a.doubleValue() - b.doubleValue(), AwkDecimal.subtract(x, y));
			}
		}
		assertTrue("exact products: " + exact, exact > ROUNDS / 4);
	}

	@Test
	public void resultsThatFitAreNeverDoubles() {
		for (int i = 0; i < ROUNDS; i++) {
			// Up to 9 digits each: their sum and product fit
			AwkDecimal a = new AwkDecimal(random.nextInt() % 1_000_000_000, random.nextInt(10));
			AwkDecimal b = new AwkDecimal(random.nextInt() % 1_000_000_000, random.nextInt(10));
			assertTrue(a + " " + b, AwkDecimal.multiply(a, b) instanceof AwkDecimal);
			assertTrue(a + " " + b, AwkDecimal.add(a, b) instanceof AwkDecimal);
			assertTrue(a + " " + b, AwkDecimal.subtract(a, b) instanceof AwkDecimal);
		}
	}

	@Test
	public void quotientsOfFifteenDigitsAreExact() {
		MathContext digits = new MathContext(60, RoundingMode.HALF_EVEN);
		int found = 0;
		for (int i = 0; i < ROUNDS; i++) {
			Number a = randomNumber();
			Number b = randomNumber();
			if (random.nextBoolean()) {
				// A product divided by one of its factors
				b = new AwkDecimal(random.nextInt(1_000_000) + 1, random.nextInt(4));
				a = AwkDecimal.multiply(new AwkDecimal(random.nextInt(), random.nextInt(6)), b);
			}
			if (exact(b).signum() == 0) {
				continue;
			}
			Number actual = AwkDecimal.divide(a, b);
			BigDecimal quotient = exact(a).divide(exact(b), digits);
			boolean isExact = quotient.multiply(exact(b)).compareTo(exact(a)) == 0;
			boolean isShort = isExact
					&& (quotient.signum() == 0
							|| quotient.stripTrailingZeros().precision() <= 15
									&& quotient.stripTrailingZeros().scale() <= 18
									&& quotient.abs().compareTo(new BigDecimal("1E15")) < 0);
			if (quotient.abs().compareTo(new BigDecimal("1E15")) != 0) {
				// 10^15 itself may be either, as its double is rounded
				assertEquals(a + " / " + b + " = " + actual, isShort, actual instanceof AwkDecimal);
			}
			if (isShort) {
				found++;
			}
			// The closest double, or the quotient of the closest doubles
			double closest = quotient.doubleValue();
			double rounded = actual.doubleValue() == closest ? closest : a.doubleValue() / b.doubleValue();
			BigDecimal integerPart = exact(a).divideToIntegralValue(exact(b));
			if (isShort
					|| new BigDecimal(rounded).toBigInteger().equals(integerPart.toBigInteger())
							&& Math.abs(rounded) < 1L << 53) {
				check(a + " / " + b, quotient, rounded, actual);
			} else {
				// Rounding would give another integer part
				assertEquals(a + " / " + b, integerPart.toBigInteger(), exactResult(JRT.truncate(actual)).toBigInteger());
				assertEquals(a + " / " + b, rounded, actual.doubleValue(), Math.max(1, Math.abs(rounded) * 1e-15));
			}
			if (a instanceof Long && b instanceof Long && a.longValue() % b.longValue() != 0) {
				assertEquals(actual, AwkDecimal.divide(a.longValue(), b.longValue()));
			}
		}
		assertTrue("exact quotients: " + found, found > ROUNDS / 4);
	}

	@Test
	public void divisionByZeroGivesTheDoubles() {
		assertEquals(Double.POSITIVE_INFINITY, AwkDecimal.divide(new AwkDecimal(15, 1), 0L));
		assertEquals(Double.NEGATIVE_INFINITY, AwkDecimal.divide(-3L, new AwkDecimal(0, 4)));
		assertEquals(Double.NaN, AwkDecimal.divide(new AwkDecimal(0, 2), 0L));
		assertEquals(Double.NaN, AwkDecimal.mod(new AwkDecimal(15, 1), 0L));
		assertNull(AwkDecimal.divideToInteger(new AwkDecimal(15, 1), new AwkDecimal(0, 3)));
	}

	@Test
	public void remaindersAndIntegerPartsAreExact() {
		for (int i = 0; i < ROUNDS; i++) {
			Number a = randomNumber();
			Number b = randomNumber();
			if (exact(b).signum() == 0) {
				continue;
			}
			String operands = a + " " + b;
			assertEquals(operands, 0, exact(a).remainder(exact(b)).compareTo(exactResult(JRT.mod(a, b))));
			assertEquals(operands, 0, exact(a).divideToIntegralValue(exact(b)).compareTo(exactResult(integerQuotient(a, b))));
			assertEquals(exact(a).toBigInteger().longValue(), a.longValue());
		}
	}

	@Test
	public void quotientsNextToAnIntegerKeepTheirIntegerPart() {
		for (int i = 0; i < ROUNDS; i++) {
			long divisor = (random.nextLong() >>> 1 + random.nextInt(62)) + 1;
			long integer = (random.nextLong() >>> 1 + random.nextInt(62)) / divisor + 1;
			Number a = new AwkDecimal(integer * divisor - 1 + random.nextInt(3), random.nextInt(19));
			Number b = new AwkDecimal(divisor, random.nextInt(19));
			Object quotient = JRT.divide(a, b);
			String operands = a + " " + b;
			assertEquals(
					operands,
					0,
					exact(a).divideToIntegralValue(exact(b)).compareTo(exactResult(JRT.truncate(quotient))));
			assertEquals(
					operands,
					exact(a).doubleValue() / exact(b).doubleValue(),
					((Number) quotient).doubleValue(),
					1e-15 * Math.abs(((Number) quotient).doubleValue()) + 1);
		}
	}

	@Test
	public void bigIntegersComputeWithDecimals() {
		for (int i = 0; i < ROUNDS / 4; i++) {
			BigInteger a = new BigInteger(64 + random.nextInt(80), random).setBit(64);
			AwkDecimal b = new AwkDecimal(random.nextLong() >> random.nextInt(60) | 1, random.nextInt(19));
			BigDecimal x = new BigDecimal(a);
			BigDecimal y = b.toBigDecimal();
			assertEquals(a + " " + b, 0, x.remainder(y).compareTo(exactResult(JRT.mod(a, b))));
			assertEquals(a + " " + b, 0, y.compareTo(exactResult(JRT.mod(b, a))));
			assertEquals(a + " " + b, 0, x.divideToIntegralValue(y).compareTo(exactResult(integerQuotient(a, b))));
			// 40, but computed from a fraction
			AwkDecimal integer = new AwkDecimal(400, 1);
			assertEquals(a.multiply(BigInteger.valueOf(40)), JRT.multiply(a, integer));
			assertEquals(a.add(BigInteger.valueOf(40)), JRT.add(integer, a));
		}
	}

	/** Computes {@code int(a / b)}. */
	private static Object integerQuotient(Object a, Object b) {
		return JRT.truncate(JRT.divide(a, b));
	}

	private static BigDecimal exactResult(Object number) {
		return number instanceof BigInteger ? new BigDecimal((BigInteger) number) : exact((Number) number);
	}

	@Test
	public void integersHaveNoSizeLimitWhateverTheyComeFrom() {
		AwkDecimal forty = new AwkDecimal(400, 1);
		assertEquals(JRT.pow(3L, 40L), JRT.pow(3L, forty));
		assertEquals(JRT.pow(40L, 40L), JRT.pow(forty, forty));
		Object large = new AwkDecimal(9_000_000_000_000_000_000L, 0);
		assertEquals(new BigInteger("18000000000000000000"), JRT.add(large, large));
		assertEquals(new BigInteger("360000000000000000000"), JRT.multiply(large, forty));
		assertEquals(new BigInteger("-18000000000000000000"), JRT.subtract(JRT.negate(large), large));
	}

	@Test
	public void bigIntegersAndDecimalsGiveNumbersThatFit() {
		int exact = 0;
		for (int i = 0; i < ROUNDS / 4; i++) {
			BigInteger a = BigInteger.TEN.pow(19 + random.nextInt(8)).multiply(BigInteger.valueOf(random.nextInt(900) + 1));
			AwkDecimal b = new AwkDecimal(random.nextInt(2000) - 1000, random.nextInt(19));
			BigDecimal x = new BigDecimal(a);
			BigDecimal y = b.toBigDecimal();
			Object[] results = { JRT.multiply(a, b), JRT.multiply(b, a), JRT.add(a, b), JRT.subtract(b, a) };
			BigDecimal[] expected = { x.multiply(y), x.multiply(y), x.add(y), y.subtract(x) };
			for (int j = 0; j < results.length; j++) {
				boolean isInteger = expected[j].signum() == 0 || expected[j].stripTrailingZeros().scale() <= 0;
				assertEquals(a + " " + b, isInteger || fits(expected[j]), !(results[j] instanceof Double));
				if (!(results[j] instanceof Double)) {
					assertEquals(a + " " + b, 0, expected[j].compareTo(exactResult(results[j])));
					exact++;
				}
			}
		}
		assertTrue("exact results: " + exact, exact > ROUNDS / 4);
		assertEquals(new AwkDecimal(1, 1), JRT.divide(JRT.pow(2L, 70L), JRT.multiply(10L, JRT.pow(2L, 70L))));
		assertEquals(1000000000000000001L, JRT.add(JRT.multiply(JRT.pow(10L, 20L), "0.01"), 1L));
	}

	@Test
	public void integersDivideExactlyWhateverTheyComeFrom() {
		assertEquals(751473880895586339L, JRT.divide("751473880895586339", "1.0"));
		assertEquals(18014398509481983L, JRT.divide(JRT.multiply("0.5", 36028797018963966L), 1L));
		assertEquals(10000000000000000L, JRT.divide(1L, "0.0000000000000001"));
		assertEquals(10000000000000000L, JRT.pow("0.01", -8L));
		assertEquals(new AwkDecimal(298023223876953125L, 18), JRT.pow("3.3554432", -1L));
		assertEquals(new AwkDecimal(-3814697265625L, 18), JRT.pow(-262144L, -1L));
		assertEquals(1 / 3.3554433, JRT.pow("3.3554433", -1L));
		assertEquals(Math.pow(3e-18, -1), JRT.pow("0.000000000000000003", -1L));
		assertEquals(Math.pow(3e-18, -2), JRT.pow("0.000000000000000003", -2L));
		assertEquals(500000000000000000L, JRT.pow("0.000000000000000002", -1L));
		assertEquals(BigInteger.TEN.pow(36), JRT.pow("0.000000000000000001", -2L));
		assertEquals(10000000000000000L, JRT.pow("0.0001", -4L));
		assertEquals(new BigInteger("100000000000000000000"), JRT.pow("0.00001", -4L));
		assertEquals(new BigInteger("9223372036854775808"), JRT.negate(new AwkDecimal(Long.MIN_VALUE, 0)));
		assertEquals(new AwkDecimal(16777216, 9), JRT.divide("1.000000000000000000", "59.604644775390625"));
	}

	@Test
	public void smallestDigitsCompute() {
		AwkDecimal smallest = new AwkDecimal(Long.MIN_VALUE, 4);
		assertEquals(new AwkDecimal(0, 0), JRT.mod(smallest, smallest));
		assertEquals(1L, integerQuotient(smallest, smallest));
		assertEquals(new AwkDecimal(1, 0), JRT.divide(smallest, smallest));
		assertEquals(
				0,
				exactResult(integerQuotient(smallest, new AwkDecimal(-1, 4))).compareTo(BigDecimal.valueOf(2).pow(63)));
	}

	@Test
	public void otherIntegersOfJavaAreIntegers() {
		assertEquals(3L, JRT.toNumber(Short.valueOf((short) 3)));
		assertEquals(-3L, JRT.toNumber(Byte.valueOf((byte) -3)));
		assertFalse(JRT.compare2(new GawkBool(true), JRT.toNumber("1.00000000000000001"), 0));
		assertTrue(JRT.compare2(new GawkBool(true), 1L, 0));
	}

	@Test
	public void trailingZerosDoNotMatter() {
		assertEquals(new AwkDecimal(12345678901L, 1), JRT.toNumber("1234567890.1000000000"));
		assertEquals(new AwkDecimal(1, 1), JRT.toNumber("0.10000000000000000000"));
		assertEquals(new AwkDecimal(185700801854892550L, 0), JRT.toNumber("185700801854892550.00"));
		// So does a BigDecimal computed with a quotient, or a double from Java
		assertEquals(new BigDecimal("1.990"), JRT.multiply(new BigDecimal("19.90"), AwkDecimal.fromDouble(0.1)));
		assertEquals(new BigDecimal("20.15"), JRT.add(new BigDecimal("19.90"), JRT.divide(1L, 4L)));
		assertEquals("978082.282943545563", JRT.multiply("322.35", "3034.22454767658").toString());
		assertEquals(new AwkDecimal(125, 3), JRT.divide("1.200000000000000000", "9.60000000000000000"));
		assertEquals(new AwkDecimal(0, 0), JRT.mod("10.5", "0.300000000000000000"));
		assertEquals(1999999999999L, integerQuotient("999999999999.99999", "0.5000000"));
		assertEquals(95367431640625L, JRT.pow("0.2", -20L));
	}

	@Test
	public void zeroDoublesKeepSumsExact() {
		AwkDecimal tenth = new AwkDecimal(1, 1);
		for (Object zero : new Object[] { "-0.00", -0.0, 0.0, JRT.negate(null) }) {
			assertEquals(tenth, JRT.add(zero, tenth));
			assertEquals(tenth, JRT.add(tenth, zero));
			assertEquals(tenth, JRT.subtract(tenth, zero));
			assertEquals(new AwkDecimal(-1, 1), JRT.subtract(zero, tenth));
			assertEquals(5L, JRT.add(zero, 5L));
			assertEquals(-5L, JRT.subtract(zero, 5L));
			assertEquals(5L, JRT.subtract(5L, zero));
		}
		assertEquals(-0.0, JRT.add(-0.0, -0.0));
	}

	@Test
	public void powersAreExact() {
		for (int i = 0; i < ROUNDS / 4; i++) {
			AwkDecimal base = new AwkDecimal(random.nextInt(4000) - 2000, random.nextInt(5));
			int exponent = random.nextInt(25);
			BigDecimal expected = base.toBigDecimal().pow(exponent);
			Number actual = (Number) JRT.pow(base, (long) exponent);
			assertEquals(base + " ^ " + exponent, base.isIntegral() || fits(expected), !(actual instanceof Double));
			check(base + " ^ " + exponent, expected, Math.pow(base.doubleValue(), exponent), actual);
			Number inverse = AwkDecimal.pow(base, -exponent);
			if (inverse != null) {
				assertEquals(0, exactResult(inverse).multiply(expected).compareTo(BigDecimal.ONE));
			}
		}
		assertNull(AwkDecimal.pow(new AwkDecimal(0, 1), -1));
		assertNull(AwkDecimal.pow(new AwkDecimal(15, 1), Long.MIN_VALUE));
		assertNull(AwkDecimal.pow(new AwkDecimal(15, 1), Long.MAX_VALUE));
		assertEquals(new AwkDecimal(1, 0), AwkDecimal.pow(new AwkDecimal(0, 0), 0));
		assertEquals(4L, AwkDecimal.pow(new AwkDecimal(5, 1), -2));
		assertEquals(new AwkDecimal(59604644775390625L, 16), AwkDecimal.pow(new AwkDecimal(8, 1), -8));
	}

	@Test
	public void negativePowersAreExactWhenTheyFit() {
		int exactPowers = 0;
		for (int i = 0; i < ROUNDS / 4; i++) {
			Number base = randomNumber();
			if (i % 4 != 0) {
				// Only the powers of 2 and 5 have an inverse with a finite number of decimals
				long unscaled = (1L << random.nextInt(20)) * BigInteger.valueOf(5).pow(random.nextInt(18)).longValue();
				base = new AwkDecimal(random.nextBoolean() ? unscaled : -unscaled, random.nextInt(19));
			}
			if (base instanceof Double || exact(base).signum() == 0) {
				continue;
			}
			int exponent = 1 + random.nextInt(3);
			BigDecimal expected;
			try {
				expected = BigDecimal.ONE.divide(exact(base).pow(exponent)).stripTrailingZeros();
			} catch (ArithmeticException endless) {
				expected = null;
			}
			Number actual = AwkDecimal.pow(base, -exponent);
			String operation = base + " ^ -" + exponent;
			if (expected != null && (expected.scale() <= 0 || fits(expected))) {
				assertEquals(operation, 0, expected.compareTo(exactResult(actual)));
				exactPowers++;
			} else {
				assertNull(operation, actual);
			}
		}
		assertTrue("exact powers: " + exactPowers, exactPowers > ROUNDS / 40);
	}

	@Test
	public void comparisonsAreExact() {
		for (int i = 0; i < ROUNDS; i++) {
			Number a = randomNumber();
			Number b = random.nextInt(4) == 0 ? AwkDecimal.add(a, new AwkDecimal(random.nextInt(3) - 1, 18)) : randomNumber();
			if (b instanceof Double) {
				continue;
			}
			assertEquals(a + " " + b, exact(a).compareTo(exact(b)), Integer.signum(AwkDecimal.compare(a, b)));
			if (a instanceof AwkDecimal && a.equals(b)) {
				assertEquals(a.hashCode(), b.hashCode());
			}
		}
		AwkDecimal tenth = new AwkDecimal(1, 1);
		assertEquals(new AwkDecimal(100, 3), tenth);
		assertEquals(new AwkDecimal(100, 3).hashCode(), tenth.hashCode());
		assertEquals(0, tenth.compareTo(new AwkDecimal(10, 2)));
		assertFalse(tenth.equals(Double.valueOf(0.1)));
	}

	@Test
	public void conversionsAreTheClosestOnes() {
		for (int i = 0; i < ROUNDS; i++) {
			Number number = randomNumber();
			if (!(number instanceof AwkDecimal)) {
				continue;
			}
			AwkDecimal decimal = (AwkDecimal) number;
			String text = decimal.toBigDecimal().toPlainString();
			assertEquals(text, Double.parseDouble(text), decimal.doubleValue(), 0.0);
			assertEquals(text, 0, new BigDecimal(decimal.toString()).compareTo(decimal.toBigDecimal()));
			assertEquals(text, decimal.toBigDecimal().stripTrailingZeros().scale() <= 0, decimal.isIntegral());
			Number opposite = decimal.negate();
			check("-" + text, decimal.toBigDecimal().negate(), -decimal.doubleValue(), opposite);
		}
		for (int i = 0; i < ROUNDS; i++) {
			// Next to a number halfway between two doubles
			double d = random.nextDouble() * (1L << random.nextInt(20));
			BigDecimal halfway = new BigDecimal(d).add(new BigDecimal(Math.nextUp(d))).divide(BigDecimal.valueOf(2));
			int scale = Math.min(18, 18 - halfway.precision() + halfway.scale());
			AwkDecimal decimal = new AwkDecimal(
					halfway.setScale(scale, RoundingMode.HALF_EVEN).unscaledValue().longValue() + random.nextInt(3) - 1,
					scale);
			assertEquals(Double.parseDouble(decimal.toString()), decimal.doubleValue(), 0.0);
		}
		assertEquals(-2, new AwkDecimal(-29, 1).intValue());
		assertEquals(1, new AwkDecimal(199999999999999999L, 17).intValue());
		assertEquals(-1, new AwkDecimal(-199999999999999999L, 17).intValue());
		assertEquals(Integer.MAX_VALUE, new AwkDecimal(Long.MAX_VALUE, 1).intValue());
		assertEquals(Integer.MIN_VALUE, new AwkDecimal(Long.MIN_VALUE, 1).intValue());
		assertEquals(2.5f, new AwkDecimal(25, 1).floatValue(), 0f);
		assertEquals("0.001", new AwkDecimal(10, 4).toString());
		assertEquals("1000", new AwkDecimal(10000, 1).toString());
		assertEquals("0", new AwkDecimal(0, 5).toString());
	}

	@Test
	public void textsThatFitAreExact() {
		String[][] texts = {
				{ "0.1", "0.1" },
				{ "1e3", "1000" },
				{ "1.5e-3", "0.0015" },
				{ "+.5", "0.5" },
				{ "5.", "5" },
				{ "0.123456789012345678", "0.123456789012345678" },
				{ "0.1000000000000000000", "0.1" },
				{ "1e18", "1000000000000000000" },
				{ "1e19", null },
				{ "9.000000000000000001e0", "9.000000000000000001" },
				{ "9.223372036854775807e2", "922.3372036854775807" },
				{ "9.223372036854775808e2", null },
				{ "-9.223372036854775808e2", "-922.3372036854775808" },
				{ "1e17", "100000000000000000" },
				{ "1e-18", "0.000000000000000001" },
				{ "1e-19", null },
				{ "1234567890.1234567890", "1234567890.123456789" },
				{ "1234567890.12345678901", null },
				{ "12345678901234567.5", "12345678901234567.5" },
				{ "0.0", "0" },
				{ "0e99999999", null },
				{ "15e-0000001", "1.5" },
				{ "-0.0", null },
				{ "1e99999999", null },
				{ "1e-99999999", null },
				{ "1e99999999999", null },
				{ "inf", null }, };
		for (String[] text : texts) {
			AwkDecimal actual = AwkDecimal.parse(text[0]);
			assertEquals(text[0], text[1], actual == null ? null : actual.toString());
		}
	}

	@Test
	public void doublesOfFifteenDigitsAreDecimals() {
		for (int i = 0; i < ROUNDS; i++) {
			// Any decimal number of 15 digits is recovered
			long unscaled = (random.nextLong() >>> 1) % 1_000_000_000_000_000L;
			for (int shift = random.nextInt(14); shift > 0; shift--) {
				unscaled /= 10;
			}
			AwkDecimal decimal = new AwkDecimal(random.nextBoolean() ? unscaled : -unscaled, random.nextInt(19));
			if (unscaled != 0) {
				Number actual = AwkDecimal.fromDouble(decimal.doubleValue());
				assertEquals(decimal, actual);
			}
			// Any other double stays as it is, unless its text has 15 digits
			Double d = Double.longBitsToDouble(random.nextLong());
			assertRoundTrip(d);
			assertRoundTrip(random.nextGaussian());
			assertRoundTrip(random.nextGaussian() * 1e12);
		}
		for (double d : new double[] {
				0.0,
				-0.0,
				1.0 / 3.0,
				0.1 + 0.2,
				1e15,
				1e300,
				1e-300,
				1e-18,
				1e-19,
				Double.MIN_VALUE }) {
			assertRoundTrip(d);
		}
		assertRoundTrip(Double.NaN);
		assertRoundTrip(Double.NEGATIVE_INFINITY);
		assertTrue(AwkDecimal.fromDouble(0.1 + 0.2) instanceof Double);
		assertTrue(AwkDecimal.fromDouble(-0.0) instanceof Double);
	}

	private static void assertRoundTrip(Double d) {
		Number actual = AwkDecimal.fromDouble(d);
		assertEquals(d, Double.valueOf(actual.doubleValue()));
		if (actual instanceof AwkDecimal) {
			assertTrue(d + " " + actual, new BigDecimal(actual.toString()).stripTrailingZeros().precision() <= 15);
			assertEquals(0, BigDecimal.valueOf(d).compareTo(((AwkDecimal) actual).toBigDecimal()));
		}
	}
}
