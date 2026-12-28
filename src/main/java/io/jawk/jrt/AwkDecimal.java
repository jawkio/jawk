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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/**
 * Decimal number of a script: {@code 19.90} is 1990 with a scale of 2, and not
 * the closest binary number.
 * <p>
 * A decimal literal or input is one, as long as its digits fit in 64 bits, with
 * 18 of them at most after the decimal point. So is a sum, a difference, a
 * product, a remainder, or an integer power of such numbers and of integers, and
 * a quotient of 15 digits at most. A result that does not fit, or is not a
 * decimal number (1 / 3), is a {@link Double}, and so is whatever is computed
 * from it.
 * </p>
 * <p>
 * Java code only sees this type in runtime values: the elements of an AWK array,
 * and what the methods of {@link JRT} return.
 * Everywhere else, it gets the closest {@link Double}.
 * </p>
 */
public final class AwkDecimal extends Number implements Comparable<AwkDecimal> {

	private static final long serialVersionUID = 1L;

	/** The largest power of ten in 64 bits is 10^18. */
	private static final int MAX_SCALE = 18;

	/** A longer text has too many digits, or a lot of useless zeros. */
	private static final int MAX_TEXT_LENGTH = 40;

	private static final int MAX_EXPONENT_DIGITS = 4;

	/** A little more than 2^63. */
	private static final double MAX_DIGITS = 9.3e18;

	/** A little less than 2^63. */
	private static final double MAX_QUOTIENT = 9.2e18;

	private static final long[] POWERS = new long[MAX_SCALE + 1];

	/** The largest number that each power of ten can multiply. */
	private static final long[] LIMITS = new long[MAX_SCALE + 1];

	/** Doubles hold these powers of ten exactly. */
	private static final double[] DOUBLE_POWERS = new double[MAX_SCALE + 1];

	private static final long[] POWERS_OF_FIVE = new long[MAX_SCALE + 1];

	static {
		long power = 1;
		long powerOfFive = 1;
		for (int i = 0; i <= MAX_SCALE; i++) {
			POWERS[i] = power;
			LIMITS[i] = Long.MAX_VALUE / power;
			DOUBLE_POWERS[i] = power;
			power *= 10;
			POWERS_OF_FIVE[i] = powerOfFive;
			powerOfFive *= 5;
		}
	}

	/** 2^53: a double holds every integer up to this one. */
	private static final long MAX_DOUBLE_INTEGER = 1L << 53;

	/** Any decimal number with 15 digits survives its conversion to a double. */
	private static final double DOUBLE_DIGITS_LIMIT = 1e15;

	private static final int DOUBLE_DIGITS = 15;

	/** 2^-51: more than the relative error of a quotient of two rounded numbers. */
	private static final double QUOTIENT_ERROR = 0x1p-51;

	/** Number of decimals tried first for a quotient, which then keeps its trailing zeros. */
	private static final int SHORT_QUOTIENT_SCALE = 4;

	private static final long SHORT_QUOTIENT_POWER = 10_000;

	private static final double SHORT_QUOTIENT_LIMIT = DOUBLE_DIGITS_LIMIT / SHORT_QUOTIENT_POWER;

	/** Number of decimals tried next: millionths. */
	private static final int MEDIUM_QUOTIENT_SCALE = 8;

	private static final long MEDIUM_QUOTIENT_POWER = 100_000_000;

	private static final double MEDIUM_QUOTIENT_LIMIT = DOUBLE_DIGITS_LIMIT / MEDIUM_QUOTIENT_POWER;

	/** Digits of the number. */
	private final long unscaled;

	/** Number of these digits after the decimal point, from 0 to 18. */
	private final int scale;

	AwkDecimal(long unscaled, int scale) {
		this.unscaled = unscaled;
		this.scale = scale;
	}

