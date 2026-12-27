keywords: variables, argv, argc, settings, overrides
description: Pass variables, arguments, and runtime settings to Jawk from Java.

# Variables and Arguments

<!-- MACRO{toc|fromDepth=2|toDepth=3|id=toc} -->

Jawk exposes three distinct concepts that are easy to blur together if you come from the CLI first:

- runtime `arguments` are CLI-style operands exposed through `ARGV` and `ARGC`
- `AwkSettings` variables are engine-level defaults
- `script(...)` and `AVM.execute(...)` accept per-call variable overrides

> [!IMPORTANT]
> `AwkSettings` is behavioral configuration, not an input carrier. Put field separators, locale, record separators, and engine-level variables there. Pass input and output directly through `script(...)`, `AVM.execute(...)`, or `eval(...)`.

## Runtime Arguments, ARGC, and ARGV

The `arguments` passed to `arguments(...)` or `AVM.execute(...)` are the Java equivalent of the CLI operands that appear after the script. The below Java code:

```java
Awk awk = new Awk();
AwkProgram program = awk.compile("BEGIN { print ARGC, ARGV[1] }");

awk.script(program)
        .input(myInputSource)
        .arguments("mode=csv")
        .execute();
```

is equivalent to:

```sh
awk 'BEGIN { print ARGC, ARGV[1] }' mode=csv
```

Those operands follow AWK rules:

- an operand containing `=` is treated as a variable assignment
- an operand without `=` is treated as an input filename
- `ARGV[0]` is still reserved for the program name

## Variables from AwkSettings

Use [`AwkSettings`](apidocs/io/jawk/util/AwkSettings.html) for variables that should be present every time the engine runs:

```java
AwkSettings settings = new AwkSettings();
settings.putVariable("threshold", 10);
settings.putVariable("mode", "strict");

Awk awk = new Awk(settings);
Object result = awk.eval("threshold");
```

A `Map` or `List` set there is copied into an AWK array by each run that uses it, from what it holds at that time, and not at all by a run whose script does not use it. Change its contents between runs, not while one is running.

Values may be scalars such as `Long`, `Double`, `String`, `Boolean`, `BigDecimal`, and `BigInteger`, or associative-array-style values such as `Map` instances (including `AssocArray`) and `List` instances.

AWK has no boolean type: a `Boolean`, as a variable or inside a `Map` or `List` at any depth, becomes the number 1 or 0, as gawk's `mkbool()` returns. It prints as `1` or `0`, works in conditions and arithmetic, and `typeof()` reports `number|bool`.

