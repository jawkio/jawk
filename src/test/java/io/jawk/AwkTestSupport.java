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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import io.jawk.backend.AVM;
import io.jawk.ext.JawkExtension;
import io.jawk.jrt.AwkSink;
import io.jawk.jrt.InputSource;
import io.jawk.jrt.StreamInputSource;

/**
 * Reusable helpers for building and executing Jawk tests. This consolidates the
 * logic that was historically duplicated across different test suites, so that
 * all tests share the same approach for managing temporary files, providing
 * input, and capturing the results of either {@link Awk} or {@link Cli}
 * executions. The class exposes fluent builders ({@link #awkTest(String)} and
 * {@link #cliTest(String)}) that let tests describe their scripts, inputs, and
 * expectations declaratively before executing or asserting the results.
 */
public final class AwkTestSupport {

	private static final boolean IS_POSIX = !System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

	/**
	 * The platform a test case needs in order to be meaningful. Most behavior is
	 * identical everywhere and needs {@link #ANY}; the other two values are for
	 * the cases where the platform is the subject of the test, such as the name
	 * its null device answers to.
	 */
	private enum PlatformRequirement {
		/** The test runs everywhere. */
		ANY,
		/** The test needs a POSIX-like platform and is skipped on Windows. */
		POSIX,
		/** The test needs Windows and is skipped on POSIX-like platforms. */
		WINDOWS
	}

	private static final Path SHARED_TEMP_DIR;

	static {
		try {
			SHARED_TEMP_DIR = Files.createTempDirectory("jawk-shared");
			SHARED_TEMP_DIR.toFile().deleteOnExit();
		} catch (IOException ex) {
			throw new ExceptionInInitializerError(ex);
		}
	}

	private AwkTestSupport() {}

	/**
	 * Creates a builder for a unit test that exercises the {@link Awk} API directly.
	 * The returned builder can be configured with scripts, inputs, operands, and
	 * expectations before executing the test.
	 *
	 * @param description human readable description used in assertion messages
	 * @return a builder configured with the provided description
	 */
	public static AwkTestBuilder awkTest(String description) {
		return new AwkTestBuilder(description);
	}

	/**
	 * Creates a builder for a unit test that exercises the {@link Cli} entry
	 * point. The builder records all inputs and expectations before invoking the
	 * CLI.
	 *
	 * @param description human readable description used in assertion messages
	 * @return a builder configured with the provided description
	 */
	public static CliTestBuilder cliTest(String description) {
		return new CliTestBuilder(description);
	}

	/**
	 * Describes a plain execution of an AWK program, as one of the runs of
	 * {@link AwkTestBuilder#runsOnSharedRuntime(SharedRuntimeRun...)}. Its
	 * output is appended to the output of the test.
	 *
	 * @param script AWK program to execute
	 * @param stdin standard-input text of the execution
	 * @return the run
	 */
	public static SharedRuntimeRun executeRun(String script, String stdin) {
		return new SharedRuntimeRun(SharedRuntimeRun.Kind.EXECUTE, script, stdin);
	}

	/**
	 * Describes an execution of an AWK program that keeps the globals of the
	 * shared runtime, as one of the runs of
	 * {@link AwkTestBuilder#runsOnSharedRuntime(SharedRuntimeRun...)}. Its
	 * output is appended to the output of the test.
	 *
	 * @param script AWK program to execute
	 * @param stdin standard-input text of the execution
	 * @return the run
	 */
	public static SharedRuntimeRun persistentRun(String script, String stdin) {
		return new SharedRuntimeRun(SharedRuntimeRun.Kind.PERSISTENT, script, stdin);
	}

	/**
	 * Describes the evaluation of an AWK expression against one record, from a
	 * fresh eval state, as one of the runs of
	 * {@link AwkTestBuilder#runsOnSharedRuntime(SharedRuntimeRun...)}. The value
	 * of the expression is appended to the output of the test, as one line.
	 *
	 * @param expression AWK expression to evaluate
	 * @param record record exposed as {@code $0}
	 * @return the run
	 */
	public static SharedRuntimeRun evalRun(String expression, String record) {
		return new SharedRuntimeRun(SharedRuntimeRun.Kind.EVAL, expression, record);
	}

	/**
	 * Describes the evaluation of an AWK expression against the state the
	 * previous run left in the shared runtime (same record, same globals), as
	 * one of the runs of
	 * {@link AwkTestBuilder#runsOnSharedRuntime(SharedRuntimeRun...)}. The value
	 * of the expression is appended to the output of the test, as one line.
	 *
	 * @param expression AWK expression to evaluate
	 * @return the run
	 */
	public static SharedRuntimeRun evalAgainRun(String expression) {
		return new SharedRuntimeRun(SharedRuntimeRun.Kind.EVAL_AGAIN, expression, null);
	}

	/**
	 * One run of a sequence executed on a single reused runtime. Instances are
	 * created with {@link #executeRun(String, String)},
	 * {@link #persistentRun(String, String)}, {@link #evalRun(String, String)}
	 * and {@link #evalAgainRun(String)}.
	 */
	public static final class SharedRuntimeRun {

		private enum Kind {
			EXECUTE,
			PERSISTENT,
			EVAL,
			EVAL_AGAIN
		}

		private final Kind kind;
		private final String source;
		private final String input;

		private SharedRuntimeRun(Kind kind, String source, String input) {
			this.kind = kind;
			this.source = source;
			this.input = input;
		}
	}

	/**
	 * Returns the shared temporary directory that builders use when a test opts
	 * into creating temporary files. Tests can reference this value directly when
	 * they need deterministic paths outside the per-test sandbox.
	 *
	 * @return the lazily created shared temporary directory
	 */
	public static Path sharedTempDirectory() {
		return SHARED_TEMP_DIR;
	}