	/**
	 * Converts a text that is a number.
	 *
	 * @param text number, with a period as decimal separator, and maybe an exponent
	 * @return the decimal number, or {@code null} when it does not fit
	 */
	static AwkDecimal parse(String text) {
		if (text.length() > MAX_TEXT_LENGTH || hasLargeExponent(text)) {
			return null;
		}
		BigDecimal value;
		try {
			value = new BigDecimal(text);
		} catch (NumberFormatException e) {
			return null;
		}
		if (value.signum() == 0) {
			// Only a double has a negative zero
			return text.charAt(0) == '-' ? null : new AwkDecimal(0, 0);
		}
		if (value.scale() > MAX_SCALE || value.scale() > 0 && value.precision() > MAX_SCALE) {
			value = value.stripTrailingZeros();
		}
		if (value.scale() > MAX_SCALE || (long) value.precision() - Math.min(value.scale(), 0) > MAX_SCALE + 1) {
			return null;
		}
		int decimals = Math.max(value.scale(), 0);
		// Some numbers of 19 digits fit in 64 bits
		BigInteger digits = value.setScale(decimals).unscaledValue();
		return fits(digits, decimals) ? new AwkDecimal(digits.longValue(), decimals) : null;
	}

	/** Returns whether a number has an exponent of more than 4 digits, which {@link BigDecimal} may refuse. */
	private static boolean hasLargeExponent(String text) {
		int exponent = Math.max(text.indexOf('e'), text.indexOf('E'));
		if (exponent < 0) {
			return false;
		}
		int start = exponent + 1;
		while (start < text.length() && "+-0".indexOf(text.charAt(start)) >= 0) {
			start++;
		}
		return text.length() - start > MAX_EXPONENT_DIGITS;
	}

	/**
	 * Converts a double that Java code gives: it is the decimal number that it
	 * prints as, when this one has 15 digits at most.
	 *
	 * @param d double to convert
	 * @return an {@link AwkDecimal}, or the {@link Double} when it is not one
	 */
	static Number fromDouble(Double d) {
		double value = d.doubleValue();
		if (value == 0) {
			return Double.doubleToRawLongBits(value) == 0 ? new AwkDecimal(0, 0) : d;
		}
		if (!(Math.abs(value) < DOUBLE_DIGITS_LIMIT)) {
			return d;
		}
		if (Double.compare(Math.rint(value), value) == 0) {
			return new AwkDecimal((long) value, 0);
		}
		if (Math.abs(value) < SHORT_QUOTIENT_LIMIT) {
			double digits = Math.rint(value * SHORT_QUOTIENT_POWER);
			if (Double.compare(digits / SHORT_QUOTIENT_POWER, value) == 0) {
				return new AwkDecimal((long) digits, SHORT_QUOTIENT_SCALE);
			}
		}
		int digits = scaleFor(Math.abs(value));
		double candidate = Math.rint(value * DOUBLE_POWERS[digits]);
		return Double.compare(candidate / DOUBLE_POWERS[digits], value) == 0 ?
				new AwkDecimal((long) candidate, digits).strip() :
				d;
	}

	/** Returns how many decimals make 15 digits of a positive number below 10^15, 18 at most. */
	private static int scaleFor(double value) {
		// 1233 / 4096 is log10(2), for the decimal exponent of 2^exponent
		int digits = DOUBLE_DIGITS - 1 - (Math.getExponent(value) * 1233 >> 12);
		if (digits > MAX_SCALE) {
			return MAX_SCALE;
		}
		// The number may have one more digit than this power of 2
		return value * DOUBLE_POWERS[digits] < DOUBLE_DIGITS_LIMIT ? digits : digits - 1;
	}

	/**
	 * Returns whether the methods of this class compute with a number: an integer
	 * of 64 bits, or a decimal number.
	 */
	static boolean isExact(Number number) {
		return number instanceof AwkDecimal || number instanceof Long || number instanceof Integer;
	}

	private static long unscaledOf(Number number) {
		return number instanceof AwkDecimal ? ((AwkDecimal) number).unscaled : number.longValue();
	}

	/**
	 * Returns the number of decimals of a number, including trailing zeros.
	 *
	 * @param number any exact number
	 * @return zero for an integer
	 */
	static int scaleOf(Number number) {
		return number instanceof AwkDecimal ? ((AwkDecimal) number).scale : 0;
	}

	/**
	 * Returns the digits of a number as an integer.
	 *
	 * @param number number that is not a {@link BigDecimal}
	 * @return {@code number} times 10 to the power of its {@linkplain #scaleOf(Number) scale}
	 */
	static BigInteger digitsOf(Number number) {
		return number instanceof BigInteger ? (BigInteger) number : BigInteger.valueOf(unscaledOf(number));
	}

	/** Returns whether an {@link AwkDecimal} holds a number. */
	static boolean fits(BigInteger digits, int decimals) {
		return decimals <= MAX_SCALE && digits.bitLength() < Long.SIZE;
	}

