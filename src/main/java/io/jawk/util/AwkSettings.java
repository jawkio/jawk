package io.jawk.util;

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

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import io.jawk.Awk;

/**
 * Reusable behavioral configuration for the Jawk engine.
 * <p>
 * Instances hold settings that control how the AWK interpreter behaves
 * (field separator, locale, sorted keys, initial variables, and default
 * record separator) but do <em>not</em> carry per-execution state such as
 * input sources, filename arguments, or output destinations. This
 * separation allows a single {@code AwkSettings} object to be shared
 * across many invocations of {@link io.jawk.Awk#eval},
 * {@link io.jawk.Awk#script}, or {@link io.jawk.Awk#createAvm()}.
 * </p>
 * <p>
 * Output is configured on the execution builder returned by
 * {@link io.jawk.Awk#script(String)} or {@link io.jawk.Awk#script(io.jawk.AwkProgram)}
 * and is therefore always per-execution.
 * </p>
 *
 * @author Danny Daglas
 */
public class AwkSettings {

	/**
	 * Shared immutable settings instance representing the default configuration.
	 */
	public static final AwkSettings DEFAULT_SETTINGS = new ImmutableAwkSettings();

	/**
	 * Contains variable assignments which are applied prior to
	 * executing the script (-v assignments).
	 * The values may be of type <code>Integer</code>,
	 * <code>Double</code>, <code>String</code>,
	 * {@link io.jawk.jrt.AssocArray} (for array variables),
	 * or any {@link java.util.Map} or {@link java.util.List}. Maps and lists,
	 * at any depth, are copied into new AWK arrays (list indexes become
	 * zero-based {@link java.lang.Long} keys, and nested strings become numeric
	 * strings): the caller's map or list is never modified, and the script's
	 * writes stay in the copy. Each run that uses one copies it, from what it
	 * holds at that time; a run that does not use it does not copy it.
	 */
	private final Map<String, Object> variables = new HashMap<String, Object>();

	/**
	 * Initial Field Separator (FS) value.
	 * <code>null</code> means the default FS value.
	 */
	private volatile String fieldSeparator = null;

	/**
	 * Whether to maintain array keys in sorted order;
	 * <code>false</code> by default.
	 */
	private volatile boolean useSortedArrayKeys = false;

	/**
	 * Whether to accept gawk-style arrays of arrays syntax such as {@code a[i][j]}
	 * and subarray operands in array-only positions such as {@code split(..., a[i])}.
	 * <code>true</code> by default.
	 */
	private volatile boolean posix;

	/**
	 * Whether a value that is not a number fails arithmetic instead of counting
	 * as zero or as its numeric prefix; <code>false</code> by default.
	 */
	private volatile boolean strictNumbers;

	/**
	 * Locale for the output of numbers and the case conversion of
	 * {@code tolower()} and {@code toupper()},
	 * <code>US-English</code> by default.
	 */
	private volatile Locale locale = Locale.US;

	/**
	 * Default value for RS, when not set specifically by the AWK script.
	 * Defaults to {@link Awk#DEFAULT_RS} per POSIX. Platform-specific
	 * end-of-line handling is the responsibility of the input source.
	 */
	private volatile String defaultRS = Awk.DEFAULT_RS;

	/**
	 * Monotonically increasing counter incremented whenever the settings change.
	 * It allows callers that cache derived runtime state to detect when a new
	 * snapshot must be built.
	 */
	private final AtomicLong modificationCount = new AtomicLong();

	/**
	 * Creates a settings instance holding Jawk's default configuration, each
	 * field starting at the default documented on its getter.
	 * <p>
	 * Use the setters to depart from it, or the shared {@link #DEFAULT_SETTINGS}
	 * instance when the defaults are enough.
	 * </p>
	 */
	public AwkSettings() {
		// Every field is initialized with its documented default.
	}

	/**
	 * <p>
	 * toDescriptionString.
	 * </p>
	 *
	 * @return a human readable representation of the parameters values.
	 */
	public String toDescriptionString() {
		StringBuilder desc = new StringBuilder();

		final char newLine = '\n';

		desc.append("variables = ").append(getVariables()).append(newLine);
		desc.append("fieldSeparator = ").append(getFieldSeparator()).append(newLine);
		desc.append("useSortedArrayKeys = ").append(isUseSortedArrayKeys()).append(newLine);
		desc.append("posix = ").append(isPosix()).append(newLine);
		desc.append("strictNumbers = ").append(isStrictNumbers()).append(newLine);
		return desc.toString();
	}

	/**
	 * Provides a description of extensions that are enabled/disabled.
	 * The default compiler implementation uses this method
	 * to describe extensions which are compiled into the script.
	 * The description is then provided to the user within the usage.
	 *
	 * @return A description of the extensions which are enabled/disabled.
	 */
	public String toExtensionDescription() {
		StringBuilder extensions = new StringBuilder();

		if (isUseSortedArrayKeys()) {
			extensions.append(", associative array keys are sorted");
		}
		if (!isPosix()) {
			extensions.append(", arrays of arrays");
		}
		if (extensions.length() > 0) {
			return "{extensions: " + extensions.substring(2) + "}";
		} else {
			return "{no compiled extensions utilized}";
		}
	}

