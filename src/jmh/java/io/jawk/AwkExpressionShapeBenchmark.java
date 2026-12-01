package io.jawk;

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
import org.openjdk.jmh.annotations.Warmup;

/**
 * Microbenchmarks for {@link AwkExpression#isConstant()} and
 * {@link AwkExpression#getFieldIndex()} (issue #661), which a host calls to
 * skip the evaluation of a constant or a single field.
 * <p>
 * They tell whether a host can call these methods before each evaluation or
 * should keep their answer with the compiled expression. The evaluations they
 * let a host skip are measured by {@code AVMRecordEvalBenchmark.constantExpression}
 * and {@code AVMRecordEvalBenchmark.fieldOnly}.
 * </p>
 * <p>
 * These methods did not exist in Jawk 7.3.00: leave this class out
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
public class AwkExpressionShapeBenchmark {

	private AwkExpression constant;
	private AwkExpression field;
	private AwkExpression arithmetic;

	/**
	 * Compiles the expressions.
	 *
	 * @throws IOException if compilation fails
	 */
	@Setup(Level.Trial)
	public void setup() throws IOException {
		Awk awk = new Awk();
		this.constant = awk.compileExpression("\"enclosure\"");
		this.field = awk.compileExpression("$3");
		this.arithmetic = awk.compileExpression("$2 / $3 * 100");
	}

	/**
	 * Measures the classification of a constant ({@code "enclosure"}), and the
	 * read of its value, as a host that skips its evaluation does.
	 *
	 * @return the value of the constant
	 */
	@Benchmark
	public Object classifyConstant() {
		return this.constant.isConstant() ? this.constant.getConstantValue() : null;
	}

	/**
	 * Measures the classification of a single field ({@code $3}): not a
	 * constant, field index 3.
	 *
	 * @return the field index, or {@code -2} when the expression is constant
	 */
	@Benchmark
	public int classifyField() {
		return this.field.isConstant() ? -2 : this.field.getFieldIndex();
	}

	/**
	 * Measures the classification of an expression that must be evaluated
	 * ({@code $2 / $3 * 100}): neither a constant nor a single field.
	 *
	 * @return the field index, or {@code -2} when the expression is constant
	 */
	@Benchmark
	public int classifyArithmetic() {
		return this.arithmetic.isConstant() ? -2 : this.arithmetic.getFieldIndex();
	}
}
