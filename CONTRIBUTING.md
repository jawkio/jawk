# Contributing

## How to build

Requirements:

* [Java 11](https://adoptium.net/)
* [Maven 3.x](https://maven.apache.org/)

As usual with Maven, you compile, build and test with:

```bash
mvn verify
```

2 artifacts are built:

* `jawk-<VERSION>.jar`, to be used in downstream projects requiring Jawk
* `jawk-<VERSION>-standalone.jar`, an executable JAR that behaves like `awk` or `gawk`

The [documentation](https://jawk.io) is generated with Maven too:

```bash
mvn site
```

For more information about Maven-generated documentation, visit [Maven Site plugin](https://maven.apache.org/plugins/maven-site-plugin/) and [Sentry Maven Skin](https://sentrysoftware.github.io/sentry-maven-skin/).

## Benchmarks

Microbenchmarks use [JMH](https://openjdk.org/projects/code-tools/jmh/) and are built only when the benchmark profile is enabled:

```bash
mvn -Pbenchmark -DskipTests package
java -jar target/jawk-<VERSION>-benchmarks.jar JRTCompare2Benchmark
```

The sources are in two directories:

* `src/jmh/java`: benchmarks that only use API available in every version since 7.3.00, so that they can also run against
  that release (see below).
* `src/jmh/java-after-7.3`: benchmarks that need API added after 7.3.00 (strict numbers, `AwkExpression.isConstant()`...).

The expression-evaluation path of an embedding host is covered by:

| Class | What it measures |
|---|---|
| `AVMExpressionBenchmark` | The tuples of an expression alone, on a record prepared once (`prepareForEval()`, then `eval(expression)`) |
| `AVMRecordEvalBenchmark` | One reused `AVM` and a new record for each evaluation (`eval(expression, input)`): a constant, `$2`, `$2 / $3 * 100`, a variable set by a per-call override, `prepareForEval()` followed by three `eval()`, and `Awk.eval()` with a new `AVM` per call |
| `AVMGlobalsBenchmark` | Expressions with different variables alternating on one `AVM`, with and without clearing the globals, and expressions that read the scalar and the array a program left (with 0 or 200 other globals) |
| `AVMExtensionBenchmark` | An extension function call, and an extension that throws to mean "no value", with 0 or 60 frames on the caller's stack |
| `AVMStrictNumbersBenchmark` | Strict numbers: an accepted value, and a refused `N/A` with 0 or 60 frames on the caller's stack (after 7.3.00 only) |
| `AwkExpressionShapeBenchmark` | The cost of `isConstant()`, `getConstantValue()` and `getFieldIndex()` on a constant, a field and an arithmetic expression (after 7.3.00 only) |

Each benchmark has a `@State(Scope.Thread)`: add `-t 16` to measure 16 threads, each with its own `AVM`.

The JMH options print the usual help with `-h`. The most useful ones are a pattern (a regular expression on the benchmark
names), `-f`, `-wi`, `-i` (forks, warmup and measurement iterations), `-prof gc` (allocation per operation, in
`gc.alloc.rate.norm`), and `-rf json -rff <file>` (write the results to a JSON file).

### Compare a released version with the current sources

`src/jmh/pom.xml` builds the same benchmark sources against a released version of Jawk taken from Maven Central, instead
of the sources of the checkout. It writes `target/jmh-<VERSION>/jawk-<VERSION>-benchmarks.jar`. The sources of
`src/jmh/java-after-7.3` are included unless the version is `7.3.00` (add `-P '!after-7.3'` for any other version that
lacks that API).

```bash
# Benchmarks of the released 7.3.00, and of the current sources
mvn -f src/jmh/pom.xml -Djawk.version=7.3.00 package
mvn -Pbenchmark -DskipTests package

# Run the same benchmarks with the same options on both, one after the other, on an otherwise idle machine
PATTERN='io.jawk.backend.AVM.*'
java -jar target/jmh-7.3.00/jawk-7.3.00-benchmarks.jar "$PATTERN" -prof gc -rf json -rff target/7.3.00.json
java -jar target/jawk-<VERSION>-benchmarks.jar "$PATTERN" -prof gc -rf json -rff target/current.json

# Compare: a Markdown table with the scores, their ratio, and the allocation per operation
python3 src/jmh/compare.py target/7.3.00.json target/current.json
```

`compare.py` accepts more than two files, the first one being the baseline. A benchmark that exists in only some of
the files shows `-` in the others. The [JMH Visualizer](https://jmh.morethan.io/) also compares two JSON files in a
browser.

The default settings of the benchmarks (2 forks, 2 warmup and 3 measurement iterations of 500 ms) are meant for a quick
pass. Before drawing conclusions from a difference of less than about 20%, run again with more forks and iterations,
e.g. `-f 3 -wi 5 -i 5`, and check that the error intervals do not overlap.

### Published results

Release benchmark data is published by the *Publish Benchmarks* GitHub Action. It builds the Maven site, writes JMH
JSON files under `target/site/benchmarks/releases/<VERSION>/`, updates `target/site/benchmarks/index.json`, and
deploys the complete site through GitHub Pages. Each release is measured with the benchmark sources of its own tag, so
a benchmark added later is not in the results of an earlier release: use `src/jmh/pom.xml` to run it on that release.

## Development workflows

Please follow this workflow to contribute to this project:

* Create an issue describing either the problem you're trying to fix, or the feature you would like to add.
* Wait for a feedback from the team, to validate your suggested change will be approved by the maintainer.
* Fork the repository.
* Create a `feature/issue-<NUMBER>-short-description` from the `main` branch.
* **Make sure the project builds with your changes and passes the unit tests!**
* Commit with a clear and concise messages: `Fix issue #NUMBER: ...`.
* Create Pull Request from your branch to the main branch of this repository.
* Wait for the feedback and review!

In this repository, we prefer **merging** over **rebasing**, and **tabs** over **spaces**. Don't fight against it.

## Release

The release to [Maven Central](https://central.sonatype.com/) must be performed using the *Release to Maven Central* GitHub Action, which relies on the shared [Maven Central Release](https://github.com/metricshub/workflows/blob/main/README.md#maven-central-release).

## Licenses

The original code from Danny Daglas was under the Boost Software License. The current code is now mainly under LGPL, which means it's actually GPLv3, but can be used in non-GPL projects.

**Important:**

* The `Jawk.jar` executable artifact is released under strict GPLv3.
* The `jawk` Maven artifact is released under LGPL and can be used in non-GPL projects.

Each file includes a license header. Make sure to always include this header.

To update all Java files to include the header, simply use the command below:

```bash
mvn license:update-file-header
```