	/** Returns whether a number still fits in 64 bits with that many more zeros. */
	private static boolean fits(long value, int zeros) {
		return zeros == 0 || value <= LIMITS[zeros] && value >= -LIMITS[zeros];
	}

	/**
	 * Removes the trailing zeros of the fractional part. The constants matter:
	 * dividing by one takes no division, unlike dividing by an element of an array.
	 */
	AwkDecimal strip() {
		long digits = unscaled;
		int decimals = scale;
		// A multiple of 10^n is one of 2^n
		while (decimals >= 8 && (digits & 0xFF) == 0 && digits % 100_000_000 == 0) {
			digits /= 100_000_000;
			decimals -= 8;
		}
		if (decimals >= 4 && (digits & 0xF) == 0 && digits % 10_000 == 0) {
			digits /= 10_000;
			decimals -= 4;
		}
		while (decimals > 0 && (digits & 1) == 0 && digits % 10 == 0) {
			digits /= 10;
			decimals--;
		}
		return decimals == scale ? this : new AwkDecimal(digits, decimals);
	}

	private static Number strip(Number number) {
		return number instanceof AwkDecimal ? ((AwkDecimal) number).strip() : number;
	}

	/**
	 * Adds two decimal numbers, which mostly have as many decimals.
	 *
	 * @param a first operand
	 * @param b second operand
	 * @return the sum
	 */
	static Number add(AwkDecimal a, AwkDecimal b) {
		if (a.scale == b.scale) {
			long sum = a.unscaled + b.unscaled;
			if (((a.unscaled ^ sum) & (b.unscaled ^ sum)) >= 0) {
				return new AwkDecimal(sum, a.scale);
			}
		}
		return add((Number) a, (Number) b);
	}

	/**
	 * Subtracts two decimal numbers, which mostly have as many decimals.
	 *
	 * @param a first operand
	 * @param b second operand
	 * @return the difference
	 */
	static Number subtract(AwkDecimal a, AwkDecimal b) {
		if (a.scale == b.scale) {
			long difference = a.unscaled - b.unscaled;
			if (((a.unscaled ^ b.unscaled) & (a.unscaled ^ difference)) >= 0) {
				return new AwkDecimal(difference, a.scale);
			}
		}
		return subtract((Number) a, (Number) b);
	}

	/**
	 * Adds two numbers.
	 *
	 * @param a {@linkplain #isExact(Number) exact} operand
	 * @param b exact operand
	 * @return the sum
	 */
	static Number add(Number a, Number b) {
		AwkDecimal sum = add(unscaledOf(a), scaleOf(a), unscaledOf(b), scaleOf(b));
		if (sum == null) {
			Number x = strip(a);
			Number y = strip(b);
			sum = add(unscaledOf(x), scaleOf(x), unscaledOf(y), scaleOf(y));
		}
		return sum == null ? longSum(a, b) : sum;
	}

	private static AwkDecimal add(long a, int scaleOfA, long b, int scaleOfB) {
		long x = a;
		long y = b;
		int scale = scaleOfA;
		if (scaleOfA < scaleOfB) {
			if (!fits(x, scaleOfB - scaleOfA)) {
				return null;
			}
			x *= POWERS[scaleOfB - scaleOfA];
			scale = scaleOfB;
		} else if (scaleOfA > scaleOfB) {
			if (!fits(y, scaleOfA - scaleOfB)) {
				return null;
			}
			y *= POWERS[scaleOfA - scaleOfB];
		}
		long sum = x + y;
		return ((x ^ sum) & (y ^ sum)) < 0 ? null : new AwkDecimal(sum, scale);
	}

	/** Adds two numbers whose digits do not fit once they have as many decimals. */
	private static Number longSum(Number a, Number b) {
		int scaleOfA = scaleOf(strip(a));
		int scaleOfB = scaleOf(strip(b));
		double sum = a.doubleValue() + b.doubleValue();
		// Numbers with different decimals have a sum that keeps the longest ones
		return scaleOfA != scaleOfB && Math.abs(sum) * DOUBLE_POWERS[Math.max(scaleOfA, scaleOfB)] > MAX_DIGITS ?
				Double.valueOf(sum) :
				BigArithmetic.add(a, b);
	}