	/**
	 * Runs a script through the CLI in a freshly spawned JVM whose standard
	 * input is redirected from a file holding the given content, asserts that
	 * the run succeeds, and returns its standard output with platform line
	 * separators normalized to {@code \n}.
	 * <p>
	 * The in-process builders cannot observe behavior that only exists across a
	 * real process boundary, such as the file-descriptor inheritance of spawned
	 * children; this helper exists for exactly those tests. The script travels
	 * through a file because Windows mangles embedded double quotes in inline
	 * command-line arguments, and the child's standard output and error are
	 * redirected to files so no pipe can fill up and stall either side: the
	 * timeout is enforced by {@code waitFor} alone, and an expired child is
	 * killed.
	 *
	 * @param description human readable description used in assertion messages
	 * @param script the AWK program to run
	 * @param stdinContent the bytes offered to the JVM as its standard input
	 * @return the standard output of the run, with {@code \r\n} normalized to
	 *         {@code \n}
	 * @throws Exception when the JVM cannot be spawned or its output read
	 */
	public static String runCliInFreshJvm(String description, String script, String stdinContent) throws Exception {
		Path directory = Files.createTempDirectory(SHARED_TEMP_DIR, "cli-jvm");
		Path stdinFile = directory.resolve("stdin.txt");
		Files.write(stdinFile, stdinContent.getBytes(StandardCharsets.UTF_8));
		Path scriptFile = directory.resolve("script.awk");
		Files.write(scriptFile, script.getBytes(StandardCharsets.UTF_8));
		Path stdoutFile = directory.resolve("stdout.txt");
		Path stderrFile = directory.resolve("stderr.txt");

		String javaBinary = new File(new File(System.getProperty("java.home"), "bin"), "java").getAbsolutePath();
		File classes = new File(Cli.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		ProcessBuilder pb = new ProcessBuilder(
				javaBinary,
				"-cp",
				classes.getAbsolutePath(),
				Cli.class.getName(),
				"-f",
				scriptFile.toAbsolutePath().toString());
		pb.redirectInput(stdinFile.toFile());
		pb.redirectOutput(stdoutFile.toFile());
		pb.redirectError(stderrFile.toFile());

		Process process = pb.start();
		boolean finished = process.waitFor(30, TimeUnit.SECONDS);
		if (!finished) {
			process.destroyForcibly();
			process.waitFor();
		}
		String stderr = new String(Files.readAllBytes(stderrFile), StandardCharsets.UTF_8);
		assertEquals(description + ": CLI JVM timed out; stderr: " + stderr, Boolean.TRUE, Boolean.valueOf(finished));
		assertEquals(description + ": CLI JVM failed; stderr: " + stderr, 0, process.exitValue());
		String stdout = new String(Files.readAllBytes(stdoutFile), StandardCharsets.UTF_8);
		return stdout.replace("\r\n", "\n");
	}

	/**
	 * Represents a fully configured test case produced by one of the builders.
	 * Implementations know how to prepare the execution environment, run the
	 * script, and assert expectations.
	 */
	public interface ConfiguredTest {
		/**
		 * Provides a human readable description that is included in assertion
		 * messages.
		 *
		 * @return the description defined by the builder
		 */
		String description();

		/**
		 * Skips the test when the current environment cannot satisfy the test
		 * prerequisites (for instance POSIX specific behaviour).
		 */
		void assumeSupported();

		/**
		 * Executes the configured test case and returns the captured result
		 * without asserting it.
		 *
		 * @return the captured output, exit code, and expected values
		 * @throws Exception when executing the test fails unexpectedly
		 */
		TestResult run() throws Exception;

		/**
		 * Executes the configured test case and immediately asserts that the
		 * observed result matches the configured expectations.
		 *
		 * @throws Exception when executing the test fails unexpectedly
		 */
		default void runAndAssert() throws Exception {
			assumeSupported();
			run().assertExpected();
		}
	}

	/**
	 * Captures the outcome of executing a configured test including the raw
	 * output, exit code, and any expectations configured on the builder. Instances
	 * can assert the recorded values against expectations.
	 */
	public static final class TestResult {
		private final String description;
		private final String output;
		private final String errorOutput;
		private final int exitCode;
		private final String expectedOutput;
		private final List<String> expectedLines;
		private final Integer expectedExitCode;
		private final Class<? extends Throwable> expectedException;
		private final Throwable thrownException;

		TestResult(String description, String output, String errorOutput, int exitCode, String expectedOutput,
				List<String> expectedLines, Integer expectedExitCode, Class<? extends Throwable> expectedException,
				Throwable thrownException) {
			this.description = description;
			this.output = output;
			this.errorOutput = errorOutput;
			this.exitCode = exitCode;
			this.expectedOutput = expectedOutput;
			this.expectedLines = expectedLines != null ? Collections.unmodifiableList(new ArrayList<>(expectedLines)) : null;
			this.expectedExitCode = expectedExitCode;
			this.expectedException = expectedException;
			this.thrownException = thrownException;
		}

		/**
		 * Returns the description that was supplied when the test was defined.
		 *
		 * @return the human readable description
		 */
		public String description() {
			return description;
		}

		/**
		 * Returns the captured stdout of the test execution.
		 *
		 * @return the captured output as a UTF-8 string
		 */
		public String output() {
			return output;
		}

		/**
		 * Returns the captured stderr of the test execution.
		 *
		 * @return the captured error output as a UTF-8 string
		 */
		public String errorOutput() {
			return errorOutput;
		}

		/**
		 * Returns the exit code reported by the execution.
		 *
		 * @return the exit code observed at runtime
		 */
		public int exitCode() {
			return exitCode;
		}

		/**
		 * Returns the captured output split into individual lines. Trailing
		 * newline characters are ignored and Windows style line endings are
		 * normalised.
		 *
		 * @return the output split into lines, or an empty array when no output
		 *         was produced
		 */
		public String[] lines() {
			List<String> split = readOutputLines(output);
			return split.toArray(new String[0]);
		}

		/**
		 * Verifies that the captured output, exit code, or thrown exception match
		 * the expectations defined in the builder.
		 */
		public void assertExpected() {
			if (expectedException != null) {
				if (thrownException == null) {
					throw new AssertionError(
							"Expected exception " + expectedException.getName() + " for " + description
									+ " but execution completed successfully");
				}
				if (!expectedException.isInstance(thrownException)) {
					throw new AssertionError(
							"Expected exception " + expectedException.getName() + " for " + description + " but got "
									+ thrownException.getClass().getName());
				}
				return;
			}
			if (expectedLines != null) {
				List<String> actualLines = readOutputLines(output);
				assertArrayEquals(
						"Unexpected output for " + description,
						expectedLines.toArray(new String[0]),
						actualLines.toArray(new String[0]));
			} else if (expectedOutput != null) {
				assertEquals("Unexpected output for " + description, expectedOutput, output);
			}
			if (expectedExitCode != null) {
				assertEquals("Unexpected exit code for " + description, expectedExitCode.intValue(), exitCode);
			} else {
				assertEquals("Unexpected exit code for " + description, 0, exitCode);
			}
		}

		private static List<String> readOutputLines(String output) {
			if (output.isEmpty()) {
				return Collections.emptyList();
			}
			List<String> lines = new ArrayList<>();
			try (BufferedReader reader = new BufferedReader(new StringReader(output))) {
				String line;
				while ((line = reader.readLine()) != null) {
					lines.add(line);
				}
			} catch (IOException ex) {
				throw new UncheckedIOException("Failed to split captured output", ex);
			}
			return Collections.unmodifiableList(lines);
		}

		public String expectedOutput() {
			return expectedOutput;
		}

		/**
		 * Returns the expected exit code configured on the builder.
		 *
		 * @return the expected exit code or {@code null} when the default of zero
		 *         should be asserted
		 */
		public Integer expectedExitCode() {
			return expectedExitCode;
		}

		/**
		 * Returns the exception that was thrown while executing the test.
		 *
		 * @return the thrown exception or {@code null} when execution completed
		 *         normally
		 */
		public Throwable thrownException() {
			return thrownException;
		}

		/**
		 * Returns the exception type that was expected during execution.
		 *
		 * @return the expected exception type or {@code null} when no exception
		 *         was expected
		 */
		public Class<? extends Throwable> expectedException() {
			return expectedException;
		}
	}

	/**
	 * Fluent builder for tests that execute {@link Awk} directly. The builder
	 * exposes helpers to preassign variables, provide extensions, and otherwise
	 * mirror the runtime configuration used when embedding Jawk.
	 */
	public static final class AwkTestBuilder extends BaseTestBuilder<AwkTestBuilder> {
		private final Map<String, Object> preAssignments = new LinkedHashMap<>();
		private Awk customAwk;
		private final List<JawkExtension> extensions = new ArrayList<>();
		private InputSource inputSource;
		private Reader scriptReader;
		private Path scriptPath;
		private final List<String> sharedRuntimeInputs = new ArrayList<>();
		private final List<SharedRuntimeRun> sharedRuntimeRuns = new ArrayList<>();
		private Function<Appendable, AwkSink> sinkFactory;

		private AwkTestBuilder(String description) {
			super(description);
		}

		/**
		 * Sets the AWK script to execute using a raw {@link String}. Any
		 * placeholder tokens in the script are resolved before execution.
		 *
		 * @param script the script contents
		 * @return this builder for method chaining
		 */
		@Override
		public AwkTestBuilder script(String script) {
			scriptReader = null;
			scriptPath = null;
			return super.script(script);
		}

		/**
		 * Sets the AWK script to execute using a {@link Reader}. The reader is
		 * consumed directly by the compiler when the test runs.
		 *
		 * @param reader the script reader
		 * @return this builder for method chaining
		 * @throws IllegalArgumentException when {@code reader} is {@code null}
		 */
		public AwkTestBuilder script(Reader reader) {
			if (reader == null) {
				throw new IllegalArgumentException("reader must not be null");
			}
			script = null;
			scriptReader = reader;
			scriptPath = null;
			return this;
		}

		/**
		 * Sets the AWK script to execute using a UTF-8 input stream. The stream is
		 * wrapped in a reader and consumed directly by the compiler when the test
		 * runs.
		 *
		 * @param scriptStream the stream supplying the script contents
		 * @return this builder for method chaining
		 * @throws IllegalArgumentException when {@code scriptStream} is
		 *         {@code null}
		 */
		public AwkTestBuilder script(InputStream scriptStream) {
			if (scriptStream == null) {
				throw new IllegalArgumentException("scriptStream must not be null");
			}
			return script(new InputStreamReader(scriptStream, StandardCharsets.UTF_8));
		}

		/**
		 * Sets the AWK script to execute from a UTF-8 file.
		 *
		 * @param path path to the script file
		 * @return this builder for method chaining
		 * @throws IllegalArgumentException when {@code path} is {@code null}
		 */
		public AwkTestBuilder script(Path path) {
			if (path == null) {
				throw new IllegalArgumentException("path must not be null");
			}
			script = null;
			scriptReader = null;
			scriptPath = path;
			return this;
		}

		/**
		 * Registers a value to pre-assign to a variable before the script is
		 * executed.
		 *
		 * @param name the variable name
		 * @param value the value to expose to the script
		 * @return this builder for method chaining
		 */
		public AwkTestBuilder preassign(String name, Object value) {
			preAssignments.put(name, value);
			return this;
		}

		/**
		 * Supplies an {@link Awk} instance to use when invoking the script.
		 *
		 * @param awkEngine the engine to execute the script with
		 * @return this builder for method chaining
		 * @throws IllegalArgumentException when {@code awkEngine} is {@code null}
		 */
		public AwkTestBuilder withAwk(Awk awkEngine) {
			if (awkEngine == null) {
				throw new IllegalArgumentException("Awk instance must not be null");
			}
			this.customAwk = awkEngine;
			return this;
		}

		/**
		 * Adds extensions that will be loaded when creating the {@link Awk}
		 * instance used by this test.
		 *
		 * @param extensionsParam the extensions to enable, ignored when
		 *        {@code null}
		 * @return this builder for method chaining
		 */
		public AwkTestBuilder withExtensions(JawkExtension... extensionsParam) {
			if (extensionsParam != null) {
				extensions.addAll(Arrays.asList(extensionsParam));
			}
			return this;
		}

		/**
		 * Adds extensions that will be loaded when creating the {@link Awk}
		 * instance used by this test.
		 *
		 * @param extensionsParam the extensions to enable, ignored when
		 *        {@code null}
		 * @return this builder for method chaining
		 */
		public AwkTestBuilder withExtensions(Collection<? extends JawkExtension> extensionsParam) {
			if (extensionsParam != null) {
				extensions.addAll(extensionsParam);
			}
			return this;
		}

		/**
		 * Configures a structured input source consumed by the runtime instead of
		 * stdin.
		 *
		 * @param inputSourceParam input source to consume
		 * @return this builder for method chaining
		 * @throws IllegalArgumentException when {@code inputSourceParam} is
		 *         {@code null}
		 */
		public AwkTestBuilder withInputSource(InputSource inputSourceParam) {
			if (inputSourceParam == null) {
				throw new IllegalArgumentException("InputSource must not be null");
			}
			this.inputSource = inputSourceParam;
			return this;
		}

		/**
		 * Sends the script's output to a custom {@link AwkSink} instead of the
		 * default text sink. The factory receives the buffer the test result reads,
		 * so the sink writes there whatever the test expects.
		 *
		 * @param sinkFactoryParam creates the sink writing to the result buffer
		 * @return this builder for method chaining
		 * @throws IllegalArgumentException when {@code sinkFactoryParam} is
		 *         {@code null}
		 */
		public AwkTestBuilder withSink(Function<Appendable, AwkSink> sinkFactoryParam) {
			if (sinkFactoryParam == null) {
				throw new IllegalArgumentException("sink factory must not be null");
			}
			this.sinkFactory = sinkFactoryParam;
			return this;
		}

		/**
		 * Runs the script several times on a single reused runtime, one execution
		 * per supplied standard-input text, and captures the output of all of them
		 * in order. This is how a test exercises the state a runtime carries — or
		 * must not carry — from one execution to the next, which the one-shot
		 * {@link #stdin(String)} flow cannot express. Placeholders in each text are
		 * resolved as usual.
		 *
		 * @param stdinPerExecution standard-input text for each execution, in order
		 * @return this builder for method chaining
		 * @throws IllegalArgumentException when no input is supplied
		 */
		public AwkTestBuilder executionsOnSharedRuntime(String... stdinPerExecution) {
			if (stdinPerExecution == null || stdinPerExecution.length == 0) {
				throw new IllegalArgumentException("At least one execution input is required");
			}
			sharedRuntimeInputs.clear();
			sharedRuntimeInputs.addAll(Arrays.asList(stdinPerExecution));
			return this;
		}

		/**
		 * Runs a sequence of programs and expressions on a single reused runtime,
		 * and captures the output of all of them in order: the output of each
		 * executed program, and the value of each evaluated expression as one
		 * line. This is how a test exercises the state a runtime carries, or must
		 * not carry, from one program or expression to another. The same source
		 * text is compiled only once, so that a repeated run reuses the very same
		 * compiled program or expression. The builder needs no
		 * {@link #script(String)} then. Placeholders in the sources and inputs are
		 * resolved as usual; operands and pre-assigned variables apply to the
		 * executed programs.
		 *
		 * @param runs runs to perform, in order
		 * @return this builder for method chaining
		 * @throws IllegalArgumentException when no run is supplied
		 */
		public AwkTestBuilder runsOnSharedRuntime(SharedRuntimeRun... runs) {
			if (runs == null || runs.length == 0) {
				throw new IllegalArgumentException("At least one run is required");
			}
			sharedRuntimeRuns.clear();
			sharedRuntimeRuns.addAll(Arrays.asList(runs));
			return this;
		}

		@Override
		protected AwkTestCase buildTestCase(
				TestLayout layout,
				Map<String, String> files,
				Map<String, String> symlinks,
				List<String> operands,
				List<String> placeholders) {
			if (useTempDir && !preAssignments.containsKey("TEMPDIR")) {
				preAssignments.put("TEMPDIR", SHARED_TEMP_DIR.toString());
			}
			return new AwkTestCase(
					layout,
					files,
					symlinks,
					operands,
					placeholders,
					platformRequirement,
					preAssignments,
					customAwk,
					extensions,
					inputSource,
					scriptReader,
					scriptPath,
					sharedRuntimeInputs,
					sharedRuntimeRuns,
					sinkFactory);
		}
	}

	/**
	 * Fluent builder for tests that exercise the {@link Cli} entry point. The
	 * builder takes care of wiring command-line arguments, assignments, and
	 * expectations before invoking the CLI.
	 */
	public static final class CliTestBuilder extends BaseTestBuilder<CliTestBuilder> {
		private final List<String> argumentSpecs = new ArrayList<>();
		private final Map<String, Object> assignments = new LinkedHashMap<>();
		private final Map<String, String> environment = new LinkedHashMap<>();
		private boolean redirectErrorStream;
		private InputStream stdinStream;

		private CliTestBuilder(String description) {
			super(description);
		}

		/**
		 * Supplies the raw standard-input stream handed to the CLI under test.
		 * Use this instead of {@link #stdin(String)} when the test must observe
		 * interactions with the stream itself, such as tracking whether the CLI
		 * closes the caller-provided stream.
		 *
		 * @param stream the input stream the CLI reads program input from
		 * @return this builder for method chaining
		 */
		public CliTestBuilder stdin(InputStream stream) {
			this.stdinStream = stream;
			return this;
		}

		/**
		 * Merges the CLI's stderr into the captured stdout, like a shell
		 * {@code 2>&1} redirection. Use this for cases whose expected transcript
		 * interleaves warnings with regular output, such as the gawk suite's
		 * {@code .ok} files.
		 *
		 * @return this builder for method chaining
		 */
		public CliTestBuilder redirectErrorStream() {
			redirectErrorStream = true;
			return this;
		}

		/**
		 * Adds raw command-line arguments to supply to the CLI when the test is
		 * executed. Path placeholders are resolved at runtime.
		 *
		 * @param args the arguments to add
		 * @return this builder for method chaining
		 */
		public CliTestBuilder argument(String... args) {
			argumentSpecs.addAll(Arrays.asList(args));
			return this;
		}

		/**
		 * Preassigns a variable using {@code -v} style CLI options before
		 * executing the script.
		 *
		 * @param name the variable name
		 * @param value the value to expose to the script
		 * @return this builder for method chaining
		 */
		public CliTestBuilder preassign(String name, Object value) {
			assignments.put(name, value);
			return this;
		}

		/**
		 * Adds one environment variable that should be visible to the CLI during
		 * execution. Placeholder tokens in the value are resolved at runtime.
		 *
		 * @param name environment variable name
		 * @param value environment variable value
		 * @return this builder for method chaining
		 */
		public CliTestBuilder env(String name, String value) {
			environment.put(name, value);
			return this;
		}

		/**
		 * Adds several environment variables that should be visible to the CLI
		 * during execution. Placeholder tokens in the values are resolved at
		 * runtime.
		 *
		 * @param values environment variables to expose
		 * @return this builder for method chaining
		 */
		public CliTestBuilder env(Map<String, String> values) {
			if (values != null) {
				environment.putAll(values);
			}
			return this;
		}

		@Override
		protected CliTestCase buildTestCase(
				TestLayout layout,
				Map<String, String> files,
				Map<String, String> symlinks,
				List<String> operands,
				List<String> placeholders) {
			if (useTempDir && !assignments.containsKey("TEMPDIR")) {
				assignments.put("TEMPDIR", SHARED_TEMP_DIR.toString());
			}
			return new CliTestCase(
					layout,
					files,
					symlinks,
					operands,
					placeholders,
					platformRequirement,
					argumentSpecs,
					assignments,
					environment,
					redirectErrorStream,
					stdinStream);
		}
	}

	/**
	 * Shared implementation for the fluent builders exposed by
	 * {@link AwkTestSupport}. Subclasses specialise the execution behaviour while
	 * reusing the configuration helpers defined here.
	 *
	 * @param <B> the builder type used for fluent chaining
	 */
	private abstract static class BaseTestBuilder<B extends BaseTestBuilder<B>> {
		protected final String description;
		protected String script;
		protected String stdin;
		protected final Map<String, String> fileContents = new LinkedHashMap<>();
		protected final Map<String, String> symbolicLinks = new LinkedHashMap<>();
		protected final List<String> operandSpecs = new ArrayList<>();
		protected final List<String> pathPlaceholders = new ArrayList<>();
		protected String expectedOutput;
		protected List<String> expectedLines;
		protected Integer expectedExitCode;
		protected Class<? extends Throwable> expectedException;
		protected PlatformRequirement platformRequirement = PlatformRequirement.ANY;
		protected boolean useTempDir;
		protected List<Function<String, String>> postProcessors = new ArrayList<>();

		BaseTestBuilder(String description) {
			this.description = description;
		}

		/**
		 * Sets the AWK script to execute using a raw {@link String}. Any
		 * placeholder tokens in the script are resolved before execution.
		 *
		 * @param script the script contents
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B script(String script) {
			this.script = script;
			return (B) this;
		}

		/**
		 * Provides data that will be delivered on standard input when the script
		 * runs.
		 *
		 * @param stdin the content to stream into standard input
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B stdin(String stdin) {
			this.stdin = stdin;
			return (B) this;
		}

		/**
		 * Adds a temporary file to create before the script runs. The file is
		 * written inside the per-test temporary directory and can be referenced
		 * with {@code {{name}}} placeholders.
		 *
		 * @param name the relative path within the temporary directory
		 * @param contents the file contents to write as UTF-8
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B file(String name, String contents) {
			fileContents.put(name, contents);
			return (B) this;
		}

		/**
		 * Adds a symbolic link inside the per-test temporary directory. The target
		 * is resolved relative to that directory and should normally name a file
		 * configured through {@link #file(String, String)}. The test is skipped
		 * when the platform does not permit symbolic-link creation.
		 *
		 * @param name relative path of the symbolic link
		 * @param target relative path of its target
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B symlink(String name, String target) {
			symbolicLinks.put(name, target);
			return (B) this;
		}

		/**
		 * Adds operands to pass to the script when it is executed. Placeholders
		 * are resolved at runtime.
		 *
		 * @param operands the operands to add
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B operand(String... operands) {
			operandSpecs.addAll(Arrays.asList(operands));
			return (B) this;
		}

		/**
		 * Reserves an empty path inside the temporary directory and exposes its
		 * location via a placeholder.
		 *
		 * @param placeholder the placeholder identifier to resolve in scripts or
		 *        inputs
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B path(String placeholder) {
			pathPlaceholders.add(placeholder);
			return (B) this;
		}

		/**
		 * Adds a post-processing function to the output of the AWK script
		 * that will be used before running the assertions.
		 *
		 * @param processor function used for post-processing the output of the AWK script
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B postProcessWith(Function<String, String> processor) {
			if (processor != null) {
				postProcessors.add(processor);
			}
			return (B) this;
		}

		/**
		 * Declares the exact output expected from the script.
		 *
		 * @param expected the expected output
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B expect(String expected) {
			this.expectedOutput = expected;
			this.expectedLines = null;
			return (B) this;
		}

		/**
		 * Declares the expected output using individual lines. A trailing newline
		 * is automatically appended when at least one line is supplied.
		 *
		 * @param lines the expected output lines
		 * @return this builder for method chaining
		 */
		public B expectLines(String... lines) {
			return expectLines(Arrays.asList(Arrays.copyOf(lines, lines.length)));
		}

		/**
		 * Declares the expected output using individual lines. A trailing newline
		 * is automatically appended when at least one line is supplied.
		 *
		 * @param lines the expected output lines
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B expectLines(List<String> lines) {
			this.expectedLines = new ArrayList<>(lines);
			this.expectedOutput = null;
			return (B) this;
		}

		/**
		 * Declares the expected output using individual lines. A trailing newline
		 * is automatically appended when at least one line is supplied.
		 *
		 * @param File instance from which we will extract the lines to be matched with
		 * @return this builder for method chaining
		 * @throws IOException if file cannot be read
		 */
		public B expectLines(File expectedResultFile) throws IOException {
			return expectLines(expectedResultFile.toPath());
		}

		/**
		 * Declares the expected output using individual lines. A trailing newline
		 * is automatically appended when at least one line is supplied.
		 *
		 * @param Path to the file from which we will extract the lines to be matched with
		 * @return this builder for method chaining
		 * @throws IOException if file cannot be read
		 */
		public B expectLines(Path expectedResultPath) throws IOException {
			return expectLines(Files.readAllLines(expectedResultPath, StandardCharsets.UTF_8));
		}

		/**
		 * Declares the expected exit code for the execution.
		 *
		 * @param code the exit code to expect
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B expectExit(int code) {
			this.expectedExitCode = code;
			return (B) this;
		}

		/**
		 * Declares the exception type that the script is expected to throw.
		 *
		 * @param exceptionClass the expected exception type
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B expectThrow(Class<? extends Throwable> exceptionClass) {
			this.expectedException = exceptionClass;
			return (B) this;
		}

		/**
		 * Marks the test as requiring POSIX behaviour. The test is skipped when
		 * running on a non-POSIX platform.
		 *
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B posixOnly() {
			this.platformRequirement = PlatformRequirement.POSIX;
			return (B) this;
		}

		/**
		 * Marks the test as requiring Windows behaviour. The test is skipped when
		 * running on a POSIX-like platform. Reserve this for behaviour that only
		 * Windows can exhibit, such as a name that designates a device there and
		 * an ordinary file elsewhere.
		 *
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B windowsOnly() {
			this.platformRequirement = PlatformRequirement.WINDOWS;
			return (B) this;
		}

		/**
		 * Indicates that the test expects a dedicated temporary directory. The
		 * directory path can be referenced using the {@code {{TEMPDIR}}}
		 * placeholder.
		 *
		 * @return this builder for method chaining
		 */
		@SuppressWarnings("unchecked")
		public B withTempDir() {
			this.useTempDir = true;
			return (B) this;
		}

		/**
		 * Produces an immutable {@link ConfiguredTest} based on the recorded
		 * configuration.
		 *
		 * @return a configured test ready for execution
		 */
		public ConfiguredTest build() {
			TestLayout layout = new TestLayout(
					description,
					script,
					stdin,
					postProcessors,
					expectedOutput,
					expectedLines,
					expectedExitCode,
					expectedException);
			Map<String, String> files = new LinkedHashMap<>(fileContents);
			Map<String, String> symlinks = new LinkedHashMap<>(symbolicLinks);
			List<String> operands = new ArrayList<>(operandSpecs);
			List<String> placeholders = new ArrayList<>(pathPlaceholders);
			return buildTestCase(layout, files, symlinks, operands, placeholders);
		}

		/**
		 * Executes the configured test and returns the captured result without
		 * asserting it.
		 *
		 * @return the captured result
		 * @throws Exception when execution fails unexpectedly
		 */
		public TestResult run() throws Exception {
			return build().run();
		}

		/**
		 * Executes the configured test and immediately asserts the recorded
		 * expectations.
		 *
		 * @throws Exception when execution fails unexpectedly
		 */
		public void runAndAssert() throws Exception {
			build().runAndAssert();
		}

		protected abstract BaseTestCase buildTestCase(
				TestLayout layout,
				Map<String, String> fileContents,
				Map<String, String> symbolicLinks,
				List<String> operandSpecs,
				List<String> pathPlaceholders);
	}

	private abstract static class BaseTestCase implements ConfiguredTest {
		private final TestLayout layout;
		private final Map<String, String> fileContents;
		private final Map<String, String> symbolicLinks;
		private final List<String> operandSpecs;
		private final List<String> pathPlaceholders;
		private final PlatformRequirement platformRequirement;

		BaseTestCase(TestLayout layout, Map<String, String> fileContents, Map<String, String> symbolicLinks,
				List<String> operandSpecs, List<String> pathPlaceholders, PlatformRequirement platformRequirement) {
			this.layout = layout;
			this.fileContents = fileContents;
			this.symbolicLinks = symbolicLinks;
			this.operandSpecs = operandSpecs;
			this.pathPlaceholders = pathPlaceholders;
			this.platformRequirement = platformRequirement;
		}

		@Override
		public String description() {
			return layout.description;
		}

		@Override
		public void assumeSupported() {
			if (platformRequirement == PlatformRequirement.POSIX) {
				assumeTrue("POSIX-like environment required for " + layout.description, IS_POSIX);
			} else if (platformRequirement == PlatformRequirement.WINDOWS) {
				assumeTrue("Windows environment required for " + layout.description, !IS_POSIX);
			}
		}

		@Override
		public final TestResult run() throws Exception {
			assumeSupported();
			ExecutionEnvironment env = prepareEnvironment();
			try {
				return executeAndCapture(env);
			} finally {
				deleteRecursively(env.tempDir);
			}
		}

		private TestResult executeAndCapture(ExecutionEnvironment env) throws Exception {
			try {
				// Execute AWK and get the output
				ActualResult result = execute(env);
				String actualOutput = result.output;

				// Post-processing of the output
				if (layout.postProcessors != null) {
					for (Function<String, String> processor : layout.postProcessors) {
						actualOutput = processor.apply(actualOutput);
					}
				}

				// Post-processing of the expected result (resolve temporary paths)
				String expected = layout.expectedOutput != null ? env.resolve(layout.expectedOutput) : null;
				List<String> expectedLines = null;
				if (layout.expectedLines != null) {
					expectedLines = new ArrayList<>(layout.expectedLines.size());
					for (String line : layout.expectedLines) {
						expectedLines.add(env.resolve(line));
					}
				}

				return new TestResult(
						layout.description,
						actualOutput,
						result.errorOutput,
						result.exitCode,
						expected,
						expectedLines,
						layout.expectedExitCode,
						layout.expectedException,
						null);
			} catch (Throwable ex) {
				if (layout.expectedException != null && layout.expectedException.isInstance(ex)) {
					return new TestResult(
							layout.description,
							"",
							"",
							0,
							null,
							null,
							layout.expectedExitCode,
							layout.expectedException,
							ex);
				}
				if (ex instanceof Exception) {
					throw (Exception) ex;
				}
				throw (Error) ex;
			}
		}

		protected abstract ActualResult execute(ExecutionEnvironment env) throws Exception;

		protected ExecutionEnvironment prepareEnvironment() throws IOException {
			Path tempDir = Files.createTempDirectory("jawk-test");
			Map<String, Path> placeholders = new LinkedHashMap<>();
			for (Map.Entry<String, String> entry : fileContents.entrySet()) {
				Path path = tempDir.resolve(entry.getKey());
				Path parent = path.getParent();
				if (parent != null) {
					Files.createDirectories(parent);
				}

				if (entry.getValue() != null) {
					try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
						writer.write(entry.getValue());
					}
				}
				placeholders.put(entry.getKey(), path);
			}
			for (Map.Entry<String, String> entry : symbolicLinks.entrySet()) {
				Path link = tempDir.resolve(entry.getKey());
				Path parent = link.getParent();
				if (parent != null) {
					Files.createDirectories(parent);
				}
				try {
					Files.createSymbolicLink(link, tempDir.resolve(entry.getValue()));
				} catch (IOException | UnsupportedOperationException | SecurityException ex) {
					deleteRecursively(tempDir);
					assumeNoException("Symbolic links are unavailable for " + layout.description, ex);
				}
				placeholders.put(entry.getKey(), link);
			}
			for (String placeholder : pathPlaceholders) {
				Path path = tempDir.resolve(placeholder);
				Path parent = path.getParent();
				if (parent != null) {
					Files.createDirectories(parent);
				}
				placeholders.put(placeholder, path);
			}
			return new ExecutionEnvironment(tempDir, placeholders);
		}

		protected List<String> resolvedOperands(ExecutionEnvironment env) {
			return operandSpecs.stream().map(env::resolve).collect(Collectors.toList());
		}

		protected String resolvedScript(ExecutionEnvironment env) {
			return layout.script != null ? env.resolveScript(layout.script) : null;
		}

		protected String resolvedStdin(ExecutionEnvironment env) {
			return layout.stdin != null ? env.resolve(layout.stdin) : null;
		}
	}