	@SuppressWarnings("unused")
	private void addInitialVariable(String keyValue) {
		int equalsIdx = keyValue.indexOf('=');
		String name = keyValue.substring(0, equalsIdx);
		String valueString = keyValue.substring(equalsIdx + 1);
		// note: can overwrite previously defined variables
		putVariable(name, valueString);
	}

	/**
	 * Contains variable assignments which are applied prior to
	 * executing the script (-v assignments).
	 * The values may be of type <code>Integer</code>,
	 * <code>Double</code>, <code>String</code>,
	 * {@link io.jawk.jrt.AssocArray} (for array variables),
	 * or any {@link java.util.Map} or {@link java.util.List}. Maps and lists,
	 * at any depth, are copied into new AWK arrays (list indexes become
	 * zero-based {@link java.lang.Long} keys, and nested strings become numeric
	 * strings): the caller's map or list is never modified, and the script's
	 * writes stay in the copy. Each run that uses one copies it, from what it
	 * holds at that time; a run that does not use it does not copy it.
	 *
	 * @return the variables
	 */
	public Map<String, Object> getVariables() {
		synchronized (variables) {
			return new HashMap<String, Object>(variables);
		}
	}

	/**
	 * Returns the number of explicit mutations applied to this settings
	 * instance.
	 * <p>
	 * The value is intended for cache invalidation only; it has no behavioral
	 * meaning other than changing whenever one of the configuration mutators is
	 * called.
	 * </p>
	 *
	 * @return the current modification counter
	 */
	public long getModificationCount() {
		return modificationCount.get();
	}

	/**
	 * Contains variable assignments which are applied prior to
	 * executing the script (-v assignments).
	 * The values may be of type <code>Integer</code>,
	 * <code>Double</code>, <code>String</code>,
	 * {@link io.jawk.jrt.AssocArray} (for array variables),
	 * or any {@link java.util.Map} or {@link java.util.List}. Maps and lists,
	 * at any depth, are copied into new AWK arrays (list indexes become
	 * zero-based {@link java.lang.Long} keys, and nested strings become numeric
	 * strings): the caller's map or list is never modified, and the script's
	 * writes stay in the copy. Each run that uses one copies it, from what it
	 * holds at that time; a run that does not use it does not copy it.
	 *
	 * @param variables the variables to set
	 */
	public void setVariables(Map<String, Object> variables) {
		synchronized (this.variables) {
			this.variables.clear();
			this.variables.putAll(variables);
		}
		markModified();
	}

	/**
	 * Put or replace a variable entry.
	 *
	 * @param name Variable name
	 * @param value Variable value
	 */
	public void putVariable(String name, Object value) {
		synchronized (variables) {
			variables.put(name, value);
		}
		markModified();
	}

	/**
	 * Initial Field Separator (FS) value.
	 * <code>null</code> means the default FS value.
	 *
	 * @return the fieldSeparator
	 */
	public String getFieldSeparator() {
		return fieldSeparator;
	}

	/**
	 * Initial Field Separator (FS) value.
	 * <code>null</code> means the default FS value.
	 *
	 * @param fieldSeparator the fieldSeparator to set
	 */
	public void setFieldSeparator(String fieldSeparator) {
		this.fieldSeparator = fieldSeparator;
		markModified();
	}

	/**
	 * Whether to maintain array keys in sorted order;
	 * <code>false</code> by default.
	 *
	 * @return the useSortedArrayKeys
	 */
	public boolean isUseSortedArrayKeys() {
		return useSortedArrayKeys;
	}

	/**
	 * Whether to maintain array keys in sorted order;
	 * <code>false</code> by default.
	 *
	 * @param useSortedArrayKeys the useSortedArrayKeys to set
	 */
	public void setUseSortedArrayKeys(boolean useSortedArrayKeys) {
		this.useSortedArrayKeys = useSortedArrayKeys;
		markModified();
	}

	/**
	 * Whether POSIX compile-time behavior is enforced, rejecting gawk syntax
	 * such as arrays of arrays ({@code a[i][j]}, subarray operands like
	 * {@code split(..., a[i])}) and typed regexp literals ({@code @/re/}),
	 * and treating the gawk-specific {@code BEGINFILE} / {@code ENDFILE}
	 * patterns as ordinary identifiers. At run time, the backslashes in
	 * {@code sub()} / {@code gsub()} replacement text then follow the POSIX
	 * rules instead of gawk's.
	 *
	 * @return {@code true} when POSIX compile-time behavior is enforced
	 */
	public boolean isPosix() {
		return posix;
	}

