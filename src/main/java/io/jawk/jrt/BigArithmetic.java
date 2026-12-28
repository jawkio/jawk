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
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Arithmetic on the numbers that neither a {@link Long} nor a {@link Double}
 * holds exactly.
 * <p>
 * {@link JRT} computes with {@code long} and {@code double} primitives, and only
 * calls this class when an integer result overflows 64 bits, or when an operand
 * is already a big number or a text. The numbers of AWK are therefore:
 * </p>
 * <ul>
 * <li>{@link Long} (or {@link Integer}): an integer that fits in 64 bits;</li>
 * <li>{@link BigInteger}: any larger integer. It is exact, up to
 * {@link #MAX_INTEGER_BITS}; beyond, the number is a {@link Double} again,
 * most likely an infinity. The bound keeps a script whose numbers grow without
 * end (a hash without a modulus) from taking all the memory and time;</li>
 * <li>{@link AwkDecimal}: a decimal number whose digits fit in 64 bits;</li>
 * <li>{@link Double}: any other number with a fractional part, as in any AWK. An
 * operation between one of the numbers above and a {@code Double} is a
 * {@code Double};</li>
 * <li>{@link BigDecimal}: a decimal number handed over by Java, and whatever is
 * computed from it, also with a {@code Double}, which is then taken for the
 * decimal number it prints as ({@code 0.1} is a tenth). Results are rounded to
 * {@link #DECIMAL_DIGITS} significant digits, or to as many as the operands have
 * when they have more. Those of integers are not rounded.</li>
 * </ul>
 */
final class BigArithmetic {

	/** Size beyond which an integer is not exact anymore: more than 315,000 decimal digits. */
	static final int MAX_INTEGER_BITS = 1 << 20;

	/** Number of decimal digits that always fit in {@link #MAX_INTEGER_BITS}. */
	static final int MAX_INTEGER_DIGITS = 315_652;

	/** Longest text of an integer that may be exact: a sign, and octal digits of 3 bits. */
	private static final int MAX_INTEGER_TEXT = MAX_INTEGER_BITS / 3 + 2;

	/** Number of decimal digits below which algorithms that take the square of the time are the fastest. */
	private static final int DIGITS_AT_ONCE = 1024;

	/** Significant digits of a computed {@link BigDecimal}: those of IEEE 754's decimal128. */
	static final int DECIMAL_DIGITS = 34;

	/** 2^53: a double holds every integer up to this one. */
	private static final double TWO_POW_53 = 9007199254740992.0;

	/** Significant bits of a double. */
	private static final int DOUBLE_BITS = 53;

	/** Largest exponent {@link BigDecimal#pow(int, MathContext)} takes. */
	private static final int MAX_DECIMAL_EXPONENT = 999_999_999;

	/** Digits a {@link BigDecimal} division keeps past those of the integer part of its dividend. */
	private static final int QUOTIENT_GUARD_DIGITS = 3;

	/** Bits computed of a quotient that is then rounded to the 53 bits of a double. */
	private static final int QUOTIENT_BITS = 62;

	/** The smallest shift that may make a quotient of 62 bits a double below 2^-1022. */
	private static final int MIN_SUBNORMAL_SHIFT = 1022 + QUOTIENT_BITS - 1;

	/** The largest shift that may leave a quotient of 63 bits a double above zero. */
	private static final int MAX_SUBNORMAL_SHIFT = 1075 + QUOTIENT_BITS + 1;

	private static final MathContext DECIMAL_CONTEXT = new MathContext(DECIMAL_DIGITS, RoundingMode.HALF_EVEN);

	private BigArithmetic() {
		throw new UnsupportedOperationException();
	}

	/**
	 * Returns whether a number needs this class.
	 *
	 * @param number number to examine
	 * @return {@code true} for a {@link BigInteger} or a {@link BigDecimal}
	 */
	static boolean isBig(Object number) {
		return number instanceof BigInteger || number instanceof BigDecimal;
	}

	/**
	 * Returns the AWK number of an integer: a {@link Long} when it fits.
	 *
	 * @param value integer
	 * @return a {@link Long}, or {@code value} itself
	 */
	static Number toLongIfFits(BigInteger value) {
		return value.bitLength() < Long.SIZE ? (Number) Long.valueOf(value.longValue()) : value;
	}

	/** Returns the AWK number of a computed integer, a {@link Double} when it is too large to stay exact. */
	private static Number integerResult(BigInteger value) {
		return value.bitLength() > MAX_INTEGER_BITS ? (Number) Double.valueOf(value.doubleValue()) : toLongIfFits(value);
	}

	/**
	 * Parses the digits of an integer, as {@link BigInteger#BigInteger(String, int)}
	 * does, but within the size limit of integers, and in a time that stays short
	 * for a text of 100,000 digits.
	 *
	 * @param digits digits, with an optional leading minus sign
	 * @param radix 8, 10 or 16
	 * @return the integer, or a {@link Double} when it is too large to stay exact
	 */
	static Number parseInteger(String digits, int radix) {
		if (digits.length() <= MAX_INTEGER_TEXT) {
			boolean negative = !digits.isEmpty() && digits.charAt(0) == '-';
			BigInteger magnitude = parseDigits(digits, negative ? 1 : 0, radix);
			return integerResult(negative ? magnitude.negate() : magnitude);
		}
		// Leading zeros do not make a number large
		int sign = digits.charAt(0) == '-' ? 1 : 0;
		int first = sign;
		while (first < digits.length() - 1 && digits.charAt(first) == '0') {
			first++;
		}
		if (first > sign) {
			return parseInteger(digits.substring(0, sign) + digits.substring(first), radix);
		}
		return radix == 10 ? Double.parseDouble(digits) : Double.POSITIVE_INFINITY;
	}

	/**
	 * Parses digits. {@code new BigInteger(String)} takes a time that
	 * grows with the square of their number: a long text is cut in two parts, each
	 * parsed the same way, that a fast multiplication puts together.
	 */
	private static BigInteger parseDigits(String digits, int start, int radix) {
		int length = digits.length() - start;
		if (length <= DIGITS_AT_ONCE) {
			return new BigInteger(digits.substring(start), radix);
		}
		// powers.get(k) is radix^(DIGITS_AT_ONCE * 2^k)
		List<BigInteger> powers = new ArrayList<BigInteger>();
		BigInteger power = BigInteger.valueOf(radix).pow(DIGITS_AT_ONCE);
		for (int low = DIGITS_AT_ONCE; low < length; low *= 2) {
			powers.add(power);
			power = low * 2 < length ? power.multiply(power) : power;
		}
		return parseDigits(digits, start, digits.length(), radix, powers, powers.size() - 1);
	}

	private static BigInteger parseDigits(
			String digits,
			int start,
			int end,
			int radix,
			List<BigInteger> powers,
			int level) {
		if (end - start <= DIGITS_AT_ONCE) {
			return new BigInteger(digits.substring(start, end), radix);
		}
		int middle = end - (DIGITS_AT_ONCE << level);
		if (middle <= start) {
			return parseDigits(digits, start, end, radix, powers, level - 1);
		}
		return parseDigits(digits, start, middle, radix, powers, level - 1).multiply(powers.get(level))
				.add(parseDigits(digits, middle, end, radix, powers, level - 1));
	}

	/** Returns the value of an integral number, {@code null} for any other type of number. */
	private static BigInteger integerOf(Number number) {
		if (number instanceof BigInteger) {
			return (BigInteger) number;
		}
		return isSmallInteger(number) || number instanceof AwkDecimal && ((AwkDecimal) number).isIntegral() ?
				BigInteger.valueOf(number.longValue()) :
				null;
	}

	/** Returns whether a number is an integer or an {@link AwkDecimal}. */
	private static boolean hasDigits(Number number) {
		return number instanceof BigInteger || AwkDecimal.isExact(number);
	}

	private static boolean isSmallInteger(Number number) {
		return number instanceof Long || number instanceof Integer || number instanceof Short || number instanceof Byte;
	}

	/**
	 * Returns the decimal value of a number, {@code null} for an infinity or NaN.
	 * A double is the decimal number it prints as in Java: the shortest one that
	 * reads back as the same double.
	 */
	private static BigDecimal decimalOf(Number number) {
		if (number instanceof BigDecimal) {
			return (BigDecimal) number;
		}
		if (number instanceof BigInteger) {
			return new BigDecimal((BigInteger) number);
		}
		if (isSmallInteger(number)) {
			return BigDecimal.valueOf(number.longValue());
		}
		if (number instanceof AwkDecimal) {
			// The zeros that computing left would show in the results
			return ((AwkDecimal) number).strip().toBigDecimal();
		}
		double d = number.doubleValue();
		return Double.isNaN(d) || Double.isInfinite(d) ? null : BigDecimal.valueOf(d);
	}

	/** Returns the number of digits before the decimal point, zero or less for a number below 0.1. */
	private static long integerDigits(BigDecimal value) {
		return (long) value.precision() - value.scale();
	}

	/** Returns the precision for a result of two numbers. */
	private static MathContext decimalContext(BigDecimal x, BigDecimal y) {
		return decimalContext(Math.max(x.precision(), y.precision()));
	}

	/**
	 * Returns whether two decimal numbers are integers, which compute exactly as
	 * those of any other type: {@code a - int(a / b) * b} is a remainder. It does
	 * not look for zeros in a fractional part.
	 */
	private static boolean areIntegers(BigDecimal x, BigDecimal y) {
		return x.scale() <= 0 && y.scale() <= 0 && integerDigits(x) + integerDigits(y) <= MAX_INTEGER_DIGITS;
	}

	private static MathContext decimalContext(int digits) {
		return digits <= DECIMAL_DIGITS ? DECIMAL_CONTEXT : new MathContext(digits, RoundingMode.HALF_EVEN);
	}

	/**
	 * Adds two numbers, at least one of which is big, or two integers whose sum
	 * overflows 64 bits.
	 *
	 * @param a left operand
	 * @param b right operand
	 * @return the sum
	 */
	static Number add(Number a, Number b) {
		if (a instanceof BigDecimal || b instanceof BigDecimal) {
			BigDecimal x = decimalOf(a);
			BigDecimal y = decimalOf(b);
			if (x != null && y != null) {
				try {
					return areIntegers(x, y) ? x.add(y) : x.add(y, decimalContext(x, y));
				} catch (ArithmeticException outOfRange) {
					return a.doubleValue() + b.doubleValue();
				}
			}
		} else {
			BigInteger x = integerOf(a);
			BigInteger y = integerOf(b);
			if (x != null && y != null) {
				return integerResult(x.add(y));
			}
			if (hasDigits(a) && hasDigits(b)) {
				return digitsResult(
						alignedDigits(a, b).add(alignedDigits(b, a)),
						Math.max(AwkDecimal.scaleOf(a), AwkDecimal.scaleOf(b)),
						a.doubleValue() + b.doubleValue());
			}
		}
		return a.doubleValue() + b.doubleValue();
	}

	/**
	 * Subtracts two numbers, at least one of which is big, or two integers whose
	 * difference overflows 64 bits.
	 *
	 * @param a left operand
	 * @param b right operand
	 * @return the difference
	 */
	static Number subtract(Number a, Number b) {
		if (a instanceof BigDecimal || b instanceof BigDecimal) {
			BigDecimal x = decimalOf(a);
			BigDecimal y = decimalOf(b);
			if (x != null && y != null) {
				try {
					return areIntegers(x, y) ? x.subtract(y) : x.subtract(y, decimalContext(x, y));
				} catch (ArithmeticException outOfRange) {
					return a.doubleValue() - b.doubleValue();
				}
			}
		} else {
			BigInteger x = integerOf(a);
			BigInteger y = integerOf(b);
			if (x != null && y != null) {
				return integerResult(x.subtract(y));
			}
			if (hasDigits(a) && hasDigits(b)) {
				return digitsResult(
						alignedDigits(a, b).subtract(alignedDigits(b, a)),
						Math.max(AwkDecimal.scaleOf(a), AwkDecimal.scaleOf(b)),
						a.doubleValue() - b.doubleValue());
			}
		}
		return a.doubleValue() - b.doubleValue();
	}

	/**
	 * Multiplies two numbers, at least one of which is big, or two integers whose
	 * product overflows 64 bits.
	 *
	 * @param a left operand
	 * @param b right operand
	 * @return the product
	 */
	static Number multiply(Number a, Number b) {
		if (a instanceof BigDecimal || b instanceof BigDecimal) {
			BigDecimal x = decimalOf(a);
			BigDecimal y = decimalOf(b);
			if (x != null && y != null) {
				try {
					return areIntegers(x, y) ? x.multiply(y) : x.multiply(y, decimalContext(x, y));
				} catch (ArithmeticException outOfRange) {
					return a.doubleValue() * b.doubleValue();
				}
			}
		} else {
			BigInteger x = integerOf(a);
			BigInteger y = integerOf(b);
			// The product has at least one bit less than its operands together
			if (x != null && y != null) {
				if (x.bitLength() + y.bitLength() - 1 <= MAX_INTEGER_BITS) {
					return integerResult(x.multiply(y));
				}
			} else if (hasDigits(a) && hasDigits(b)) {
				return digitsResult(
						AwkDecimal.digitsOf(a).multiply(AwkDecimal.digitsOf(b)),
						AwkDecimal.scaleOf(a) + AwkDecimal.scaleOf(b),
						a.doubleValue() * b.doubleValue());
			}
		}
		return a.doubleValue() * b.doubleValue();
	}

	/**
	 * Divides two numbers, at least one of which is big, or two integers whose
	 * quotient does not fit in 64 bits. The quotient of two integers is an integer
	 * when there is no remainder or from 2^53, and a double otherwise. Its integer
	 * part is exact.
	 *
	 * @param a dividend
	 * @param b divisor
	 * @return the quotient
	 */
	static Number divide(Number a, Number b) {
		BigDecimal x = decimalOf(a);
		BigDecimal y = decimalOf(b);
		if (x == null || y == null || y.signum() == 0) {
			return a.doubleValue() / b.doubleValue();
		}
		if (!(a instanceof BigDecimal) && !(b instanceof BigDecimal)) {
			return hasDigits(a) && hasDigits(b) ?
					divideIntegers(alignedDigits(a, b), alignedDigits(b, a)) :
					a.doubleValue() / b.doubleValue();
		}
		// Enough digits for the quotient of two integers not to be rounded up to
		// the next one
		long integerPart = areIntegers(x, y) ? integerDigits(x) : Math.min(x.precision(), integerDigits(x));
		int digits = (int) Math.max(integerPart + QUOTIENT_GUARD_DIGITS, Math.max(x.precision(), y.precision()));
		try {
			MathContext context = decimalContext(digits);
			BigDecimal quotient = divide(x, y, context);
			// int() gives the exact integer part: a quotient is not rounded up to the next one
			boolean roundedUp = stripFractionZeros(quotient).scale() <= 0
					&& quotient.multiply(y).abs().compareTo(x.abs()) > 0;
			return roundedUp ? divide(x, y, new MathContext(context.getPrecision(), RoundingMode.DOWN)) : quotient;
		} catch (ArithmeticException outOfRange) {
			return a.doubleValue() / b.doubleValue();
		}
	}

	private static Number divideIntegers(BigInteger dividend, BigInteger divisor) {
		BigInteger[] quotientAndRemainder = dividend.divideAndRemainder(divisor);
		if (quotientAndRemainder[1].signum() == 0 || quotientAndRemainder[0].bitLength() > DOUBLE_BITS) {
			return integerResult(quotientAndRemainder[0]);
		}
		double magnitude = roundedQuotient(dividend.abs(), divisor.abs());
		Number quotient = withIntegerPart(
				dividend.signum() == divisor.signum() ? magnitude : -magnitude,
				quotientAndRemainder[0].longValue());
		Number exact = AwkDecimal.fromDouble(quotient.doubleValue());
		boolean isExact = exact instanceof AwkDecimal
				&& AwkDecimal.digitsOf(exact)
						.multiply(divisor)
						.equals(dividend.multiply(BigInteger.TEN.pow(AwkDecimal.scaleOf(exact))));
		return isExact ? exact : quotient;
	}

	/**
	 * Returns the quotient of two integers which has a remainder: a double with
	 * the exact integer part, or this integer part from 2^53, where a double has no
	 * fractional part.
	 *
	 * @param quotient the quotient, that rounding may have moved to another integer
	 * @param integerPart the exact quotient, truncated toward zero
	 * @return the quotient, whose truncation toward zero is {@code integerPart}
	 */
	static Number withIntegerPart(double quotient, long integerPart) {
		if (integerPart >= TWO_POW_53 || integerPart <= -TWO_POW_53) {
			return integerPart;
		}
		long rounded = (long) quotient;
		if (rounded == integerPart) {
			return quotient;
		}
		return Math.abs(rounded) < Math.abs(integerPart) ?
				(double) integerPart :
				Math.nextAfter(integerPart + Math.signum(quotient), 0.0);
	}

	/** Returns the double that is the closest to the quotient, below 2^54, of two positive integers. */
	private static double roundedQuotient(BigInteger dividend, BigInteger divisor) {
		// The integer part of quotient * 2^shift has 62 or 63 bits
		int shift = QUOTIENT_BITS - dividend.bitLength() + divisor.bitLength();
		BigInteger[] quotientAndRemainder = dividend.shiftLeft(shift).divideAndRemainder(divisor);
		// The last bit tells that the quotient is above a number halfway between two doubles
		long bits = quotientAndRemainder[0].longValue() | (quotientAndRemainder[1].signum() == 0 ? 0 : 1);
		if (shift < MIN_SUBNORMAL_SHIFT) {
			return Math.scalb((double) bits, -shift);
		}
		// Very small doubles have fewer bits: scalb() would round a second time
		return shift > MAX_SUBNORMAL_SHIFT ?
				0.0 :
				new BigDecimal(bits).divide(new BigDecimal(BigInteger.ONE.shiftLeft(shift))).doubleValue();
	}

	/**
	 * Returns a computed number.
	 *
	 * @param digits digits of the number
	 * @param scale number of digits after the decimal point
	 * @param rounded the number as a double
	 * @return an integer, an {@link AwkDecimal} when the digits fit, or {@code rounded}
	 */
	private static Number digitsResult(BigInteger digits, int scale, double rounded) {
		BigInteger stripped = digits;
		int decimals = scale;
		while (decimals > 0 && !stripped.testBit(0)) {
			BigInteger[] tenth = stripped.divideAndRemainder(BigInteger.TEN);
			if (tenth[1].signum() != 0) {
				break;
			}
			stripped = tenth[0];
			decimals--;
		}
		if (decimals == 0) {
			return integerResult(stripped);
		}
		return AwkDecimal.fits(stripped, decimals) ? new AwkDecimal(stripped.longValue(), decimals) : (Number) rounded;
	}

	/** Returns the digits of a number, with as many decimals as another one when it has more. */
	private static BigInteger alignedDigits(Number number, Number other) {
		int zeros = AwkDecimal.scaleOf(other) - AwkDecimal.scaleOf(number);
		BigInteger digits = AwkDecimal.digitsOf(number);
		return zeros > 0 ? digits.multiply(BigInteger.TEN.pow(zeros)) : digits;
	}

	/**
	 * Divides two decimal numbers. {@link BigDecimal#divide(BigDecimal, MathContext)}
	 * removes the trailing zeros of the quotient one by one, in a time that grows
	 * with the square of the number of digits.
	 */
	private static BigDecimal divide(BigDecimal x, BigDecimal y, MathContext context) {
		if (context.getPrecision() <= DIGITS_AT_ONCE) {
			return x.divide(y, context);
		}
		int shift = Math.max(0, context.getPrecision() + QUOTIENT_GUARD_DIGITS + y.precision() - x.precision());
		BigInteger[] quotientAndRemainder = x.unscaledValue()
				.multiply(BigInteger.TEN.pow(shift))
				.divideAndRemainder(y.unscaledValue());
		BigInteger quotient = quotientAndRemainder[0];
		long scale = (long) x.scale() - y.scale() + shift;
		if (quotientAndRemainder[1].signum() != 0) {
			// One more digit, for the quotient to round as with all the others
			quotient = quotient.multiply(BigInteger.TEN).add(BigInteger.valueOf(quotient.signum()));
			scale++;
		}
		return stripFractionZeros(new BigDecimal(quotient, Math.toIntExact(scale)).round(context));
	}

	/**
	 * Computes a remainder, with the sign of the dividend, as C's {@code fmod()}
	 * does. At least one operand is big.
	 *
	 * @param a dividend
	 * @param b divisor
	 * @return the remainder
	 */
	static Number mod(Number a, Number b) {
		if (a instanceof BigDecimal || b instanceof BigDecimal) {
			BigDecimal x = decimalOf(a);
			BigDecimal y = decimalOf(b);
			if (x != null && y != null && y.signum() != 0) {
				if (x.abs().compareTo(y.abs()) < 0) {
					return x;
				}
				// The remainder takes an exact integer quotient
				if (integerDigits(x) - integerDigits(y) < MAX_INTEGER_DIGITS) {
					// BigDecimal.remainder() removes the zeros of the quotient one by one
					int scale = Math.max(x.scale(), y.scale());
					try {
						return new BigDecimal(
								x.setScale(scale).unscaledValue().remainder(y.setScale(scale).unscaledValue()),
								scale);
					} catch (ArithmeticException outOfRange) {
						return a.doubleValue() % b.doubleValue();
					}
				}
			}
		} else {
			if (hasDigits(a) && hasDigits(b) && AwkDecimal.digitsOf(b).signum() != 0) {
				BigInteger remainder = alignedDigits(a, b).remainder(alignedDigits(b, a));
				int scale = Math.max(AwkDecimal.scaleOf(a), AwkDecimal.scaleOf(b));
				// The digits fit as those of the operand with the most decimals do
				return scale == 0 ? toLongIfFits(remainder) : new AwkDecimal(remainder.longValueExact(), scale);
			}
		}
		return a.doubleValue() % b.doubleValue();
	}

	/**
	 * Raises a number to a power whose exact value is not known to fit in a
	 * double.
	 * <p>
	 * An integer to the power of a non-negative integer is an integer, and a
	 * {@link BigDecimal} to the power of an integer a {@link BigDecimal}. Any
	 * other power is a double.
	 * </p>
	 *
	 * @param a base
	 * @param b exponent
	 * @return {@code a} to the power of {@code b}
	 */
	static Number pow(Number a, Number b) {
		if (a instanceof BigDecimal || b instanceof BigDecimal) {
			BigDecimal x = decimalOf(a);
			BigDecimal y = decimalOf(b);
			if (x != null && y != null && (y.signum() >= 0 || x.signum() != 0)) {
				long exponent = toLong(y);
				if (exponent >= -MAX_DECIMAL_EXPONENT
						&& exponent <= MAX_DECIMAL_EXPONENT
						&& BigDecimal.valueOf(exponent).compareTo(y) == 0) {
					try {
						if (x.scale() <= 0 && exponent >= 0 && integerDigits(x) * exponent <= MAX_INTEGER_DIGITS) {
							return x.pow((int) exponent);
						}
						MathContext context = decimalContext(x.precision());
						return exponent < 0 && x.precision() > DIGITS_AT_ONCE ?
								divide(BigDecimal.ONE, x.pow((int) -exponent, context), context) :
								x.pow((int) exponent, context);
					} catch (ArithmeticException outOfRange) {
						return Math.pow(a.doubleValue(), b.doubleValue());
					}
				}
			}
			return Math.pow(a.doubleValue(), b.doubleValue());
		}
		BigInteger x = integerOf(a);
		BigInteger y = integerOf(b);
		if (x == null || y == null || y.signum() < 0) {
			return Math.pow(a.doubleValue(), b.doubleValue());
		}
		if (y.signum() == 0 || x.equals(BigInteger.ONE)) {
			return Long.valueOf(1L);
		}
		if (x.signum() == 0) {
			return Long.valueOf(0L);
		}
		if (x.negate().equals(BigInteger.ONE)) {
			return Long.valueOf(y.testBit(0) ? -1L : 1L);
		}
		// 2^k <= |x| < 2^(k + 1), so that x^y has at least k * y bits
		int k = x.abs().bitLength() - 1;
		if (y.bitLength() >= Integer.SIZE || (long) k * y.intValue() > MAX_INTEGER_BITS) {
			return Double.valueOf(x.signum() < 0 && y.testBit(0) ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY);
		}
		return integerResult(x.pow(y.intValue()));
	}

	/**
	 * Negates a big number, or the {@code long} whose opposite is not one.
	 *
	 * @param number number to negate
	 * @return the opposite
	 */
	static Number negate(Number number) {
		if (number instanceof BigDecimal) {
			return ((BigDecimal) number).negate();
		}
		return toLongIfFits(integerOf(number).negate());
	}

	/**
	 * Truncates a big number toward zero. The type of the number does not change.
	 *
	 * @param number big number to truncate
	 * @return the truncated number
	 */
	static Number truncate(Number number) {
		if (!(number instanceof BigDecimal)) {
			return number;
		}
		BigDecimal decimal = (BigDecimal) number;
		if (decimal.scale() <= 0) {
			return decimal;
		}
		return integerDigits(decimal) <= 0 ? BigDecimal.ZERO : decimal.setScale(0, RoundingMode.DOWN);
	}

	/**
	 * Computes the square root of a big number: exact for the square of an
	 * integer, a double otherwise.
	 *
	 * @param number big number
	 * @return the square root
	 */
	static Number sqrt(Number number) {
		double d = Math.sqrt(number.doubleValue());
		BigInteger value = number instanceof BigDecimal && ((BigDecimal) number).scale() > 0 ? null : toInteger(number);
		if (value == null || value.signum() <= 0) {
			return Double.valueOf(d);
		}
		// Newton's method, from a power of two above the root
		BigInteger root = BigInteger.ONE.shiftLeft((value.bitLength() + 1) / 2);
		if (d < TWO_POW_53) {
			root = BigInteger.valueOf((long) d + 1L);
		} else if (!Double.isInfinite(d)) {
			// A little above, for the error of the double
			root = BigDecimal.valueOf(d + 2 * Math.ulp(d)).toBigInteger();
		}
		BigInteger next = root.add(value.divide(root)).shiftRight(1);
		while (next.compareTo(root) < 0) {
			root = next;
			next = root.add(value.divide(root)).shiftRight(1);
		}
		if (root.multiply(root).equals(value)) {
			return toLongIfFits(root);
		}
		return Double.isInfinite(d) ? root.doubleValue() : d;
	}

	/**
	 * Computes the natural logarithm of a big number, also when a double does not
	 * hold the number itself.
	 *
	 * @param number big number
	 * @return the natural logarithm
	 */
	static double log(Number number) {
		double d = number.doubleValue();
		if (d != 0 && !Double.isInfinite(d)) {
			return Math.log(d);
		}
		if (number instanceof BigDecimal) {
			BigDecimal decimal = (BigDecimal) number;
			if (decimal.signum() == 0) {
				return Math.log(d);
			}
			return log(decimal.unscaledValue()) - decimal.scale() * Math.log(10);
		}
		BigInteger integer = (BigInteger) number;
		int shift = Math.max(0, integer.bitLength() - Double.MAX_EXPONENT);
		return Math.log(integer.shiftRight(shift).doubleValue()) + shift * Math.log(2);
	}

	/**
	 * Compares two numbers, at least one of which is big, for one of the AWK
	 * relational operators.
	 * <p>
	 * An integer compares with a double as {@code Long} does, once converted to a
	 * double.
	 * </p>
	 *
	 * @param a left operand
	 * @param b right operand
	 * @param mode as in {@link JRT#compare2(Object, Object, int)}
	 * @return the result of the comparison
	 */
	static boolean compare(Number a, Number b, int mode) {
		if (isNotFinite(a)) {
			// Any finite number compares alike with an infinity or NaN
			return JRT.compareNumbers(a.doubleValue(), 0, mode);
		}
		if (isNotFinite(b)) {
			return JRT.compareNumbers(0, b.doubleValue(), mode);
		}
		int comparison;
		if (a instanceof BigDecimal || b instanceof BigDecimal || a instanceof AwkDecimal || b instanceof AwkDecimal) {
			comparison = decimalOf(a).compareTo(decimalOf(b));
		} else {
			BigInteger x = integerOf(a);
			BigInteger y = integerOf(b);
			if (x == null || y == null) {
				return JRT.compareNumbers(a.doubleValue(), b.doubleValue(), mode);
			}
			comparison = x.compareTo(y);
		}
		return JRT.compareNumbers(comparison, 0, mode);
	}

	/** Returns whether a number is an infinity or NaN: a big number never is, even when it is one as a double. */
	private static boolean isNotFinite(Number number) {
		return !isBig(number) && isNotFinite(number.doubleValue());
	}

	private static boolean isNotFinite(double d) {
		return Double.isNaN(d) || Double.isInfinite(d);
	}

	/**
	 * Orders two numbers of any type by their exact value: the JDK only compares
	 * numbers of the same type. Unlike the relational
	 * operators, which convert an integer to a double to compare it with one, the
	 * order is total, as sorting requires. NaN comes last.
	 *
	 * @param a first number
	 * @param b second number
	 * @return a negative number, zero or a positive number as {@code a} comes
	 *         before, with or after {@code b}
	 */
	static int order(Number a, Number b) {
		if (isSmallInteger(a) && isSmallInteger(b)) {
			return Long.compare(a.longValue(), b.longValue());
		}
		if (AwkDecimal.isExact(a) && AwkDecimal.isExact(b)) {
			return AwkDecimal.compare(a, b);
		}
		double x = isBig(a) ? 0 : a.doubleValue();
		double y = isBig(b) ? 0 : b.doubleValue();
		if (isNotFinite(x) || isNotFinite(y)) {
			return Double.compare(x, y);
		}
		if ((x < y || x > y) && !isBig(a) && !isBig(b)) {
			// Rounding to a double may make two numbers equal, but never swaps them
			return x < y ? -1 : 1;
		}
		if (isBig(a)
				|| isBig(b)
				|| isLargeInteger(a)
				|| isLargeInteger(b)
				|| a instanceof AwkDecimal
				|| b instanceof AwkDecimal) {
			return exactDecimalOf(a).compareTo(exactDecimalOf(b));
		}
		// Adding zero makes 0 of -0, which equals it
		return Double.compare(x + 0.0, y + 0.0);
	}

	/** Returns whether a double may not hold a {@code long}. */
	private static boolean isLargeInteger(Number number) {
		return isSmallInteger(number) && Math.abs(number.doubleValue()) >= TWO_POW_53;
	}

	/**
	 * Returns the value of a finite number, for sorting. A double is the decimal
	 * number that it prints as, but for a large one, which is an integer. The
	 * order of doubles is that of these values.
	 */
	private static BigDecimal exactDecimalOf(Number number) {
		if (isBig(number) || AwkDecimal.isExact(number)) {
			return decimalOf(number);
		}
		double d = number.doubleValue();
		if (Math.abs(d) < TWO_POW_53) {
			return BigDecimal.valueOf(d);
		}
		return new BigDecimal(d); // NOPMD - exact on purpose
	}

	/**
	 * Converts a big number to a {@code long}, truncating it toward zero. A value
	 * beyond the 64-bit range saturates, as a double does.
	 *
	 * @param number big number
	 * @return the closest {@code long} toward zero
	 */
	static long toLong(Number number) {
		if (number instanceof BigDecimal) {
			long digits = integerDigits((BigDecimal) number);
			if (digits <= 0 || ((BigDecimal) number).signum() == 0) {
				return 0L;
			}
			if (digits > 19) {
				return ((BigDecimal) number).signum() < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
			}
		}
		BigInteger integer = toInteger(number);
		if (integer.bitLength() < Long.SIZE) {
			return integer.longValue();
		}
		return integer.signum() < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
	}

	/**
	 * Returns the integer part of a big number.
	 *
	 * @param number big number
	 * @return the integer part, or {@code null} for a decimal number with an
	 *         exponent so large that its digits should not be written out
	 */
	static BigInteger toInteger(Number number) {
		if (number instanceof BigInteger) {
			return (BigInteger) number;
		}
		BigDecimal decimal = (BigDecimal) number;
		long digits = integerDigits(decimal);
		if (digits <= 0 || decimal.signum() == 0) {
			return BigInteger.ZERO;
		}
		return digits > MAX_INTEGER_DIGITS ? null : decimal.toBigInteger();
	}

	/**
	 * Returns the absolute value of a finite number, for the floating-point
	 * conversions of {@code printf} to round.
	 *
	 * @param number number to convert
	 * @return the exact value, or {@code null} when a double holds the number, or
	 *         when it has an exponent so large that its digits should not be
	 *         written out
	 */
	static BigDecimal toExactMagnitude(Number number) {
		if (number instanceof BigDecimal) {
			return Math.abs((long) ((BigDecimal) number).scale()) > MAX_INTEGER_DIGITS ? null : ((BigDecimal) number).abs();
		}
		if (number instanceof BigInteger || number instanceof AwkDecimal || isLargeInteger(number)) {
			return decimalOf(number).abs();
		}
		return null;
	}

	/**
	 * Removes the trailing zeros of the fractional part of a number. Unlike
	 * {@link BigDecimal#stripTrailingZeros()}, it leaves an integer as it is, and
	 * does not remove the zeros of a long number one by one.
	 *
	 * @param decimal number to convert
	 * @return the same number, whose scale is zero or less only for an integer
	 */
	static BigDecimal stripFractionZeros(BigDecimal decimal) {
		if (decimal.scale() <= 0) {
			return decimal;
		}
		if (decimal.signum() == 0) {
			return BigDecimal.ZERO;
		}
		if (decimal.precision() <= DIGITS_AT_ONCE) {
			return decimal.stripTrailingZeros();
		}
		String digits = decimal.unscaledValue().toString();
		int end = digits.length();
		int minimum = Math.max(1, end - decimal.scale());
		while (end > minimum && digits.charAt(end - 1) == '0') {
			end--;
		}
		int zeros = digits.length() - end;
		return zeros == 0 ? decimal : decimal.setScale(decimal.scale() - zeros);
	}

	/** Returns whether a number has no fractional part. */
	static boolean isIntegral(BigDecimal decimal) {
		return stripFractionZeros(decimal).scale() <= 0;
	}

	/**
	 * Returns the text of a number: an integral value without a fractional part,
	 * as any number of AWK, and all the significant digits of another one.
	 * {@link BigDecimal#toPlainString()} would keep the zeros of {@code 1.50}, which
	 * AWK prints as {@code 1.5}, and write the billion zeros of
	 * {@code new BigDecimal("1E+1000000000")}.
	 *
	 * @param decimal number to convert
	 * @return its text, with a period as decimal separator
	 */
	static String toText(BigDecimal decimal) {
		if (decimal.signum() == 0) {
			return "0";
		}
		BigDecimal shortest = stripFractionZeros(decimal);
		if (shortest.scale() > 0) {
			return shortest.toString();
		}
		BigInteger integer = toInteger(shortest);
		if (integer != null) {
			return integer.toString();
		}
		try {
			return shortest.stripTrailingZeros().toString();
		} catch (ArithmeticException outOfRange) {
			return shortest.toString();
		}
	}
}