	private static final class AwkTestCase extends BaseTestCase {
		private final Map<String, Object> preAssignments;
		private final Awk customAwk;
		private final List<JawkExtension> extensions;
		private final InputSource inputSource;
		private final Reader scriptReader;
		private final Path scriptPath;
		private final List<String> sharedRuntimeInputs;
		private final List<SharedRuntimeRun> sharedRuntimeRuns;
		private final Function<Appendable, AwkSink> sinkFactory;

		AwkTestCase(TestLayout layout, Map<String, String> fileContents, Map<String, String> symbolicLinks,
				List<String> operandSpecs, List<String> pathPlaceholders, PlatformRequirement platformRequirement,
				Map<String, Object> preAssignments, Awk customAwk, List<JawkExtension> extensions, InputSource inputSource,
				Reader scriptReader, Path scriptPath, List<String> sharedRuntimeInputs,
				List<SharedRuntimeRun> sharedRuntimeRuns, Function<Appendable, AwkSink> sinkFactory) {
			super(layout, fileContents, symbolicLinks, operandSpecs, pathPlaceholders, platformRequirement);
			this.preAssignments = new LinkedHashMap<>(preAssignments);
			this.customAwk = customAwk;
			this.extensions = new ArrayList<>(extensions);
			this.inputSource = inputSource;
			this.scriptReader = scriptReader;
			this.scriptPath = scriptPath;
			this.sharedRuntimeInputs = new ArrayList<>(sharedRuntimeInputs);
			this.sharedRuntimeRuns = new ArrayList<>(sharedRuntimeRuns);
			this.sinkFactory = sinkFactory;
		}

