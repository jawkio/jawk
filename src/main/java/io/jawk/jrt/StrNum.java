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

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * An input-derived scalar: text that may also act as a number, following
 * POSIX "numeric string" (strnum) semantics. Input fields, {@code getline}
 * results, {@code split()} pieces, and similar input-originated values are
 * represented as instances of this class so comparisons and gawk's
 * {@code typeof()} can distinguish them from plain string constants.
 * <p>
 * Instances are serializable so they can be retained in persistent memory.
 */
public final class StrNum implements Serializable {

	private static final long serialVersionUID = 1L;

	/** The text is a number, which was not converted yet. */
	private static final Object UNCONVERTED_NUMBER = new Object();

	/** The text is not a number. */
	private static final Object NOT_A_NUMBER = new Object();

	/** The text, as it prints. */
	private final String value;

	/** The decimal separator of the text. */
	private final char decimalSeparator;

	/** The number Java handed over, whose digits are the text, {@code null} for an input. */
	private final BigDecimal javaNumber;

	// What the text was found to be, null at first and after deserialization:
	// the Number, or one of the markers above. One field, so that a value shared
	// by two threads is either unknown or complete
	private transient Object number;

	StrNum(String value) {
		this(value, '.');
	}

	StrNum(String value, char decimalSeparator) {
		this.value = value == null ? "" : value;
		this.decimalSeparator = decimalSeparator;
		this.javaNumber = null;
	}

	/**
	 * Creates the numeric string of a decimal number handed over by Java: it
	 * prints with the digits Java gives it ({@code 12.50}) and computes as the
	 * decimal number it is.
	 *
	 * @param number number to represent
	 */
	StrNum(BigDecimal number) {
		this.value = number.toString();
		this.decimalSeparator = '.';
		this.javaNumber = number;
	}

	/**
	 * Returns whether this scalar is the text of a Java number, which reads
	 * with a period as its decimal separator whatever the locale of the run: it
	 * must not be converted again for another locale.
	 *
	 * @return {@code true} when created with {@link #StrNum(BigDecimal)}
	 */
	boolean isJavaNumber() {
		return javaNumber != null;
	}

	/**
	 * Returns whether this scalar's text parses as an AWK number, making it a
	 * strnum.
	 *
	 * @return {@code true} when the text is a valid AWK number
	 */
	public boolean isNumber() {
		Object known = number;
		if (known == null) {
			known = recognize();
			number = known;
		}
		return known != NOT_A_NUMBER;
	}

	private Object recognize() {
		if (javaNumber != null) {
			return javaNumber;
		}
		// One pass is enough for most numbers of an input
		Number small = JRT.parseSmallNumber(value, 0, value.length(), decimalSeparator);
		if (small != null) {
			return small;
		}
		return JRT.isParseableNumber(value, decimalSeparator) ? UNCONVERTED_NUMBER : NOT_A_NUMBER;
	}

	/**
	 * Returns this scalar's number: exact for an integer, whatever its size, and
	 * for a {@link BigDecimal} handed over by Java, a {@link Double} otherwise.
	 *
	 * @return the number, or {@code null} when {@link #isNumber()} is false
	 */
	Number numberValue() {
		Object known = number;
		return known instanceof Number ? (Number) known : convert();
	}

	private Number convert() {
		if (!isNumber()) {
			return null;
		}
		Object known = number;
		if (known == UNCONVERTED_NUMBER) {
			// Recognition ignores leading and trailing blanks, so parsing must
			// strip them: the two move together.
			String text = JRT.normalizeNumberForComparison(JRT.trimWhitespace(value), decimalSeparator);
			known = text.length() == value.length() && decimalSeparator == '.' ?
					// recognize() found that it is not a small number
					JRT.parseLargeNumber(text, 0, text.length()) :
					JRT.parseNumber(text, 0, text.length());
			number = known;
		}
		return (Number) known;
	}

	/**
	 * Returns this scalar's numeric value.
	 *
	 * @return the parsed numeric value, {@code 0} when {@link #isNumber()} is
	 *         false
	 */
	public double doubleValue() {
		Number known = numberValue();
		return known == null ? 0 : known.doubleValue();
	}

	/**
	 * Returns the Java value of this scalar: the {@link BigDecimal} that Java
	 * handed over, or the text of an input.
	 *
	 * @return a {@link BigDecimal} or a {@link String}
	 */
	public Object toJavaValue() {
		return javaNumber == null ? value : javaNumber;
	}

	@Override
	public String toString() {
		return value;
	}
}