	/**
	 * Subtracts two numbers.
	 *
	 * @param a {@linkplain #isExact(Number) exact} operand
	 * @param b exact operand
	 * @return the difference
	 */
	static Number subtract(Number a, Number b) {
		long y = unscaledOf(b);
		return y == Long.MIN_VALUE ? BigArithmetic.subtract(a, b) : add(a, new AwkDecimal(-y, scaleOf(b)));
	}

	/**
	 * Multiplies two numbers.
	 *
	 * @param a {@linkplain #isExact(Number) exact} operand
	 * @param b exact operand
	 * @return the product
	 */
	static Number multiply(Number a, Number b) {
		AwkDecimal product = product(a, b);
		return product == null ? strippedProduct(a, b) : product;
	}

	private static AwkDecimal product(Number a, Number b) {
		int scale = scaleOf(a) + scaleOf(b);
		long x = unscaledOf(a);
		long y = unscaledOf(b);
		return scale <= MAX_SCALE && JRT.isLongProduct(x, y) ? new AwkDecimal(x * y, scale) : null;
	}

	/** Multiplies two numbers without the trailing zeros of the product: each one comes from a 2 and a 5. */
	private static Number strippedProduct(Number a, Number b) {
		long x = unscaledOf(a);
		long y = unscaledOf(b);
		int scale = scaleOf(a) + scaleOf(b);
		while (scale > 0 && ((x & 1) == 0 || (y & 1) == 0)) {
			if (x % 5 == 0) {
				x /= 5;
			} else if (y % 5 == 0) {
				y /= 5;
			} else {
				break;
			}
			if ((x & 1) == 0) {
				x /= 2;
			} else {
				y /= 2;
			}
			scale--;
		}
		if (scale <= MAX_SCALE && JRT.isLongProduct(x, y)) {
			return new AwkDecimal(x * y, scale);
		}
		return scale == 0 ?
				BigArithmetic.multiply(Long.valueOf(x), Long.valueOf(y)) :
				Double.valueOf(a.doubleValue() * b.doubleValue());
	}

	/**
	 * Divides two numbers.
	 *
	 * @param a {@linkplain #isExact(Number) exact} dividend
	 * @param b exact divisor
	 * @return the quotient, exact when it has 15 digits at most
	 */
	static Number divide(Number a, Number b) {
		double quotient = a.doubleValue() / b.doubleValue();
		Number exact = Math.abs(quotient) >= DOUBLE_DIGITS_LIMIT ?
				longQuotient(a, b, quotient) :
				shortQuotient(a, b, quotient);
		return exact instanceof Double && isNextToInteger(quotient) ? withIntegerPart(a, b, quotient) : exact;
	}

	/** Returns whether rounding may have moved a quotient to another integer. */
	private static boolean isNextToInteger(double quotient) {
		// The operands and the quotient are each rounded by half a unit at most
		return Math.abs(quotient - Math.rint(quotient)) <= Math.abs(quotient) * QUOTIENT_ERROR;
	}

	/** Returns a rounded quotient, with its exact integer part. */
	private static Number withIntegerPart(Number a, Number b, double quotient) {
		if (unscaledOf(b) == 0) {
			return quotient;
		}
		Long integerPart = divideToInteger(a, b);
		return integerPart == null ? BigArithmetic.divide(a, b) : BigArithmetic.withIntegerPart(quotient, integerPart);
	}

	/** Returns a quotient below 10^15, exact when it has 15 digits at most. */
	private static Number shortQuotient(Number a, Number b, double quotient) {
		long dividend = unscaledOf(a);
		long divisor = unscaledOf(b);
		int shift = scaleOf(b) - scaleOf(a);
		if (shift > 0) {
			dividend *= POWERS[shift];
		} else if (shift < 0) {
			if (!fits(divisor, -shift)) {
				Number x = strip(a);
				Number y = strip(b);
				return x == a && y == b ? divideByLong((AwkDecimal) a, b, quotient) : divide(x, y);
			}
			divisor *= POWERS[-shift];
		}
		return quotient(dividend, divisor, quotient);
	}

	/** Returns a quotient from 10^15: it is exact when it is an integer. */
	private static Number longQuotient(Number a, Number b, double quotient) {
		if (unscaledOf(b) == 0 || unscaledOf(mod(a, b)) != 0) {
			return Double.valueOf(quotient);
		}
		Long integer = divideToInteger(a, b);
		return integer == null ? BigArithmetic.divide(a, b) : integer;
	}