		@Override
		protected ActualResult execute(ExecutionEnvironment env) throws Exception {
			// Mirror the CLI: no explicit extensions means the default set (which
			// includes the gawk builtins), while an explicit list is honored as-is.
			Awk awk;
			if (customAwk != null) {
				awk = customAwk;
			} else if (extensions.isEmpty()) {
				awk = new Awk();
			} else {
				awk = new Awk(extensions);
			}
			StringBuilder out = new StringBuilder();
			if (!sharedRuntimeRuns.isEmpty()) {
				return executeRunsOnSharedRuntime(awk, env, out);
			}
			AwkProgram program;
			if (scriptPath != null) {
				try (BufferedReader reader = Files.newBufferedReader(scriptPath, StandardCharsets.UTF_8)) {
					program = awk.compile(reader);
				}
			} else if (scriptReader != null) {
				try (Reader reader = scriptReader) {
					program = awk.compile(reader);
				}
			} else {
				program = awk.compile(resolvedScript(env));
			}
			if (!sharedRuntimeInputs.isEmpty()) {
				return executeOnSharedRuntime(awk, program, env, out);
			}
			Awk.AwkRunBuilder builder = awk.script(program).arguments(resolvedOperands(env)).variables(preAssignments);
			if (inputSource != null) {
				builder.input(inputSource);
			} else {
				String stdin = resolvedStdin(env);
				if (stdin != null) {
					builder.input(stdin);
				}
			}
			int exitCode = 0;
			try {
				if (sinkFactory == null) {
					builder.execute(out);
				} else {
					builder.execute(sinkFactory.apply(out));
				}
			} catch (ExitException ex) {
				exitCode = ex.getCode();
			}
			return new ActualResult(out.toString(), "", exitCode);
		}