	/**
	 * Enables or disables POSIX compile-time behavior. When enabled, gawk
	 * syntax such as arrays of arrays ({@code a[i][j]}, subarray operands like
	 * {@code split(..., a[i])} or {@code for (k in a[i])}) and typed regexp
	 * literals ({@code @/re/}) is rejected, and the gawk-specific
	 * {@code BEGINFILE} / {@code ENDFILE} patterns are not special.
	 *
	 * @param posix {@code true} to enforce POSIX compile-time behavior
	 */
	public void setPosix(boolean posix) {
		this.posix = posix;
		markModified();
	}

	/**
	 * Returns whether arithmetic refuses a value that is not a number.
	 *
	 * @return {@code true} when strict numbers are enabled
	 * @see #setStrictNumbers(boolean)
	 */
	public boolean isStrictNumbers() {
		return strictNumbers;
	}

	/**
	 * Enables or disables strict numbers. When enabled, the arithmetic
	 * operators ({@code + - * / % ^}, unary {@code -} and {@code +}, the
	 * compound assignments, {@code ++} and {@code --}) and the numeric
	 * functions ({@code int}, {@code sqrt}, {@code exp}, {@code log},
	 * {@code sin}, {@code cos}, {@code atan2}, {@code srand}) throw an
	 * {@link io.jawk.jrt.AwkNumberFormatException} for an operand that is not a
	 * number: a text that is not entirely a number once its blanks are trimmed
	 * ({@code ""}, {@code "N/A"}, {@code "12 W"}), a field beyond {@code NF},
	 * or a variable or array element that was never assigned. The target of
	 * {@code ++}, {@code --} and of a compound assignment still starts from
	 * zero when it was never assigned, so {@code n++} and {@code sum += $1}
	 * keep working. Comparisons, concatenation, boolean tests, string
	 * functions, {@code printf} and {@code strtonum()} are not affected.
	 * <p>
	 * An AVM reads this setting when it is created.
	 * {@link io.jawk.backend.AVM#setStrictNumbers(boolean)} changes it for the
	 * next executions and evaluations of that AVM.
	 * </p>
	 *
	 * @param strictNumbers {@code true} to refuse arithmetic on a value that
	 *        is not a number
	 */
	public void setStrictNumbers(boolean strictNumbers) {
		this.strictNumbers = strictNumbers;
		markModified();
	}

	/**
	 * <p>
	 * Getter for the field <code>locale</code>.
	 * </p>
	 *
	 * @return the Locale that will be used for outputting numbers and for
	 *         {@code tolower()} and {@code toupper()}
	 */
	public Locale getLocale() {
		return locale;
	}

	/**
	 * Sets the Locale for outputting numbers and for the case conversion of
	 * {@code tolower()} and {@code toupper()}.
	 *
	 * @param pLocale The locale to be used (e.g.: <code>Locale.US</code>)
	 */
	public void setLocale(Locale pLocale) {
		locale = pLocale == null ? Locale.US : pLocale;
		markModified();
	}

	/**
	 * <p>
	 * Getter for the field <code>defaultRS</code>.
	 * </p>
	 *
	 * @return the default RS, when not set by the AWK script
	 */
	public String getDefaultRS() {
		return defaultRS;
	}

	/**
	 * Sets the default RS, when not set by the AWK script
	 *
	 * @param rs The regular expression that separates records
	 */
	public void setDefaultRS(String rs) {
		defaultRS = Objects.requireNonNull(rs, "defaultRS");
		markModified();
	}

	/**
	 * Records that this settings instance has been mutated, so that callers
	 * caching derived runtime state can detect it through
	 * {@link #getModificationCount()}.
	 * <p>
	 * Every mutator of this class calls it; subclasses adding their own
	 * configuration must do the same.
	 * </p>
	 */
	protected final void markModified() {
		modificationCount.incrementAndGet();
	}

	private static final class ImmutableAwkSettings extends AwkSettings {

		private ImmutableAwkSettings() {
			super();
		}

		@Override
		public void setVariables(Map<String, Object> variables) {
			throw unsupported();
		}

		@Override
		public void putVariable(String name, Object value) {
			throw unsupported();
		}

		@Override
		public void setFieldSeparator(String fieldSeparator) {
			throw unsupported();
		}

		@Override
		public void setUseSortedArrayKeys(boolean useSortedArrayKeys) {
			throw unsupported();
		}

		@Override
		public void setPosix(boolean posix) {
			throw unsupported();
		}

		@Override
		public void setStrictNumbers(boolean strictNumbers) {
			throw unsupported();
		}

		@Override
		public void setLocale(Locale pLocale) {
			throw unsupported();
		}

		@Override
		public void setDefaultRS(String rs) {
			throw unsupported();
		}

		private UnsupportedOperationException unsupported() {
			return new UnsupportedOperationException("DEFAULT_SETTINGS is immutable");
		}
	}
}