	/**
	 * Divides by a number with too many digits to have as many decimals as the
	 * dividend: the quotient has as many more. Neither has trailing zeros.
	 */
	private static Number divideByLong(AwkDecimal a, Number b, double quotient) {
		if (a.unscaled == 0) {
			return a;
		}
		int digits = scaleFor(Math.abs(quotient));
		int zeros = digits - a.scale + scaleOf(b);
		long candidate = (long) Math.rint(quotient * DOUBLE_POWERS[digits]);
		return zeros >= 0 && candidate * unscaledOf(b) == a.unscaled * POWERS[zeros] ?
				new AwkDecimal(candidate, digits).strip() :
				Double.valueOf(quotient);
	}

	/**
	 * Divides two integers that have a remainder.
	 *
	 * @param dividend the dividend, not a multiple of the divisor
	 * @param divisor the divisor
	 * @return the quotient, exact when it has 15 digits at most
	 */
	static Number divide(long dividend, long divisor) {
		double quotient = (double) dividend / (double) divisor;
		Number exact = quotient(dividend, divisor, quotient);
		return exact instanceof Double && isNextToInteger(quotient) ? withIntegerPart(dividend, divisor, quotient) : exact;
	}

	/**
	 * Returns the exact quotient of two integers when it has 15 digits at most.
	 *
	 * @param dividend the 64 low bits of the dividend
	 * @param divisor the divisor
	 * @param quotient the quotient as a double
	 * @return the exact quotient, or {@code quotient}
	 */
	private static Number quotient(long dividend, long divisor, double quotient) {
		double magnitude = Math.abs(quotient);
		// The candidate is the only number with that many decimals which can be the
		// quotient. The difference of the two products is less than the divisor: they
		// are equal when their 64 low bits are, whatever they lose of the others.
		if (magnitude < SHORT_QUOTIENT_LIMIT) {
			// Most exact quotients: percentages, amounts, thousandths...
			long candidate = (long) Math.rint(quotient * SHORT_QUOTIENT_POWER);
			if (candidate * divisor == dividend * SHORT_QUOTIENT_POWER) {
				return new AwkDecimal(candidate, SHORT_QUOTIENT_SCALE);
			}
		}
		if (magnitude < MEDIUM_QUOTIENT_LIMIT) {
			long candidate = (long) Math.rint(quotient * MEDIUM_QUOTIENT_POWER);
			if (candidate * divisor == dividend * MEDIUM_QUOTIENT_POWER) {
				return new AwkDecimal(candidate, MEDIUM_QUOTIENT_SCALE);
			}
		}
		if (magnitude < DOUBLE_DIGITS_LIMIT) {
			int digits = scaleFor(magnitude);
			long candidate = (long) Math.rint(quotient * DOUBLE_POWERS[digits]);
			if (candidate * divisor == dividend * POWERS[digits]) {
				return new AwkDecimal(candidate, digits).strip();
			}
		}
		return Double.valueOf(quotient);
	}

	/**
	 * Computes a remainder, with the sign of the dividend.
	 *
	 * @param a {@linkplain #isExact(Number) exact} dividend
	 * @param b exact divisor
	 * @return the remainder
	 */
	static Number mod(Number a, Number b) {
		int zeros = scaleOf(b) - scaleOf(a);
		long dividend = unscaledOf(a);
		long divisor = unscaledOf(b);
		if (divisor == 0) {
			return Double.valueOf(a.doubleValue() % b.doubleValue());
		}
		if (zeros <= 0) {
			// A divisor that does not fit is larger than the dividend
			return fits(divisor, -zeros) ? new AwkDecimal(dividend % (divisor * POWERS[-zeros]), scaleOf(a)) : a;
		}
		if (fits(dividend, zeros)) {
			return new AwkDecimal(dividend * POWERS[zeros] % divisor, scaleOf(b));
		}
		int step = zerosThatFit(divisor);
		if (step == 0) {
			return BigArithmetic.mod(a, b);
		}
		// A long division, some digits at a time
		long remainder = dividend % divisor;
		for (int left = zeros; left > 0; left -= step) {
			remainder = remainder * POWERS[Math.min(left, step)] % divisor;
		}
		return new AwkDecimal(remainder, scaleOf(b));
	}