		/**
		 * Runs the compiled program once per configured standard-input text on a
		 * single reused runtime, collecting every execution's output in order.
		 *
		 * @param awk engine owning the runtime settings and extensions
		 * @param program compiled program executed by each run
		 * @param env execution environment used to resolve placeholders
		 * @param out buffer collecting the output of all executions
		 * @return the captured result
		 * @throws Exception when an execution fails unexpectedly
		 */
		private ActualResult executeOnSharedRuntime(
				Awk awk,
				AwkProgram program,
				ExecutionEnvironment env,
				StringBuilder out)
				throws Exception {
			int exitCode = 0;
			try (AVM avm = awk.createAvm()) {
				avm.setAwkSink(sinkFactory == null ? AwkSink.from(out) : sinkFactory.apply(out));
				// Every source is created before any of them runs, so that what a
				// run observes depends on the source bound to it rather than on the
				// order the sources were constructed in.
				List<InputSource> sources = new ArrayList<>(sharedRuntimeInputs.size());
				for (String input : sharedRuntimeInputs) {
					InputStream stream = new ByteArrayInputStream(env.resolve(input).getBytes(StandardCharsets.UTF_8));
					sources.add(new StreamInputSource(stream, avm, avm.getJrt()));
				}
				for (InputSource source : sources) {
					try {
						avm.execute(program, source, resolvedOperands(env), preAssignments);
					} catch (ExitException ex) {
						exitCode = ex.getCode();
						break;
					}
				}
			}
			return new ActualResult(out.toString(), "", exitCode);
		}

