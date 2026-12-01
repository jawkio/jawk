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
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import io.jawk.Awk;
import io.jawk.AwkExpression;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * Microbenchmarks for the way an embedding host evaluates small expressions:
 * one {@link AVM} reused for every record, and a new record for each
 * evaluation, through {@link AVM#eval(AwkExpression, io.jawk.jrt.InputSource)}.
 * <p>
 * Unlike {@link AVMExpressionBenchmark}, which prepares the record once per
 * trial and measures the tuples of the expression alone, every measured call
 * here also pays for what a new record costs: resetting the runtime state, the
 * random seed (issue #677) and the global layout (issue #678).
 * </p>
 * <p>
 * Only API that exists in Jawk 7.3.00 is used, so this class can be run against
 * that release and against later versions with the same source.
 * </p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 2, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 3, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(2)
@State(Scope.Thread)
public class AVMRecordEvalBenchmark {

	/** A row of a table: name, used, total, unit. */
	private static final String RECORD = "cpu0 37 50 percent";

	private Awk awk;
	private AVM avm;
	private BenchmarkInputSource input;
	private AwkExpression constant;
	private AwkExpression fieldOnly;
	private AwkExpression fieldArithmetic;
	private AwkExpression variable;
	private AwkExpression unit;
	private AwkExpression name;
	private Map<String, Object> overrides;

	/**
	 * Compiles the expressions once and creates the reused interpreter.
	 *
	 * @throws IOException if compilation fails
	 */
	@Setup(Level.Trial)
	public void setup() throws IOException {
		this.awk = new Awk();
		this.constant = this.awk.compileExpression("\"enclosure\"");
		this.fieldOnly = this.awk.compileExpression("$2");
		this.fieldArithmetic = this.awk.compileExpression("$2 / $3 * 100");
		this.variable = this.awk.compileExpression("$2 * factor");
		this.unit = this.awk.compileExpression("$4 \"/s\"");
		this.name = this.awk.compileExpression("toupper($1)");
		this.overrides = Collections.<String, Object>singletonMap("factor", Long.valueOf(1024));
		this.avm = this.awk.createAvm();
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
	 * Measures a constant expression ({@code "enclosure"}) on a new record.
	 *
	 * @return expression result
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public Object constantExpression() throws IOException {
		return this.avm.eval(this.constant, this.input.rewind());
	}

	/**
	 * Measures a single field ({@code $2}) on a new record.
	 *
	 * @return expression result
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public Object fieldOnly() throws IOException {
		return this.avm.eval(this.fieldOnly, this.input.rewind());
	}

	/**
	 * Measures arithmetic on fields ({@code $2 / $3 * 100}) on a new record.
	 *
	 * @return expression result
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public Object fieldArithmetic() throws IOException {
		return this.avm.eval(this.fieldArithmetic, this.input.rewind());
	}

	/**
	 * Measures an expression that reads a user variable ({@code $2 * factor}),
	 * set by a per-call override, on a new record.
	 *
	 * @return expression result
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public Object variableOverride() throws IOException {
		return this.avm.eval(this.variable, this.input.rewind(), this.overrides);
	}

	/**
	 * Measures one {@link AVM#prepareForEval(io.jawk.jrt.InputSource)} followed
	 * by three {@link AVM#eval(AwkExpression)} on the same record, as a host
	 * that maps several values of one row does.
	 *
	 * @param blackhole consumes the three results
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public void prepareThenThreeEvals(Blackhole blackhole) throws IOException {
		this.avm.prepareForEval(this.input.rewind());
		blackhole.consume(this.avm.eval(this.fieldArithmetic));
		blackhole.consume(this.avm.eval(this.unit));
		blackhole.consume(this.avm.eval(this.name));
	}

	/**
	 * Measures {@link Awk#eval(AwkExpression, io.jawk.jrt.InputSource)}, which
	 * creates and closes an interpreter for each call, with the expression of
	 * {@link #fieldArithmetic()}.
	 *
	 * @return expression result
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public Object fieldArithmeticFreshAvm() throws IOException {
		return this.awk.eval(this.fieldArithmetic, this.input.rewind());
	}
}
