# Instructions for AI Agents

## Code format

You never need to worry about code formatting at all. Simply run `mvn formatter:format` before committing changes to make sure the new code follows this project's code formatting rules. Make sure not to run `mvn formatter:format` separately before other Maven commands, to avoid concurrency issues.

All files must include the proper license header. When you add a new file, make sure to include the proper license header by running the `mvn license:update-file-header` command before committing (or even before trying the build and test, since the build will fail if a file doesn't include the proper license header).

All public methods must have proper Javadoc. Check the output of Maven to identify issues with Javadoc and fix these issues.

## Build

The project uses Maven to build. A full build is performed with `mvn verify site` (or `mvn clean verify site` when applicable).

@codex, please don't try to use `mvnw` (Maven Wrapper). Maven is already installed and runs perfectly well.

## Test

Whenever required, when you add code or when you modify code that is not covered with unit tests, add the corresponding unit tests. All tests must pass with `mvn test`. Don't use the `-q` (silent) option, as you want to see the result of successful tests. Tests are run with the Maven surefire plugin and results are stored in the ./target/surefire-reports directory.

Compatibility tests are run with `mvn verify` to assess the compatibility with other implementations of AWK. These tests are run with the Maven failsafe plugin and results are stored in the ./target/failsafe-reports directory.

Unit tests that assess what an AWK script does (its output, its exit code, the
errors it raises: the AWK language, POSIX and gawk compatibility, and the CLI)
must use the helper methods in `io.jawk.AwkTestSupport`. The builders in that
class encapsulate the correct Jawk setup, assertion flow, and temporary file
handling, so reusing them keeps the test suite consistent and reliable.

Unit tests that assess the Java embedding API itself call that API directly,
with plain JUnit assertions, even when they run AWK scripts or expressions to
do so. This covers anything whose subject is how the API is called rather than
what a script prints: sequences of `AVM` calls on one reused instance (`eval`,
`execute`, `executePersistingGlobals`, `prepareForEval`...), runtime lifecycle
and resource handling, input sources and sinks, variable access, thread-safety,
serialization. `AwkEvalTest` is the model for such tests. Do not ask for these
tests to be rewritten with `AwkTestSupport`.

Do not extend `AwkTestSupport` to make an API test fit: it is ONLY for running
AWK scripts and assessing their results. No builder steps for specific API call
sequences and no non-script assertion helpers may be added to it. Unit tests
for regular Java methods call those methods directly with plain JUnit
assertions.

## Code quality reports

Code quality checks are performed during the build with `mvn verify` (checkstyle, pmd, and spotbugs). Always build the project with `mvn verify` and fix any problem reported in ./target/checkstyle-result.xml, ./target/pmd.xml, and ./target/spotbugsXml.xml before committing and submitting your code!

## Documentation

Always make sure that public API and CLI features are properly documented in src/site/*.md and that README.md is always up-to-date.

Any change to Jawk's user-visible behavior (AWK language semantics, CLI behavior, or output) must also be recorded as a bullet under the `Unreleased` section at the top of src/site/markdown/behavior-changes.md, briefly describing the old and new behavior and linking the issue. Do not rename the `Unreleased` section manually: the release workflow stamps it with the release version automatically (via .github/scripts/stamp-behavior-changes.sh).