		/**
		 * Performs the configured runs on a single reused runtime, collecting the
		 * output of every executed program and the value of every evaluated
		 * expression in order.
		 *
		 * @param awk engine owning the runtime settings and extensions
		 * @param env execution environment used to resolve placeholders
		 * @param out buffer collecting the output of all runs
		 * @return the captured result
		 * @throws Exception when a run fails unexpectedly
		 */
		private ActualResult executeRunsOnSharedRuntime(Awk awk, ExecutionEnvironment env, StringBuilder out)
				throws Exception {
			int exitCode = 0;
			Map<String, AwkProgram> programs = new LinkedHashMap<>();
			Map<String, AwkExpression> expressions = new LinkedHashMap<>();
			try (AVM avm = awk.createAvm()) {
				avm.setAwkSink(sinkFactory == null ? AwkSink.from(out) : sinkFactory.apply(out));
				for (SharedRuntimeRun run : sharedRuntimeRuns) {
					String source = env.resolveScript(run.source);
					if (run.kind == SharedRuntimeRun.Kind.EVAL || run.kind == SharedRuntimeRun.Kind.EVAL_AGAIN) {
						AwkExpression expression = expressions.get(source);
						if (expression == null) {
							expression = awk.compileExpression(source);
							expressions.put(source, expression);
						}
						if (run.kind == SharedRuntimeRun.Kind.EVAL) {
							avm.prepareForEval(env.resolve(run.input));
						}
						out.append(avm.eval(expression)).append('\n');
						continue;
					}
					AwkProgram program = programs.get(source);
					if (program == null) {
						program = awk.compile(source);
						programs.put(source, program);
					}
					InputStream stream = new ByteArrayInputStream(env.resolve(run.input).getBytes(StandardCharsets.UTF_8));
					InputSource runInput = new StreamInputSource(stream, avm, avm.getJrt());
					try {
						if (run.kind == SharedRuntimeRun.Kind.PERSISTENT) {
							avm.executePersistingGlobals(program, runInput, resolvedOperands(env), preAssignments);
						} else {
							avm.execute(program, runInput, resolvedOperands(env), preAssignments);
						}
					} catch (ExitException ex) {
						exitCode = ex.getCode();
						break;
					}
				}
			}
			return new ActualResult(out.toString(), "", exitCode);
		}
	}