	/** Returns how many zeros a number, or any smaller one, can take in 64 bits. */
	private static int zerosThatFit(long value) {
		int zeros = 0;
		while (zeros < MAX_SCALE && fits(value, zeros + 1)) {
			zeros++;
		}
		return zeros;
	}

	/**
	 * Computes the integer part of a quotient.
	 *
	 * @param a {@linkplain #isExact(Number) exact} dividend
	 * @param b exact divisor
	 * @return the quotient truncated toward zero, or {@code null} when the divisor
	 *         is zero, or this method cannot compute with 64 bits only
	 */
	static Long divideToInteger(Number a, Number b) {
		int zeros = scaleOf(b) - scaleOf(a);
		long dividend = unscaledOf(a);
		long divisor = unscaledOf(b);
		if (divisor == 0) {
			return null;
		}
		if (zeros <= 0) {
			// A divisor that does not fit is larger than the dividend
			return fits(divisor, -zeros) ? quotientThatFits(dividend, divisor * POWERS[-zeros]) : Long.valueOf(0);
		}
		if (fits(dividend, zeros)) {
			return quotientThatFits(dividend * POWERS[zeros], divisor);
		}
		int step = zerosThatFit(divisor);
		if (step == 0 || Math.abs(a.doubleValue() / b.doubleValue()) > MAX_QUOTIENT) {
			return null;
		}
		// A long division, some digits at a time
		long quotient = dividend / divisor;
		long remainder = dividend % divisor;
		for (int left = zeros; left > 0; left -= step) {
			long power = POWERS[Math.min(left, step)];
			quotient = quotient * power + remainder * power / divisor;
			remainder = remainder * power % divisor;
		}
		return quotient;
	}

	private static Long quotientThatFits(long dividend, long divisor) {
		return dividend == Long.MIN_VALUE && divisor == -1 ? null : Long.valueOf(dividend / divisor);
	}

	/**
	 * Raises a number to an integer power.
	 *
	 * @param base {@linkplain #isExact(Number) exact} base
	 * @param exponent exponent
	 * @return the power, or {@code null} when it is not exact
	 */
	static Number pow(Number base, long exponent) {
		if (exponent < 0) {
			return exponent == Long.MIN_VALUE || unscaledOf(base) == 0 ? null : inversePower(base, -exponent);
		}
		AwkDecimal result = new AwkDecimal(1, 0);
		Number square = strip(base);
		for (long bits = exponent; bits != 0; bits >>>= 1) {
			if ((bits & 1) != 0) {
				result = square == null ? null : product(result, square);
				if (result == null) {
					return null;
				}
			}
			square = square == null ? null : product(square, square);
		}
		return result;
	}

	/** Returns the inverse of a number, {@code null} when it is not exact. */
	private static Number inverse(Number number) {
		Number inverse = divide(Long.valueOf(1), number);
		if (inverse instanceof AwkDecimal) {
			return inverse;
		}
		if (!(inverse instanceof Double)) {
			// An integer may only be the integer part
			return POWERS[scaleOf(number)] % unscaledOf(number) == 0 ? inverse : null;
		}
		// A quotient has 15 digits at most, but a power as many as fit
		BigInteger[] digits = BigInteger.TEN.pow(MAX_SCALE + scaleOf(number)).divideAndRemainder(digitsOf(number));
		return digits[1].signum() == 0 && fits(digits[0], MAX_SCALE) ?
				new AwkDecimal(digits[0].longValue(), MAX_SCALE).strip() :
				null;
	}

	/** Raises the inverse of a number to a positive power, {@code null} when it is not exact. */
	private static Number inversePower(Number base, long exponent) {
		// When the inverse has too many decimals, its powers have even more
		Number inverse = inverse(base);
		Object result = inverse == null ? null : JRT.pow(inverse, exponent);
		return result instanceof Double ? null : (Number) result;
	}

	/**
	 * Compares two numbers.
	 *
	 * @param a {@linkplain #isExact(Number) exact} operand
	 * @param b exact operand
	 * @return a negative number, zero or a positive number as {@code a} is less
	 *         than, equal to or greater than {@code b}
	 */
	static int compare(Number a, Number b) {
		long x = unscaledOf(a);
		long y = unscaledOf(b);
		int shift = scaleOf(b) - scaleOf(a);
		if (shift > 0) {
			// The magnitude of a number that does not fit is the larger one
			return fits(x, shift) ? Long.compare(x * POWERS[shift], y) : Long.signum(x);
		}
		if (shift < 0) {
			return fits(y, -shift) ? Long.compare(x, y * POWERS[-shift]) : -Long.signum(y);
		}
		return Long.compare(x, y);
	}

