package io.jawk.backend;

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

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import io.jawk.Awk;
import io.jawk.AwkExpression;
import io.jawk.ext.AbstractExtension;
import io.jawk.ext.annotations.JawkFunction;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Microbenchmarks for expressions that call an extension function, on one
 * reused {@link AVM} and a new record for each evaluation: a call that returns
 * a value, and a call that throws to mean "no value", the way a host's
 * extension refuses a cell such as {@code N/A}.
 * <p>
 * The exception an extension throws is wrapped with the line number by the
 * interpreter. Whether that wrapper fills a stack trace (issue #679) shows in
 * {@link #extensionThrows}, whose cost then grows with the depth of the
 * caller's stack: {@link CallerStack#depth} adds frames between the benchmark
 * and the evaluation.
 * </p>
 * <p>
 * Only API that exists in Jawk 7.3.00 is used, so this class runs against that
 * release and later versions with the same source.
 * </p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 2, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 3, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(2)
@State(Scope.Thread)
public class AVMExtensionBenchmark {

	/** A row of a table: name, used, total, unit. */
	private static final String RECORD = "cpu0 37 50 percent";

	private AVM avm;
	private BenchmarkInputSource input;
	private AwkExpression call;
	private AwkExpression throwing;

	/**
	 * Frames to add between the benchmark method and the evaluation, as a host
	 * thread that evaluates deep in its own code.
	 */
	@State(Scope.Thread)
	public static class CallerStack {

		/** Number of frames added below the evaluation. */
		@Param({ "0", "60" })
		private int depth;
	}

	/**
	 * An extension, as a host registers one: a function that computes a value,
	 * and a function that throws a stackless exception to mean "no value".
	 */
	public static class HostExtension extends AbstractExtension {

		/**
		 * Returns {@code used / total * 100}.
		 *
		 * @param used the numerator
		 * @param total the denominator
		 * @return the ratio, in percent
		 */
		@JawkFunction("bench_ratio")
		public Double ratio(Object used, Object total) {
			return Double.valueOf(Double.parseDouble(toAwkString(used)) / Double.parseDouble(toAwkString(total)) * 100);
		}

		/**
		 * Always refuses its argument.
		 *
		 * @param value the refused value
		 * @return never returns
		 */
		@JawkFunction("bench_novalue")
		public Object noValue(Object value) {
			throw new NoValueException();
		}
	}

	/**
	 * A stackless exception, as a host creates to mean "no value" without
	 * paying for a stack trace.
	 */
	static final class NoValueException extends RuntimeException {

		private static final long serialVersionUID = 1L;

		NoValueException() {
			super("no value", null, false, false);
		}
	}

	/**
	 * Compiles the expressions with the extension and creates the reused
	 * interpreter.
	 *
	 * @throws IOException if compilation fails
	 */
	@Setup(Level.Trial)
	public void setup() throws IOException {
		Awk awk = new Awk(new HostExtension());
		this.call = awk.compileExpression("bench_ratio($2, $3)");
		this.throwing = awk.compileExpression("bench_novalue($2)");
		this.avm = awk.createAvm();
		this.input = new BenchmarkInputSource(RECORD);
	}

	/**
	 * Closes the reused interpreter.
	 *
	 * @throws IOException if closing runtime resources fails
	 */
	@TearDown(Level.Trial)
	public void tearDown() throws IOException {
		this.avm.close();
	}

	/**
	 * Measures an expression that calls an extension function
	 * ({@code bench_ratio($2, $3)}) on a new record.
	 *
	 * @return expression result
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public Object extensionCall() throws IOException {
		return this.avm.eval(this.call, this.input.rewind());
	}

	/**
	 * Measures an expression whose extension function throws
	 * ({@code bench_novalue($2)}), evaluated {@link CallerStack#depth} frames
	 * below the benchmark method, and the exception caught by the host.
	 *
	 * @param stack the depth of the caller's stack
	 * @return the exception the evaluation threw
	 * @throws IOException if evaluation fails otherwise
	 * @throws RuntimeException if the evaluation fails for another reason than
	 *         the refusal of the extension
	 */
	@Benchmark
	public Object extensionThrows(CallerStack stack) throws IOException {
		try {
			return evalAtDepth(this.throwing, stack.depth);
		} catch (RuntimeException e) {
			// only the refusal of the extension is the measured outcome: any
			// other failure must fail the benchmark, not be timed
			if (!causedBy(e, NoValueException.class)) {
				throw e;
			}
			return e;
		}
	}

	/**
	 * Tells whether an exception, or one of its causes, is of the given type.
	 *
	 * @param exception the exception thrown by the evaluation
	 * @param type the expected type
	 * @return {@code true} when the exception or one of its causes has the type
	 */
	static boolean causedBy(Throwable exception, Class<? extends Throwable> type) {
		for (Throwable t = exception; t != null; t = t.getCause()) {
			if (type.isInstance(t)) {
				return true;
			}
			if (t.getCause() == t) {
				break;
			}
		}
		return false;
	}

	private Object evalAtDepth(AwkExpression expression, int depth) throws IOException {
		if (depth > 0) {
			return evalAtDepth(expression, depth - 1);
		}
		return this.avm.eval(expression, this.input.rewind());
	}
}