	private static final class CliTestCase extends BaseTestCase {
		private final List<String> argumentSpecs;
		private final Map<String, Object> assignments;
		private final Map<String, String> environment;
		private final boolean redirectErrorStream;
		private final InputStream stdinStream;

		CliTestCase(TestLayout layout, Map<String, String> fileContents, Map<String, String> symbolicLinks,
				List<String> operandSpecs, List<String> pathPlaceholders, PlatformRequirement platformRequirement,
				List<String> argumentSpecs, Map<String, Object> assignments, Map<String, String> environment,
				boolean redirectErrorStream, InputStream stdinStream) {
			super(layout, fileContents, symbolicLinks, operandSpecs, pathPlaceholders, platformRequirement);
			this.argumentSpecs = new ArrayList<>(argumentSpecs);
			this.assignments = new LinkedHashMap<>(assignments);
			this.environment = new LinkedHashMap<>(environment);
			this.redirectErrorStream = redirectErrorStream;
			this.stdinStream = stdinStream;
		}

		@Override
		protected ActualResult execute(ExecutionEnvironment env) throws Exception {
			String stdin = resolvedStdin(env);
			InputStream in;
			if (stdinStream != null) {
				in = stdinStream;
			} else {
				in = stdin != null ?
						new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8)) :
						new ByteArrayInputStream(new byte[0]);
			}
			ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
			ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
			Map<String, String> resolvedEnvironment = new LinkedHashMap<String, String>();
			for (Map.Entry<String, String> entry : environment.entrySet()) {
				resolvedEnvironment.put(entry.getKey(), env.resolve(entry.getValue()));
			}
			PrintStream outStream = new PrintStream(outBytes, true, StandardCharsets.UTF_8.name());
			PrintStream errStream = redirectErrorStream ?
					outStream :
					new PrintStream(errBytes, true, StandardCharsets.UTF_8.name());
			Cli cli = new Cli(in, outStream, errStream, resolvedEnvironment);