A `BigDecimal` or a `BigInteger`, as a variable or inside a `Map` or `List` at any depth, keeps all its digits: see [Big Numbers](#big-numbers).

A parsed JSON document can therefore be passed as is, with its `true` and `false`, and with exact numbers when the parser gives them (Jackson's `USE_BIG_DECIMAL_FOR_FLOATS`, for example).

When you pass a Java `Map`, Jawk copies it into a new AWK associative array before the script runs. Your map is never modified, so read-only maps such as `Map.of(...)` work, and the script's writes, deletes and `split()` calls change only the copy: read results back with `eval()` or the script's output, not from the map you passed. Use `String` or integral number keys: they follow AWK rules in the copy, so the keys `"1"` and `1L` are the same element. Other keys, such as `Double.valueOf(1.5)`, are copied as they are, and an AWK subscript cannot reach them. `for (k in arr)` follows the AWK array's order (see `useSortedArrayKeys`), not your map's. Numeric AWK array indexes are represented as `Long` keys (e.g. `0L`, `1L`, `2L`).

When you pass a Java `List`, Jawk copies it into an AWK associative array with zero-based `Long` indexes. This matches JSON array indexing in common Java JSON parsers while preserving normal AWK array behavior for writes, deletes, sparse indexes, and string keys:

```java
List<String> values = Arrays.asList("aaa", "bbb", "ccc");

String result = awk.script("BEGIN { print values[0] }")
        .variable("values", values)
        .execute();
```

Nested `Map` and `List` values are supported and copied the same way, at any depth, so JSON-like object trees can be traversed with array syntax such as `payload["items"][0]["name"]`.

Every `String` inside an injected `Map` or `List`, at any depth, becomes a numeric string (strnum), like an input field or a top-level `String` variable: `"10"` compares as the number 10 (with the run's decimal separator), `"abc"` compares as text, and `typeof()` reports `strnum` or `string` accordingly. With `values = ["10"]`, `values[0] > 9` is true.

## Big Numbers

`BigInteger` and `BigDecimal` values are AWK numbers, without any setting, wherever Java code gives a value to a script: variables, `Map` and `List` contents, and extension functions.

```java
AwkSettings settings = new AwkSettings();
settings.putVariable("id", new BigInteger("12345678901234567890"));
settings.putVariable("price", new BigDecimal("19.90"));
Awk awk = new Awk(settings);

awk.eval("id + 1");            // BigInteger 12345678901234567891
awk.eval("price * 3");         // BigDecimal 59.70
awk.eval("price * 3 == 59.7"); // 1
```

- A `BigInteger` is an integer like any other in AWK: [integers are exact](compatibility.html#integer-arithmetic), whatever their size. `typeof()` reports `number`.
- A `BigDecimal` computes in decimal, and so does everything computed from it. Another operand is converted to decimal: the double `0.1` counts as `0.1`. A result has 34 significant digits, or as many as the longest operand, rounded half even. It prints with all its digits and without trailing zeros, unless `OFMT` is changed from its default, `%.6g`: with `OFMT = "%.2f"`, `print price / 3` prints `6.63`. Its conversion to a string (`x ""`) always keeps all its digits, whatever `CONVFMT` is.
- A `BigDecimal` that is not computed prints exactly as Java gave it (`12.50`), with a period in any locale. It is a numeric string, like a field read from the input: `typeof()` reports `strnum`.
- `sqrt()`, `exp()`, `log()`, `sin()`, `cos()`, `atan2()` and a fractional or huge exponent of `^` compute in double.
- Decimal numbers in the program text and in text input are [exact](compatibility.html#decimal-arithmetic) too, but only up to 18 digits, beyond which they are doubles. Give `BigDecimal` values to keep more.
- A `Double` stands for the decimal number that it prints as, when this one has 15 digits at most: `0.1` is a tenth for the script. Jawk converts decimal numbers back to `Double` for Java code, except the elements of an AWK array, which `getVariable()` returns as the script holds them: a decimal number is an `io.jawk.jrt.AwkDecimal` there, a `Number` whose `toBigDecimal()` is exact. In the same way, a `Double` that Java code puts directly in such an array stays the binary number.

`eval()` returns a `Long` for an integer that fits, a `BigInteger` for a larger one, a `Double`, or a `BigDecimal` when a `BigDecimal` was involved.

## Per-Call Variable Overrides

Use the `variable(name, value)` method when the compiled program stays the same but one execution needs a different Java-supplied variable. The below Java code:

```java
Awk awk = new Awk();
AwkProgram program = awk.compile("{ print prefix $0 }");

awk.script(program)
        .input(myInputSource)
        .variable("prefix", "row=")
        .execute();
```

is equivalent to:

```sh
echo "hello" | awk -v prefix="row=" '{ print prefix $0 }'
```

To set several variables at once, pass a `Map<String, Object>` with `variables(map)`.

The same idea is available on the reusable runtime API through `AVM.execute(...)` and `AVM.prepareForEval(...)`.

## See Also

- [Java Quickstart](java.html)
- [Structured Input](java-input.html)
- [Custom Output](java-output.html)
- [Compile, Eval, and Reuse](java-compile.html)
- [Advanced Runtime](java-advanced.html)
