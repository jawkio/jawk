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
import java.io.StringReader;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import io.jawk.util.ScriptSource;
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
import org.openjdk.jmh.annotations.Warmup;

/**
 * Microbenchmarks for the compilation of expressions
 * ({@link Awk#compileExpression(String, boolean)}) and scripts
 * ({@link Awk#compile(java.util.List, boolean)}): lexing, parsing, semantic
 * analysis, tuple generation and, when {@link #optimize} is {@code true}, the
 * tuple optimizer (constant folding and the peephole passes).
 * <p>
 * A host that compiles its expressions once and evaluates them many times
 * pays this once per expression; a host that compiles on the fly pays it on
 * every call. Each measured call compiles from the source text, with the same
 * reused {@link Awk} instance. The script benchmarks also create the
 * {@link StringReader} and {@link ScriptSource} the API reads from, a few
 * dozen bytes next to the compilation itself.
 * </p>
 * <p>
 * Compiling runs a large amount of code (lexer, parser, optimizer) that the
 * JIT takes longer to settle than the other benchmarks: the warmup and
 * measurement iterations are longer here, or the error margins of the script
 * benchmarks exceed their scores.
 * </p>
 * <p>
 * Only API that exists in Jawk 7.3.00 is used, so this class runs against that
 * release and later versions with the same source.
 * </p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(2)
@State(Scope.Thread)
public class AwkCompileBenchmark {

	/** A small arithmetic expression on fields, typical of a mapping. */
	private static final String SMALL_EXPRESSION = "$2 / $3 * 100";

	/** An expression mixing arithmetic, concatenation and a regular expression. */
	private static final String MIXED_EXPRESSION = "($1 + $2) \":\" ($3 ~ /^[a-z]+-[0-9]+$/) \":\" toupper($4) \" \" length($0)";

	/**
	 * An expression that constant folding reduces to one value (a string
	 * concatenated with a number is not folded: the conversion depends on
	 * CONVFMT at run time).
	 */
	private static final String CONSTANT_EXPRESSION = "(2 * 3 + 4) * 10 / 4 - 2 ^ 3";

	/** A one-line script. */
	private static final String SMALL_SCRIPT = "{ print $1, $2 + 1 }";

	/**
	 * A report script of a few dozen lines: functions, arrays, regular
	 * expressions, loops, built-in functions and printf.
	 */
	private static final String REPORT_SCRIPT = "function percent(used, total) {\n"
			+ "\treturn total > 0 ? used / total * 100 : 0\n" + "}\n" + "function trim(s) {\n"
			+ "\tgsub(/^[ \\t]+|[ \\t]+$/, \"\", s)\n" + "\treturn s\n" + "}\n" + "BEGIN {\n" + "\tFS = \";\"\n"
			+ "\tthreshold = 90\n" + "\tsplit(\"cpu memory disk network\", kinds, \" \")\n" + "}\n"
			+ "/^#/ || NF < 4 { next }\n" + "{\n" + "\tname = trim($1)\n" + "\tkind = tolower(trim($2))\n"
			+ "\tused = $3 + 0\n" + "\ttotal = $4 + 0\n" + "\tvalue = percent(used, total)\n" + "\tsum[kind] += value\n"
			+ "\tcount[kind]++\n" + "\tif (value > max[kind]) {\n" + "\t\tmax[kind] = value\n" + "\t\tmaxName[kind] = name\n"
			+ "\t}\n" + "\tif (value >= threshold) {\n"
			+ "\t\talerts[++alertCount] = sprintf(\"%s (%s): %.1f%%\", name, kind, value)\n" + "\t}\n"
			+ "\tif (name ~ /^[a-z]+[0-9]+$/ && substr(name, 1, 3) != \"tmp\") {\n" + "\t\tseen[name] = 1\n" + "\t}\n" + "}\n"
			+ "END {\n" + "\tfor (i = 1; i in kinds; i++) {\n" + "\t\tkind = kinds[i]\n"
			+ "\t\tif (count[kind] == 0) continue\n"
			+ "\t\tprintf \"%-10s avg %6.2f%% max %6.2f%% (%s)\\n\", kind, sum[kind] / count[kind], max[kind], maxName[kind]\n"
			+ "\t}\n" + "\tn = 0\n" + "\tfor (name in seen) n++\n" + "\tprint n \" distinct names\"\n"
			+ "\twhile (j < alertCount) print \"ALERT \" alerts[++j]\n" + "}\n";

	/** Whether the tuple optimizer runs after the generation of the tuples. */
	@Param({ "true", "false" })
	private boolean optimize;

	private Awk awk;

	/**
	 * Creates the reused compiler.
	 */
	@Setup(Level.Trial)
	public void setup() {
		this.awk = new Awk();
	}

	/**
	 * Measures the compilation of {@code $2 / $3 * 100}.
	 *
	 * @return the compiled expression
	 * @throws IOException if compilation fails
	 */
	@Benchmark
	public AwkExpression compileSmallExpression() throws IOException {
		return this.awk.compileExpression(SMALL_EXPRESSION, !this.optimize);
	}

	/**
	 * Measures the compilation of an expression with arithmetic, concatenation,
	 * a regular expression and function calls.
	 *
	 * @return the compiled expression
	 * @throws IOException if compilation fails
	 */
	@Benchmark
	public AwkExpression compileMixedExpression() throws IOException {
		return this.awk.compileExpression(MIXED_EXPRESSION, !this.optimize);
	}

	/**
	 * Measures the compilation of an expression that constant folding reduces
	 * to one value when {@link #optimize} is {@code true}.
	 *
	 * @return the compiled expression
	 * @throws IOException if compilation fails
	 */
	@Benchmark
	public AwkExpression compileConstantExpression() throws IOException {
		return this.awk.compileExpression(CONSTANT_EXPRESSION, !this.optimize);
	}

	/**
	 * Measures the compilation of a one-line script.
	 *
	 * @return the compiled program
	 * @throws IOException if compilation fails
	 */
	@Benchmark
	public AwkProgram compileSmallScript() throws IOException {
		return compileScript(SMALL_SCRIPT);
	}

	/**
	 * Measures the compilation of a report script of a few dozen lines.
	 *
	 * @return the compiled program
	 * @throws IOException if compilation fails
	 */
	@Benchmark
	public AwkProgram compileReportScript() throws IOException {
		return compileScript(REPORT_SCRIPT);
	}

	private AwkProgram compileScript(String script) throws IOException {
		return this.awk.compile(
				Collections
						.singletonList(new ScriptSource(ScriptSource.DESCRIPTION_COMMAND_LINE_SCRIPT, new StringReader(script))),
				!this.optimize);
	}
}