			List<String> args = new ArrayList<>();
			for (Map.Entry<String, Object> entry : assignments.entrySet()) {
				args.add("-v");
				args.add(entry.getKey() + "=" + String.valueOf(entry.getValue()));
			}
			for (String spec : argumentSpecs) {
				args.add(env.resolve(spec));
			}
			String resolvedScript = resolvedScript(env);
			if (resolvedScript != null) {
				args.add(resolvedScript);
			}
			args.addAll(resolvedOperands(env));

			int exitCode = 0;
			try {
				cli.parse(args.toArray(new String[0]));
				cli.run();
			} catch (ExitException ex) {
				exitCode = ex.getCode();
			}
			return new ActualResult(
					outBytes.toString(StandardCharsets.UTF_8.name()),
					errBytes.toString(StandardCharsets.UTF_8.name()),
					exitCode);
		}
	}

	private static final class ExecutionEnvironment {
		private final Path tempDir;
		private final Map<String, Path> placeholders;

		ExecutionEnvironment(Path tempDir, Map<String, Path> placeholders) {
			this.tempDir = tempDir;
			this.placeholders = placeholders;
		}

		String resolve(String value) {
			if (value == null) {
				return null;
			}
			return replacePlaceholders(value, false);
		}

		String resolveScript(String value) {
			if (value == null) {
				return null;
			}
			return replacePlaceholders(value, true);
		}

		private String replacePlaceholders(String value, boolean escapeForScript) {
			String result = value;
			for (Map.Entry<String, Path> entry : placeholders.entrySet()) {
				String replacement = entry.getValue().toString();
				if (escapeForScript) {
					replacement = escapeForAwkString(replacement);
				}
				result = result.replace("{{" + entry.getKey() + "}}", replacement);
			}
			return result;
		}
	}

	private static final class ActualResult {
		final String output;
		final String errorOutput;
		final int exitCode;

		ActualResult(String output, String errorOutput, int exitCode) {
			this.output = output;
			this.errorOutput = errorOutput;
			this.exitCode = exitCode;
		}
	}

	private static final class TestLayout {
		final String description;
		final String script;
		final String stdin;
		final List<Function<String, String>> postProcessors;
		final String expectedOutput;
		final List<String> expectedLines;
		final Integer expectedExitCode;
		final Class<? extends Throwable> expectedException;

		TestLayout(String description, String script, String stdin, List<Function<String, String>> postProcessors,
				String expectedOutput, List<String> expectedLines, Integer expectedExitCode,
				Class<? extends Throwable> expectedException) {
			this.description = description;
			this.script = script;
			this.stdin = stdin;
			this.postProcessors = postProcessors != null ?
					Collections.unmodifiableList(new ArrayList<>(postProcessors)) :
					null;
			this.expectedOutput = expectedOutput;
			this.expectedLines = expectedLines != null ? Collections.unmodifiableList(new ArrayList<>(expectedLines)) : null;
			this.expectedExitCode = expectedExitCode;
			this.expectedException = expectedException;
		}
	}

	private static void deleteRecursively(Path root) throws IOException {
		if (root == null || !Files.exists(root)) {
			return;
		}
		try (Stream<Path> walk = Files.walk(root)) {
			walk.sorted((a, b) -> b.compareTo(a)).forEach(path -> {
				try {
					Files.deleteIfExists(path);
				} catch (IOException ignored) {
					// best effort cleanup
				}
			});
		}
	}

	private static String escapeForAwkString(String value) {
		StringBuilder builder = new StringBuilder(value.length() * 2);
		for (int i = 0; i < value.length(); i++) {
			char ch = value.charAt(i);
			if (ch == '\\' || ch == '"') {
				builder.append('\\');
			}
			builder.append(ch);
		}
		return builder.toString();
	}
}
