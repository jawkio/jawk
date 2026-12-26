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

import java.math.BigInteger;

/**
 * Quotient of two integers that a double rounds to an integer, or past one: the
 * double it is for AWK, which also knows its exact integer part.
 * <p>
 * It is a {@link Double} in every respect, but for {@code int(x / y)}, which is
 * exact whatever the size of {@code x} and {@code y}.
 * </p>
 */
final class RoundedQuotient extends Number {

	private static final long serialVersionUID = 1L;

	/** The quotient, rounded. */
	private final double value;

	/** The integer part of the exact quotient. */
	private final BigInteger integerPart;

	RoundedQuotient(double valueParam, BigInteger integerPartParam) {
		this.value = valueParam;
		this.integerPart = integerPartParam;
	}

	/**
	 * Returns the exact quotient, truncated toward zero.
	 *
	 * @return a {@link Long}, or a {@link BigInteger} when it does not fit
	 */
	Number integerPart() {
		return BigArithmetic.toLongIfFits(integerPart);
	}

	/** {@inheritDoc} */
	@Override
	public int intValue() {
		return (int) value;
	}

	/** {@inheritDoc} */
	@Override
	public long longValue() {
		return (long) value;
	}

	/** {@inheritDoc} */
	@Override
	public float floatValue() {
		return (float) value;
	}

	/** {@inheritDoc} */
	@Override
	public double doubleValue() {
		return value;
	}

	/** {@inheritDoc} */
	@Override
	public String toString() {
		return Double.toString(value);
	}
}
