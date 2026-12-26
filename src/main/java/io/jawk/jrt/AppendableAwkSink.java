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

import java.io.ByteArrayOutputStream;
import java.io.Flushable;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Text {@link AwkSink} backed by an {@link Appendable}.
 * <p>
 * All writes to the underlying {@link Appendable} are synchronized on a shared
 * lock so that concurrent access from the main AWK thread ({@code print}/
 * {@code printf}) and background {@link io.jawk.jrt.DataPump} threads
 * ({@link #getPrintStream()}) cannot corrupt the output.
 * </p>
 */
public final class AppendableAwkSink extends AwkSink {

	private final Appendable appendable;
	private final Object lock = new Object();
	private final PrintStream printStream;

	/**
	 * Creates a sink backed by an {@link Appendable}.
	 *
	 * @param appendableParam appendable that should receive AWK output
	 */
	public AppendableAwkSink(Appendable appendableParam) {
		this(appendableParam, Locale.US);
	}

	/**
	 * Creates a sink backed by an {@link Appendable}.
	 *
	 * @param appendableParam appendable that should receive AWK output
	 * @param locale locale used for numeric formatting
	 */
	public AppendableAwkSink(Appendable appendableParam, Locale locale) {
		super(locale);
		this.appendable = Objects.requireNonNull(appendableParam, "appendable");
		try {
			this.printStream = new PrintStream(
					new AppendableOutputStream(appendable, lock),
					false,
					StandardCharsets.UTF_8.name());
		} catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
	}

	@Override
	boolean printsDecimals() {
		return true;
	}

	@Override
	public void print(String ofs, String ors, String ofmt, Object... values) throws IOException {
		synchronized (lock) {
			for (int i = 0; i < values.length; i++) {
				appendable.append(formatPrintArgument(values[i], ofmt));
				if (i < values.length - 1) {
					appendable.append(ofs);
				}
			}
			appendable.append(ors);
		}
	}

	@Override
	public void printf(String ofs, String ors, String ofmt, String convfmt, String format, Object... values)
			throws IOException {
		synchronized (lock) {
			appendable.append(sprintf(convfmt, format, values));
		}
	}

	@Override
	public void flush() throws IOException {
		printStream.flush();
		if (appendable instanceof Flushable) {
			synchronized (lock) {
				((Flushable) appendable).flush();
			}
		}
	}

	@Override
	@SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "Callers need the live PrintStream used for process output pumping.")
	public PrintStream getPrintStream() {
		return printStream;
	}

	private static final class AppendableOutputStream extends OutputStream {

		private final Appendable appendable;
		private final Object lock;
		private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

		private AppendableOutputStream(Appendable appendableParam, Object lockParam) {
			this.appendable = appendableParam;
			this.lock = lockParam;
		}

		@Override
		public void write(int value) {
			synchronized (lock) {
				buffer.write(value);
			}
		}

		@Override
		public void write(byte[] bytes, int off, int len) {
			synchronized (lock) {
				buffer.write(bytes, off, len);
			}
		}

		@Override
		public void flush() throws IOException {
			synchronized (lock) {
				if (buffer.size() > 0) {
					appendable.append(buffer.toString(StandardCharsets.UTF_8.name()));
					buffer.reset();
				}
			}
		}

		@Override
		public void close() throws IOException {
			flush();
		}
	}
}
