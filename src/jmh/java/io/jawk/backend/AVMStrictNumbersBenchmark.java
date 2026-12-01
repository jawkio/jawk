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
import io.jawk.jrt.AwkNumberFormatException;
import io.jawk.util.AwkSettings;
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
 * Microbenchmarks for strict numbers ({@link AwkSettings#setStrictNumbers}) on
 * one reused {@link AVM} and a new record for each evaluation: a value that is
 * a number, and a value that strict numbers refuse ({@code N/A}), which a host
 * evaluating external data meets as a normal outcome.
 * <p>
 * Whether the refusal fills stack traces (issue #679) shows in
 * {@link #refusedValue}, whose cost then grows with the depth of the caller's
 * stack: {@link CallerStack#depth} adds frames between the benchmark and the
 * evaluation.
 * </p>
 * <p>
 * Strict numbers did not exist in Jawk 7.3.00: leave this class out
 * ({@code -Djmh.excludes}) when running the benchmarks against that release
 * with {@code src/jmh/pom.xml}.
 * </p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 2, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 3, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(2)
@State(Scope.Thread)
public class AVMStrictNumbersBenchmark {

	private AVM avm;
	private BenchmarkInputSource numeric;
	private BenchmarkInputSource notANumber;
	private AwkExpression doubled;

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
	 * Compiles the expression and creates the reused interpreter, with strict
	 * numbers on.
	 *
	 * @throws IOException if compilation fails
	 */
	@Setup(Level.Trial)
	public void setup() throws IOException {
		AwkSettings settings = new AwkSettings();
		settings.setStrictNumbers(true);
		Awk awk = new Awk(settings);
		this.doubled = awk.compileExpression("$2 * 2");
		this.avm = awk.createAvm();
		this.numeric = new BenchmarkInputSource("cpu0 37 50 percent");
		this.notANumber = new BenchmarkInputSource("cpu0 N/A 50 percent");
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
	 * Measures {@code $2 * 2} with strict numbers on a record whose second field
	 * is a number.
	 *
	 * @return expression result
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public Object acceptedValue() throws IOException {
		return this.avm.eval(this.doubled, this.numeric.rewind());
	}

	/**
	 * Measures {@code $2 * 2} with strict numbers on a record whose second field
	 * is {@code N/A}, evaluated {@link CallerStack#depth} frames below the
	 * benchmark method, and the refusal caught by the host.
	 *
	 * @param stack the depth of the caller's stack
	 * @return the exception the evaluation threw
	 * @throws IOException if evaluation fails otherwise
	 * @throws RuntimeException if the evaluation fails for another reason than
	 *         the refusal by strict numbers
	 */
	@Benchmark
	public Object refusedValue(CallerStack stack) throws IOException {
		try {
			return evalAtDepth(stack.depth);
		} catch (RuntimeException e) {
			// only the refusal by strict numbers is the measured outcome: any
			// other failure must fail the benchmark, not be timed
			if (!AVMExtensionBenchmark.causedBy(e, AwkNumberFormatException.class)) {
				throw e;
			}
			return e;
		}
	}

	private Object evalAtDepth(int depth) throws IOException {
		if (depth > 0) {
			return evalAtDepth(depth - 1);
		}
		return this.avm.eval(this.doubled, this.notANumber.rewind());
	}
}