	/**
	 * Returns the opposite of this number.
	 *
	 * @return the opposite
	 */
	Number negate() {
		if (unscaled != Long.MIN_VALUE) {
			return new AwkDecimal(-unscaled, scale);
		}
		// Its last digit is 8: only an integer without decimals has one more bit
		return scale == 0 ? BigArithmetic.negate(this) : (Number) Double.valueOf(-doubleValue());
	}

	/**
	 * Returns whether this number has no fractional part.
	 *
	 * @return {@code true} for an integer
	 */
	public boolean isIntegral() {
		return scale == 0 || unscaled % POWERS[scale] == 0;
	}

	/**
	 * Returns the integer that is the closest to this number, the even one when
	 * there are two.
	 *
	 * @return the rounded number
	 */
	long roundedValue() {
		return toBigDecimal().setScale(0, RoundingMode.HALF_EVEN).longValue();
	}

	/**
	 * Returns this number as a {@link BigDecimal}.
	 *
	 * @return the same number
	 */
	public BigDecimal toBigDecimal() {
		return BigDecimal.valueOf(unscaled, scale);
	}

	/**
	 * Returns the integer part of this number, or the closest {@code int} when it
	 * does not fit, as {@link Double#intValue()} does.
	 */
	@Override
	public int intValue() {
		// The closest double may be the next integer
		return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, longValue()));
	}

	/**
	 * Returns the integer part of this number.
	 */
	@Override
	public long longValue() {
		return unscaled / POWERS[scale];
	}

	/** {@inheritDoc} */
	@Override
	public float floatValue() {
		return (float) doubleValue();
	}

	/**
	 * Returns the double that is the closest to this number, as
	 * {@link Double#parseDouble(String)} reads it.
	 */
	@Override
	public double doubleValue() {
		if (Math.abs(unscaled) <= MAX_DOUBLE_INTEGER && unscaled != Long.MIN_VALUE) {
			// Doubles hold both numbers: their quotient is rounded only once
			return unscaled / DOUBLE_POWERS[scale];
		}
		return unscaled == Long.MIN_VALUE ? toBigDecimal().doubleValue() : longDigitsValue();
	}

	/**
	 * Converts more digits than a double holds: divides them by 5^scale, with at
	 * least 62 significant bits, for the double to be rounded only once. Dividing
	 * by 2^scale then only changes the exponent.
	 */
	private double longDigitsValue() {
		long divisor = POWERS_OF_FIVE[scale];
		long quotient = Math.abs(unscaled) / divisor;
		long remainder = Math.abs(unscaled) % divisor;
		int shift = scale;
		for (int free = Long.numberOfLeadingZeros(quotient) - 1; free > 0; free = Long.numberOfLeadingZeros(quotient) - 1) {
			// The remainder has 42 bits at most
			int bits = Math.min(free, 21);
			remainder <<= bits;
			quotient = (quotient << bits) + remainder / divisor;
			remainder %= divisor;
			shift += bits;
		}
		// The last bit tells that the number is above a halfway one
		double value = Math.scalb((double) (remainder == 0 ? quotient : quotient | 1), -shift);
		return unscaled < 0 ? -value : value;
	}

	/** {@inheritDoc} */
	@Override
	public int compareTo(AwkDecimal other) {
		return compare(this, other);
	}

	/**
	 * Returns whether an object is the same number, whatever its trailing zeros.
	 */
	@Override
	public boolean equals(Object other) {
		return other instanceof AwkDecimal && compare(this, (AwkDecimal) other) == 0;
	}

	/** {@inheritDoc} */
	@Override
	public int hashCode() {
		AwkDecimal stripped = strip();
		return Long.hashCode(stripped.unscaled) * 31 + stripped.scale;
	}

	/**
	 * Returns the digits of this number, without trailing zeros.
	 */
	@Override
	public String toString() {
		AwkDecimal stripped = strip();
		return stripped.toBigDecimal().toPlainString();
	}
}
