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
import io.jawk.AwkProgram;
import io.jawk.ExitException;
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
import org.openjdk.jmh.infra.Blackhole;

/**
 * Microbenchmarks for the global variables of a reused {@link AVM} when the
 * scripts it runs change from one call to the next: expressions that
 * alternate, and expressions that read what a program left (issue #680).
 * <p>
 * These are the cases where a run cannot simply reuse the global layout of the
 * previous one. Each measured call evaluates two expressions, so the score is
 * the cost of a pair.
 * </p>
 * <p>
 * Only API that exists in Jawk 7.3.00 is used, so this class runs against that
 * release and later versions with the same source. The deprecation warnings
 * are suppressed because {@code executePersistingGlobals()} and
 * {@code clearPersistentGlobals()} may become deprecated aliases of
 * {@code execute()} and {@code clearGlobals()}.
 * </p>
 * <p>
 * Semantics differ by version, which the results must be read with: up to
 * 7.3.00 and on {@code main} before the change for issue #680, every
 * {@code eval(expression, input)} starts without any global, so
 * {@link #readProgramGlobals} measures expressions that see no value (an
 * empty {@code name}, an empty {@code temp}). Once a reused {@code AVM} keeps
 * its globals, the same benchmark measures expressions that read the values
 * the program left. {@link #alternateClearingGlobals} has the same semantics
 * in every version.
 * </p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 2, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 3, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(2)
@SuppressWarnings("deprecation")
public class AVMGlobalsBenchmark {

	/** A row of a table: name, used, total, unit. */
	private static final String RECORD = "cpu0 37 50 percent";

	/**
	 * An interpreter that evaluates two expressions with different variables,
	 * set by per-call overrides.
	 */
	@State(Scope.Thread)
	public static class Alternating {

		private AVM avm;
		private BenchmarkInputSource input;
		private AwkExpression scaled;
		private AwkExpression labelled;
		private Map<String, Object> scaledOverrides;
		private Map<String, Object> labelledOverrides;

		/**
		 * Compiles the expressions and creates the reused interpreter.
		 *
		 * @throws IOException if compilation fails
		 */
		@Setup(Level.Trial)
		public void setup() throws IOException {
			Awk awk = new Awk();
			this.scaled = awk.compileExpression("$2 * factor");
			this.labelled = awk.compileExpression("prefix $1");
			this.scaledOverrides = Collections.<String, Object>singletonMap("factor", Long.valueOf(1024));
			this.labelledOverrides = Collections.<String, Object>singletonMap("prefix", "host:");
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
	}

	/**
	 * An interpreter on which a program ran once, leaving a scalar, an array and
	 * {@link #extraGlobals} other globals, then evaluates two expressions that
	 * read the scalar and the array.
	 */
	@State(Scope.Thread)
	public static class PreparedGlobals {

		/**
		 * Number of globals the program assigns besides {@code name} and
		 * {@code temp}, to show whether the cost of an expression depends on how
		 * many globals the interpreter keeps.
		 */
		@Param({ "0", "200" })
		private int extraGlobals;

		private AVM avm;
		private BenchmarkInputSource input;
		private AwkExpression label;
		private AwkExpression doubled;

		/**
		 * Compiles the program and the expressions, and runs the program once.
		 *
		 * @throws IOException if compilation or execution fails
		 * @throws ExitException if the program exits with a non-zero code
		 */
		@Setup(Level.Trial)
		public void setup() throws IOException, ExitException {
			StringBuilder script = new StringBuilder("BEGIN {");
			for (int i = 0; i < this.extraGlobals; i++) {
				script.append(" g").append(i).append(" = ").append(i).append(';');
			}
			script.append(" }\n/^Name: / { name = $2 }\n/^T / { temp[$2] = $3 }\n");
			Awk awk = new Awk();
			AwkProgram prepare = awk.compile(script.toString());
			this.label = awk.compileExpression("name \" \" temp[$1]");
			this.doubled = awk.compileExpression("temp[$1] * 2");
			this.avm = awk.createAvm();
			this.avm.executePersistingGlobals(
					prepare,
					new BenchmarkInputSource("Name: srv", "T cpu0 40", "T disk0 31", "T fan0 25"));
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
	}

	/**
	 * Measures two expressions with different variables, alternating on one
	 * interpreter, with the globals cleared before each, as a host that wants
	 * every evaluation to start from no global does.
	 *
	 * @param state the reused interpreter and its expressions
	 * @param blackhole consumes the two results
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public void alternateClearingGlobals(Alternating state, Blackhole blackhole) throws IOException {
		state.avm.clearPersistentGlobals();
		blackhole.consume(state.avm.eval(state.scaled, state.input.rewind(), state.scaledOverrides));
		state.avm.clearPersistentGlobals();
		blackhole.consume(state.avm.eval(state.labelled, state.input.rewind(), state.labelledOverrides));
	}

	/**
	 * Measures two expressions with different variables, alternating on one
	 * interpreter, without clearing the globals in between.
	 *
	 * @param state the reused interpreter and its expressions
	 * @param blackhole consumes the two results
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public void alternateKeepingGlobals(Alternating state, Blackhole blackhole) throws IOException {
		blackhole.consume(state.avm.eval(state.scaled, state.input.rewind(), state.scaledOverrides));
		blackhole.consume(state.avm.eval(state.labelled, state.input.rewind(), state.labelledOverrides));
	}

	/**
	 * Measures two expressions that read a scalar and an array a program left
	 * ({@code name " " temp[$1]} and {@code temp[$1] * 2}), alternating on the
	 * interpreter that ran the program. See the class description for what
	 * they read depending on the version.
	 *
	 * @param state the interpreter that ran the program, and the expressions
	 * @param blackhole consumes the two results
	 * @throws IOException if evaluation fails
	 */
	@Benchmark
	public void readProgramGlobals(PreparedGlobals state, Blackhole blackhole) throws IOException {
		blackhole.consume(state.avm.eval(state.label, state.input.rewind()));
		blackhole.consume(state.avm.eval(state.doubled, state.input.rewind()));
	}
}
