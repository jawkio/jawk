keywords: behavior, changes, releases, versions, migration, awk, jawk
description: User-visible behavior changes in each version of Jawk, from newest to oldest.

# Behavior Changes by Version

<!-- MACRO{toc|fromDepth=2|toDepth=2|id=toc} -->

This page lists the user-visible behavior changes in each version of Jawk: changes to how AWK
programs parse, execute, and produce output, plus CLI changes and breaking changes for Java
embedders. Releases that only contain internal refactoring, performance work, build, or
documentation changes are omitted. For the complete change lists, see the
[GitHub releases](https://github.com/jawkio/jawk/releases).

<!--
Maintainers: every pull request that changes user-visible behavior must add a
bullet under "Unreleased" below (see AGENTS.md). Do NOT rename that section by
hand: the release workflow (.github/workflows/release.yml) stamps it with the
released version automatically via .github/scripts/stamp-behavior-changes.sh.
-->

## Unreleased

- Integers have no size limit anymore, without any option (gawk needs `-M` and a build with MPFR):
  `+`, `-`, `*`, `/`, `%`, `^`, unary `-` and `+`, `++`, `--`, `int()`, comparisons, `printf`,
  `strtonum()`, array subscripts and numeric sorting are exact on integers of any size, whether
  they come from the program text, the input, a variable or Java. `print 2^64 + 1` prints
  `18446744073709551617` and `print 12345678901234567890 % 97` prints `3`. Any integer beyond 64
  bits, and any `^`, used to be a double, rounded to 53 bits, and gave `18446744073709551616` and
  `57`. So did an integer read from the input, from 2^53: with `9007199254740993` as `$1`, `$1 + 0`
  gave `9007199254740992`. An integer literal of 20 digits or more is now an integer constant (`1e20` stays a double).
  A division that does not come out even is still a double below 2^53, but with an exact integer
  part: it is not rounded up to the next integer. From 2^53, where a double has no fractional part,
  it is the exact integer part. `q = a / b; int(q)` is therefore always exact, and `a - int(q) * b`
  is `a % b`, for all integers.
  Consequences to know:
    - An integer that keeps growing gets slower and larger, instead of losing its low digits. A hash
      such as `h = h * 31 + c` needs a modulo (`% 2^32`), which now gives the exact result. Past
      1,048,576 bits (315,652 digits), a result is a double again, that is `inf`.
    - `2^1024` is an integer of 309 digits, which used to be `inf`.
    - A loop that stops when a number no longer grows, such as `while (x * 2 > x) x *= 2`, now runs
      a million times, up to this limit, instead of a thousand. It takes seconds.
    - `%x`, `%X`, `%o` and `%u` print all the digits of a positive integer beyond 64 bits. They
      used to fall back to `%g`, as gawk does, and still do for a negative one.
    - `eval()` returns a `java.math.BigInteger` when the result does not fit in a `Long`. It used
      to return a `Double`.

  See [#456](https://github.com/jawkio/jawk/issues/456), about the `-M` option of gawk, which Jawk
  still does not accept.
- A `java.math.BigDecimal` given by Java code now computes in decimal, not in doubles, and so does
  everything computed from it: with `price` set to `new BigDecimal("0.10")`, `print price * 3` prints
  `0.3`, `price * 3 == 0.3` is true, and `eval("price * 3")` returns the `BigDecimal` `0.30`. The
  results keep 34 significant digits, or as many as the longest operand. `print` writes them all,
  unless the script changes `OFMT` from its default, `%.6g`
  ([#658](https://github.com/jawkio/jawk/issues/658)).
- Decimal numbers are now exact, in the program text, in the input and in what is computed from
  them, as long as their digits fit in 64 bits: `0.1 + 0.2 == 0.3` is true, and `5.5 % 0.1` is `0`.
  They used to be doubles, the closest binary numbers, as in POSIX and gawk. `+`, `-`, `*`, `%`,
  `^` with an integer, comparisons and `int()` are exact, and so is a quotient of 15 digits at most
  (`1 / 10 + 2 / 10 == 3 / 10`). Any other result is a double, as before: `1 / 3`, `sqrt(2)`.
  Consequences to know:
    - `printf "%.17f", 0.1` prints `0.10000000000000000`, instead of `0.10000000000000001`.
    - `printf` rounds the number that is written, and a half to the even digit: `printf "%.1f"`
      prints `0.15` as `0.2` and `0.45` as `0.4`, instead of `0.1` and `0.5`.
    - Many large results are exact integers, and print as such: `100000000.5 * 2` is one.
    - A double that `--persist` saves, such as `sqrt(0.01)`, is restored as the decimal number that
      it prints as, when this one has 15 digits at most.
    - A negative number times `0` is `0` for decimal numbers too, no longer `-0`.
    - Java code still receives a `Double` from `eval()`, `getVariable()`, sinks and extension
      functions, and a `Double` that it gives counts as the decimal number that it prints as. The
      runtime values are of the new type `io.jawk.jrt.AwkDecimal`, a `Number`: the elements of an
      AWK array, what the methods of `JRT` return (`jrtGetInputField()`), and in
      `snapshotPersistentMemory()`, a number with more digits than a `Double` holds.
    - Precompiled scripts must be compiled again.

  See [#745](https://github.com/jawkio/jawk/issues/745).
- A global that a run only reads, and never assigns, is no longer part of the persistent memory
  (`--persist`, `AVM.snapshotPersistentMemory()`): the next run starts it unassigned, so it can
  become an array there. It used to be saved as an unassigned scalar, and the next run failed
  with "Attempting to use a scalar as an array" when it used it as an array. Restoring a memory
  saved before skips such globals too ([#738](https://github.com/jawkio/jawk/issues/738)).
- New `AwkRunBuilder.avm(AVM)`: `awk.script(...)` can run on an `AVM` created by
  `awk.createAvm()`, which it neither creates nor closes, so its globals stay for the next run or
  for `snapshotPersistentMemory()`. The builder always ran on a fresh `AVM` before
  ([#736](https://github.com/jawkio/jawk/issues/736)).
- New `AVM.setStrictNumbers(boolean)`: strict numbers can now change between two executions or
  evaluations of one `AVM`, so a lenient script and strict expressions can share its variables.
  They used to be fixed by `AwkSettings.setStrictNumbers()` for the life of the `AVM`
  ([#730](https://github.com/jawkio/jawk/issues/730)).
- A `Map` or `List` set as a variable in `AwkSettings` is now copied into an AWK array when a run
  uses it, from what it holds at that time, and only then. It used to be copied when the `AVM`
  was created (by every `Awk.execute()`), and copied again by the run that used it, so an `AVM`
  reused with `createAvm()` did not see later changes to its contents
  ([#728](https://github.com/jawkio/jawk/issues/728)).
- A special variable (`NF`, `NR`, `FS`, `OFS`, `RS`, `SUBSEP`, `CONVFMT`...) used as the key of
  `for (key in array)` or as the target of `getline var` now takes the value, with the side
  effects of an assignment, as in gawk: `for (NF in arr)` rebuilds `$0`, `for (OFS in arr)`
  changes the output separator, `getline NF` sets the number of fields. The value used to land in
  a hidden variable, and the special variable kept its previous value
  ([#704](https://github.com/jawkio/jawk/issues/704)).
- Jawk now refuses a chain of comparisons without parentheses, as gawk and POSIX do:
  `1 < 2 < 3`, `1 == 1 == 1` and `1 < 2 == 1` are syntax errors. They used to be accepted and
  grouped to the right, as `1 < (2 < 3)`, where mawk groups them to the left. `(1 < 2) < 3` and
  `1 < (2 < 3)` keep working, and so does a comparison next to a match, as in `1 < 2 ~ 1`
  ([#709](https://github.com/jawkio/jawk/issues/709)).
- A chain of `~` and `!~` is now grouped to the left, as in gawk and mawk: `"a" ~ "a" ~ 1` is
  `("a" ~ "a") ~ 1`, which is `1`. It used to be grouped to the right and give `0`. The right
  operand of the second match can now be an assignment, as in `z = "a" ~ "a" ~ x = 1`, which used
  to be refused ([#710](https://github.com/jawkio/jawk/issues/710)).
- A reused `AVM` now keeps its user-defined global variables from one `execute()` or `eval()`
  to the next, until `clearGlobals()`. A program or an expression reads by name, scalars and
  arrays, what the previous ones left, without copying them, and what it assigns stays: a host
  can run a program once, then evaluate expressions against its globals. `execute()`,
  `eval(expression, input)` and `prepareForEval()` used to start from no globals: **a host that
  reuses one `AVM` for unrelated evaluations must now call `clearGlobals()` between them.**
  `Awk.eval()`, `Awk.script().execute()` and the command line are not concerned: they create an
  `AVM` for each call. On such an `AVM`:
  - `executePersistingGlobals()` and `clearPersistentGlobals()` are deprecated: they do the same
    as `execute()` and `clearGlobals()`.
  - A settings-level variable (`AwkSettings.putVariable()`) is the initial value of a global: it
    is assigned the first time a script uses that global, and after `clearGlobals()`.
    `executePersistingGlobals()` used to assign it again before each execution, in place of what
    the previous one had left. A restored snapshot (`restorePersistentMemory()`) still does not
    replace it, as `-v` wins over `--persist`.
  - A per-call override is assigned before the run and stays like any other assignment.
  - A `name=value` operand for a variable that the program does not use is kept too, also by
    `--persist`: a later run reads it. It used to be dropped.
  - `prepareForEval()` followed by several `eval(expression)` now accepts expressions that use
    different variables. The second one used to fail with `AVM globals are already initialized
    for a different eval layout`.
  - `executePersistingGlobals()` now reports a variable that the program refuses (the name of a
    function, a scalar for an array) as an `AwkRuntimeException` whose cause is the
    `IllegalArgumentException`, as `execute()` does. It used to throw the
    `IllegalArgumentException` itself.
  - `getVariable()` and `SYMTAB` also give a global that the running script does not name: a
    program run with `executePersistingGlobals()` used to see in `SYMTAB` only the globals that
    it named itself. `getVariable()` no longer fails after `clearPersistentGlobals()` (it threw
    a `NullPointerException`) or `restorePersistentMemory()` (it read another variable, or threw
    an `ArrayIndexOutOfBoundsException`), and `assignVariable()` then changes the restored
    global of that name: it used to set a settings-level variable instead
    ([#680](https://github.com/jawkio/jawk/issues/680)).
- An extension function is now called through a method handle, so an exception it throws is no
  longer wrapped in an `InvocationTargetException`, whose stack trace was filled and then dropped.
  The exception still reaches the caller as it is. A value that the Java method cannot accept (a number passed to a `String` parameter) now
  fails with a `ClassCastException` instead of an `IllegalArgumentException`
  ([#720](https://github.com/jawkio/jawk/issues/720)).
- A `LexerException` now reports the line of the offending character, as gawk does: an invalid
  character, a lone `&` or a misplaced `::` on line 2 used to be reported on line 1, unless the
  error was found on the newline that ends the line (as for a string that runs to the end of its
  line). An error at the end of a source that does not end with a newline (an unterminated string,
  or a missing `}`) is reported on its last line whatever the JDK, where it used to be one line
  lower on JDK 15 and earlier ([#716](https://github.com/jawkio/jawk/issues/716)).
- A unary operator (`-`, `+`, `!`) is now accepted in the exponent of a power and after another
  unary operator, as in gawk and mawk: `2 ^ -2` is `0.25`, `2 ^ !0` is `2`, `!!x` is `1` when `x`
  is true, `- -2` is `2`. A unary operator applies to the power on its right, so `2 ^ -2 ^ 2` is
  `2 ^ -(2 ^ 2)`, and it binds tighter than any other operator, so `2 ^ -2 * 3` is
  `(2 ^ -2) * 3`. These used to fail with a `ParserException`
  (`Expecting an Token.ID. Got MINUS: -`), in programs as in `Awk.compileExpression()` and
  `Awk.eval()` ([#693](https://github.com/jawkio/jawk/issues/693)).
- A parenthesized expression that follows `print` or `printf` can now be the base of a power:
  `print (2) ^ 3` prints `8`, `print (2) ^ 3 ^ 2` prints `512` and `print (2) ^ 3 * 2` prints
  `16`, as in gawk and mawk, and likewise with `**`. These used to fail with a `ParserException`
  (`Expecting statement terminator. Got POW: ^`)
  ([#690](https://github.com/jawkio/jawk/issues/690)).
- The `in` operator is now accepted in the first clause of `for (init; condition; increment)`, as
  in gawk and mawk: `for (x = 1 in arr; ...)`, `for ((1, 2) in arr; ...)`,
  `for (n = length(k in arr); ...)`. It used to be refused in the whole clause with a
  `ParserException`, even inside parentheses, function arguments and subscripts. The first clause
  is the key of a `for (key in array)` loop only when it is a name directly followed by `in`, so
  `for (k in arr; k < 3; k++)` is still refused. Two forms that gawk and mawk refuse, and that
  Jawk used to run as a `for (k in arr)` loop, are now refused with a `ParserException` too: a
  key in parentheses, `for ((k) in arr)`, and `for (delete k in arr)`
  ([#691](https://github.com/jawkio/jawk/issues/691)).
- The `in` operator now has the precedence it has in POSIX and in gawk, in programs as in
  `Awk.compileExpression()` and `Awk.eval()`. Its right operand is only the array, so its result
  can be compared, matched or tested with another `in` without parentheses: `"a" in arr == 1` is
  `("a" in arr) == 1`, and `1 in a in b` is `(1 in a) in b`. These used to fail with a
  `SemanticException` (`Expecting an array for rhs of IN. Got an expression.`). `(i, j) in arr` is
  now an operand as a whole, as in gawk: `2 * (1, 2) in arr` is `2 * ((1, 2) in arr)` and
  `-(1, 2) in arr` is `-((1, 2) in arr)`, where the operator used to apply to the subscripts
  joined with `SUBSEP`, giving `0`. The key of `expr in arr` is unchanged: `1 + "a" in arr` is
  still `(1 + "a") in arr`. Two forms that gawk and mawk refuse are now refused with a
  `ParserException` too: an array in parentheses, `1 in (arr)`, and `$(i, j) in arr`
  ([#688](https://github.com/jawkio/jawk/issues/688)).
- A parenthesized expression is no longer an lvalue, as in gawk: `(i)++`, `(i)--`, `++(i)`,
  `--(i)` and an assignment to `(i)` with `=`, `+=`, `-=`, `*=`, `/=`, `%=`, `^=` or `**=` now
  fail with a `ParserException`, whether the parentheses hold a variable, an array element
  (`(a[1])++`) or a field (`($1) = 2`), and also after `print` and `printf` (`print (x) = 2`).
  Jawk used to accept them and to change the variable. **Scripts that use these forms no longer
  run: remove the parentheses** (`i++`, `x = 2`). `++` and `--` that follow a parenthesized
  operand now apply to the operand after them: `x = (i)++j` is `(i)` concatenated with `++j`, so
  with `i = 1` and `j = 5` it sets `x` to `16` and `j` to `6`, where it used to set `x` to `15`
  and `i` to `2`. `(x = 2)`, `(i++)`, `a[(i)]++`, `$(i)++` and `$(i) = 2` are unchanged
  ([#694](https://github.com/jawkio/jawk/issues/694)).
- Inside a string, a backslash at the end of a line now continues the string on the next line
  without the newline, as in gawk and mawk: `"a\` followed by a newline and `b"` is `ab`. Jawk used
  to keep the newline and produce `a`, a newline, then `b`. A carriage return before the newline
  is dropped as well. As in gawk, an error on such a string reports the line where the string
  ends ([#703](https://github.com/jawkio/jawk/issues/703)).
- Jawk now refuses scripts it used to accept: outside of a string and of a regular expression, a
  backslash that is not the last character of its line is a `LexerException`
  (`backslash not last character on line`), as in gawk (mawk also refuses it). It used to be
  dropped as if it were a space, so `print \x` printed `x`, `"a" \n "b"` was `"a" n "b"`, and a
  backslash followed by a space at the end of a line ended the statement instead of continuing
  it. Spaces between the backslash and the end of the line are refused too, as in gawk (mawk
  continues the line there). A backslash immediately followed by the end of the line, also with
  a carriage return before the newline, still continues the line, and line numbers are unchanged.
  The same holds after `@include "file"`: a backslash there used to be a `ParserException`
  (`@include must be followed by a newline, semicolon, or end of file`), even at the end of the
  line, which now continues the line, as in gawk ([#703](https://github.com/jawkio/jawk/issues/703)).
- An assignment as the file of `getline < file` needs parentheses, as in gawk and mawk:
  `getline line < f = "file"` is now a `ParserException`, where it used to assign `f` and read
  from it. Write `getline line < (f = "file")`. This follows from the file name no longer taking
  the rest of the expression, described in the next bullet: a file written as a concatenation
  without parentheses, `getline line < dir "/" name`, now reads from `dir`, and
  `while (getline line < file > 0)` now ends
  ([#702](https://github.com/jawkio/jawk/issues/702)).
- `delete (arr)` deletes the whole array whether or not a space or a tab follows `delete`, as in
  gawk. It used to work only with `(` right after the keyword: `delete (arr)` failed with a
  `ParserException` (`Expecting an Token.ID. Got OPEN_PAREN`). The parentheses now take only an
  array name: `delete(arr[1])`, which used to delete the element, is now refused with a
  `ParserException`, as in gawk and mawk; write `delete arr[1]` instead
  ([#700](https://github.com/jawkio/jawk/issues/700)).
- An assignment can now be the right operand of a comparison, of `~` and `!~`, of `&&` and of
  `||`, and either branch of `?:`, as in gawk and mawk: `1 && x = 2` is `1 && (x = 2)`,
  `1 < x = 2 < 5` is `1 < (x = (2 < 5))`, and `c ? a = 1 : b = 2` assigns `a` or `b`. Only a
  variable, an array element or a field can be assigned there, and the value assigned is the
  whole rest of the expression. These forms used to fail with a `SemanticException` (`Cannot
  perform an assignment on: LogicalExpressionAst`) or a `ParserException` (`Expecting COLON`).
  An assignment after an arithmetic operator, a concatenation, a unary operator or `in`
  (`1 + x = 2`, `"a" x = 2`, `!x = 2`, `1 in x = 2`), or after a chain of comparisons
  (`1 < 2 < x = 2`), is still refused ([#699](https://github.com/jawkio/jawk/issues/699)).
- A parenthesized variable is now a value, as in gawk, where a variable or an array is required,
  so Jawk refuses scripts it used to accept. `sub()` and `gsub()` refuse a parenthesized target
  when the script is compiled, as they refuse `x "c"`: `sub(/b/, "X", (x))`, `((x))`, `(a[1])`
  and `($1)` used to change `x`, `a[1]` or `$1`. `split(s, (arr))` is refused when the script is
  compiled, and `patsplit(s, (arr))`, `length((arr))`, `asort((arr))`, `typeof((arr))`,
  `isarray((arr))` and `f((arr))`, even as an extra argument, fail when they run if `arr` is an
  array, or is filled as one: they used to split into, sort, measure, describe or pass the array.
  `f((x))` still passes the value of a scalar `x`, and an untyped `x` becomes an unassigned scalar
  there and in `typeof((x))`, like in gawk. `(arr[1])` is still accepted as the subarray `arr[1]`,
  and `gensub(/b/, "X", 1, (x))` still works ([#698](https://github.com/jawkio/jawk/issues/698)).
- `getline` is now grouped as in gawk. `command | getline [var]` is an operand, so a comparison,
  an arithmetic operator or a concatenation can follow it: `while (cmd | getline line > 0)` now
  parses, as do `cmd | getline x == 1`, `cmd | getline x + 1` and `cmd | getline x "a"`. These
  used to fail with a `ParserException` and needed parentheses, `while ((cmd | getline line) > 0)`.
  A `<` after `command | getline var` is now a comparison; it used to be read as a redirection
  that was ignored. The file name of `getline [var] < file` now ends before a concatenation, a
  comparison, `~`, `in`, `&&`, `||` and `?:`, where it used to take the whole expression that
  follows: `getline line < file > 0` now reads `file` and compares the result with `0`, where it
  read the file named by `file > 0`, and `getline < "file" ".txt"` now reads `file` and
  concatenates `.txt` to the result, where it read `file.txt`. A script that builds a file name
  from several parts must put it in parentheses, as in every AWK: `getline line < (dir "/" name)`.
  Arithmetic still belongs to the file name, as in gawk: `getline < "file" + 1` reads the file
  `1` ([#705](https://github.com/jawkio/jawk/issues/705),
  [#701](https://github.com/jawkio/jawk/issues/701)).
- A concatenation now continues when its right operand starts with `!`, `getline` or an indirect
  call (`@name(...)`), as in gawk: `print 1 !0` prints `11`, `x = "A"; print x !x` prints `A0`,
  `print "A" getline "B"` prints `A1B` and `print "X" @f(1)` concatenates the result of the call.
  These used to fail with a `ParserException` (`Expecting statement terminator. Got NOT: !`). In a
  pattern, there was no error: `$1 !$2 { print "match" }` was silently read as two rules, `$1`,
  which printed the record, then `!$2 { print "match" }`. It is now one rule, whose pattern is
  the concatenation of `$1` and `!$2`. `!~` and `!=` are unchanged, and `-` and `+` after an
  operand are still binary operators (`print 1 -1` prints `0`)
  ([#695](https://github.com/jawkio/jawk/issues/695)).
- `Awk.compileExpression()` and `Awk.eval()` now accept the `in` operator: `$1 in arr`,
  `("a" in arr) ? 1 : 0`, `!("PATH" in ENVIRON)` and `(i, j) in arr` are evaluated as in a
  program. They used to fail with a `ParserException` (`Expecting EOF. Found: KW_IN (in)`), also
  inside parentheses ([#685](https://github.com/jawkio/jawk/issues/685)).
- An `AwkNumberFormatException` no longer has a stack trace, and neither has the
  `AwkRuntimeException` that reports the line of a failure of the script: `getStackTrace()` is
  empty for both, and a logger prints no frame for them. Their types, messages, line numbers and
  `getValue()` are unchanged, and `getCause()` still returns the original exception, with its
  stack trace when it has one. The output of the command line is unchanged. A value refused by
  strict numbers used to fill two stack traces, which was most of the cost of the refusal
  ([#679](https://github.com/jawkio/jawk/issues/679)).
- In sandbox mode (`SandboxedAwk` and `-S`), `ENVIRON` is now empty: a sandboxed script or
  expression can no longer read the environment variables of the process, and `strftime()` and
  `mktime()` use the default time zone unless `ENVIRON["TZ"]` is set. A host that passes its own
  `ENVIRON` with `variable("ENVIRON", map)` or `AwkSettings.putVariable()` now gets exactly that
  map; the environment used to be added to it. Without the sandbox, nothing changes. The unused
  `JRT.assignEnvironmentVariables()` is removed ([#675](https://github.com/jawkio/jawk/issues/675)).
- A number assigned to `FS`, `RS`, `OFS`, `ORS`, `SUBSEP`, `CONVFMT` or `OFMT` is now converted
  to text with `CONVFMT`, an integral value as an integer, as in gawk. It used to get Java's
  formatting: `OFS = 3; OFS++` set `OFS` to `4.0` and `OFS = 0.1 + 0.2` to
  `0.30000000000000004` ([#672](https://github.com/jawkio/jawk/issues/672)).
- `++$n` and `--$n` now evaluate to the updated field. They used to evaluate to the field whose
  number was the old value: `++$2` on a `$2` holding `3` was `$3`, and `$0` when `$2` was empty
  ([#667](https://github.com/jawkio/jawk/issues/667)).
- `x++` and `x--` now evaluate to the numeric value of `x` before the change, as POSIX requires,
  also on a special variable like `NR` or `FS`. When `x` held a text, they used to evaluate to
  that text: `x = "3x"; y = x++` set `y` to `3x` instead of `3`
  ([#668](https://github.com/jawkio/jawk/issues/668)).
- `++` and `--` on an array element now evaluate its subscript once. `a[i++]++` used to
  increment `i` twice, read `a[1]` and increment `a[2]`, and `b[f()]++` called `f()` twice.
  `$n--` no longer leaves an extra value next to it either: `print "A", $1--, "B"` used to print
  `8 8 B` instead of `A 8 B`, and `$(i++)--` incremented `i` twice. Programs compiled with `-K`
  by earlier versions must be recompiled ([#669](https://github.com/jawkio/jawk/issues/669)).
- A runtime error raised by an operation that ends its line (before a newline, `;`, `}`, a comment
  or the end of the program) is now reported on that line, as in gawk, instead of the next one;
  a one-line `eval()` expression reports line 1 instead of 2. An `if` or `while` now reports the
  line of its condition and a `for` the line where its condition ends, instead of the line after
  their body; a call, `print` or `printf` spread over several lines reports the line of the
  function name or keyword, and a subscript spread over several lines the line of its `]`.
  `AwkRuntimeException.getLineNumber()` and `AwkNumberFormatException.getLineNumber()` change
  accordingly. A `ParserException` now reports the line of the token where parsing stopped,
  which was often the line before it ([#670](https://github.com/jawkio/jawk/issues/670)).
- New `AwkSettings.setStrictNumbers(true)` for Java embedders, off by default: arithmetic on a
  value that is not a number (`""`, `"N/A"`, `"12 W"`, a field beyond `NF`, a variable never
  assigned) throws the new `AwkNumberFormatException` instead of counting the value as zero or as
  its numeric prefix, so that `$2 * 8` is never `0` or `96` for a cell that holds no number. The
  operators `+ - * / % ^`, unary `-` and `+`, the compound assignments, `++`, `--`, and `int()`,
  `sqrt()`, `exp()`, `log()`, `sin()`, `cos()`, `atan2()` and `srand()` are checked; comparisons,
  concatenation, `printf` and `strtonum()` are not. New `JRT.isNumber()` and
  `JRT.requireNumber()` give the same check to extension functions. Nothing changes while the
  setting is off ([#666](https://github.com/jawkio/jawk/issues/666)).
- Arithmetic on a string constant that is not a number (`"abc" * 2`, `-"abc"`) is no longer
  computed at compile time, so that a compiled program does not depend on the strict numbers
  setting. The result is the same, but `AwkExpression.isConstant()` is now `false` for such an
  expression. Programs compiled with `-K` by earlier versions must be recompiled
  ([#666](https://github.com/jawkio/jawk/issues/666)).
- `tolower()` and `toupper()` now convert case with the locale of the `AwkSettings` (`--locale`,
  `Locale.US` by default) instead of the default locale of the JVM. With a Turkish or Azeri
  default locale, `tolower("FILTER")` used to return `fılter` (dotless i) and
  `toupper("device")` `DEVİCE` (dotted capital I), so the same script gave different
  results depending on the machine ([#663](https://github.com/jawkio/jawk/issues/663)).
- New `AwkExpression.isConstant()`, `getConstantValue()` and `getFieldIndex()` for Java embedders:
  a compiled expression tells whether it is a constant (`"a"`, `42`, `2 * 3`) or a single field
  of constant index (`$3`), so that a host can skip its evaluation. The host used to read the
  compiled tuples to find out ([#661](https://github.com/jawkio/jawk/issues/661)).
- A Java `Map` or `List` an extension writes through an `@JawkAssocArray` view (`put()`,
  `putAll()`, `Map.Entry.setValue()`) is now copied into a new AWK array, at any depth, as a `Map`
  returned by an extension function is. It used to be stored as it is: a `Map` followed Java key
  rules (`"1" in array` and `1 in array` did not find the same element), a `List` was a scalar
  printing as `[a, b]`, and a `Boolean` inside stopped the script with "Unknown operand_stack
  type". A `String` inside stays a string, and an `AssocArray` or another view stays the same
  array ([#657](https://github.com/jawkio/jawk/issues/657)).
- A `java.math.BigDecimal` or a `java.math.BigInteger` handed to a script by Java code now keeps
  its digits. A `BigInteger` is an AWK number (`typeof()` reports `number`). A `BigDecimal` is a
  numeric string, like a field read from the input (`typeof()` reports `strnum`): it computes and
  compares as a number, and prints with the digits it has, with a period as decimal separator
  whatever the locale. Java code gets the same `BigDecimal` back from `eval()` and in extension
  functions. It applies as a variable, inside an injected `Map` or `List`, in a value
  copied with `AssocArray.normalizeValue()`, written to an `@JawkAssocArray` view, or returned by
  an extension function. It used to be a double as soon as the script used it, so
  `new BigDecimal("1234567.891")` printed as `1.23457e+06`, `new BigDecimal("12.50")` as `12.5`, and
  `new BigInteger("12345678901234567890")` as `12345678901234567168`
  ([#658](https://github.com/jawkio/jawk/issues/658)).
- A `java.lang.Boolean` handed to a script by Java code is now the number 1 or 0, as gawk's
  `mkbool()` returns (`typeof()` reports `number|bool`): as a variable (special variables such as
  `IGNORECASE` included), as a JSR 223 binding, which used to be ignored, inside an injected `Map` or
  `List`, in a value copied with `AssocArray.normalizeValue()`, written to an `@JawkAssocArray`
  view, or returned by an extension function. It used to print as `true` or `false` (an extension
  result was that string, so `false` was true in a condition), and otherwise stopped the script
  with "Unknown operand_stack type" in a condition or in arithmetic. A `mkbool()` value itself
  failed the same way in a condition (`if (mkbool(1))`) and now works.
  Breaking change for extension authors: the class of these values, `io.jawk.ext.GawkBool`, moves
  to `io.jawk.jrt.GawkBool`, with the other runtime value types
  ([#654](https://github.com/jawkio/jawk/issues/654)).
- An AWK array passed to a plain scalar parameter of an extension function (without
  `@JawkAssocArray`, `@JawkRawValue` or `@JawkIntrospect`) fails again with "Attempting to use an array in a scalar context", as in
  7.3.00, instead of reaching the extension as a `Map` that converts to text like `{1=x, 2=y}`.
  The `Map` view an `@JawkAssocArray` parameter receives, and the nested arrays read through it,
  now fail the same way when converted to a string or a number
  ([#651](https://github.com/jawkio/jawk/issues/651)).
- Breaking change for extension authors: an extension instance no longer stores the runtime of
  the last engine that initialized it. `AbstractExtension.getJrt()`, `getVm()`, `getSettings()`,
  and `toAwkString()` now return those of the run that calls the extension, so an instance shared
  by several engines and threads no longer converts values with another run's `CONVFMT`. They
  throw `IllegalStateException` when no run is executing on the calling thread.
  `JawkExtension.init(VariableManager, JRT, AwkSettings)` is removed: use a `@JawkBeforeStart`
  method (or override `beforeStart(AVM, JRT)`) for per-interpreter setup.
  `AVM.current()` returns the interpreter executing on the calling thread, and
  `AVM.getSettings()` is now public ([#652](https://github.com/jawkio/jawk/issues/652)).
- A string array subscript is now the same element as an integer only when it is the integer's
  canonical text (`"7"`, `"-5"`, `"0"`), as in gawk and POSIX. `"007"`, `"0010"`, `"+3"` and `"-0"`
  were stored under the integers 7, 10, 3 and 0, so `h["007"]` and `h["7"]` were the same element,
  `for (k in h)` printed `42` for `h["042"]`, and `(42 in h)` was true. They are now distinct
  string subscripts, also in the keys an extension reads through an `@JawkAssocArray` view
  ([#653](https://github.com/jawkio/jawk/issues/653)).

- Breaking change for extension authors: extension functions now receive plain Java values. An
  input-derived numeric string (a field, a `split()` piece, a `-v` value, a string nested in an
  injected `List` or `Map`...) used to reach the extension as an internal `io.jawk.jrt.StrNum`
  object and is now passed as its `String` text. A `@JawkAssocArray` parameter now receives a live
  `Map` view of the AWK array: reads return plain values (nested arrays as views too), writes still
  go to the AWK array. `@JawkRawValue` now means "receive raw values": on a scalar it passes the
  `StrNum`, and next to `@JawkAssocArray` it passes the `AssocArray` and its raw values as before (a
  parameter declared as `AssocArray` now requires it). Its former role, inspecting an untyped
  variable without assigning it, moves to the new `@JawkIntrospect`: extensions that implement
  `typeof()`-like functions with `@JawkRawValue` must switch to `@JawkIntrospect`
  ([#649](https://github.com/jawkio/jawk/issues/649)).
- A Java `Map` returned by an extension function is now copied into an AWK array, as an injected
  map is: its keys follow AWK rules (`"1"` and `1` are the same element), and using the result as a
  scalar (`print f()`) now fails like any array instead of printing the map's Java text. Blank and
  untyped values now reach extensions as `""` instead of internal objects
  ([#649](https://github.com/jawkio/jawk/issues/649)).
- `strtonum()` of an untyped variable now makes it unassigned, as in gawk: `strtonum(u); print
  typeof(u)` printed `untyped` and now prints `unassigned`. Programs compiled with `-K` by earlier
  versions must be recompiled ([#649](https://github.com/jawkio/jawk/issues/649)).

## [v7.3.00](https://github.com/jawkio/jawk/releases/tag/v7.3.00) (2026-11-12)

- Strings nested in a `List` or `Map` injected as a variable (for example the cells of an injected
  table, `t[0][1]`) are now numeric strings (strnum), like input fields and top-level injected
  strings: they compare as numbers when they look like numbers, using the run's decimal
  separator, and `typeof()` reports `strnum`. They used to be plain strings that compared as
  text, so `l[0] > 9` with `l = ["10"]` printed `0` and now prints `1`
  ([#638](https://github.com/jawkio/jawk/issues/638)).
- Breaking change for Java embedders: a `Map` (or `AssocArray`) injected as a variable is now copied
  into a new AWK array, as a `List` already was. The script's writes, deletes and `split()` calls no
  longer reach the caller's map, and the caller's map is never modified (nested lists used to be
  replaced in it). Read-only maps such as `Map.of(...)` now work even when they hold lists, instead
  of failing with "Injected maps must be mutable". Keys follow AWK rules in the copy (`"1"` and `1`
  are the same element), and `for (k in arr)` follows the AWK array's order instead of the map's
  ([#638](https://github.com/jawkio/jawk/issues/638)).
- `--persist` (and `AVM.snapshotPersistentMemory()`) now saves globals holding input-derived values,
  such as fields, `split()` pieces or `-v` assignments, and restores them as numeric strings. It used
  to fail with `NotSerializableException: io.jawk.jrt.StrNum`
  ([#640](https://github.com/jawkio/jawk/issues/640)).

## [v7.2.00](https://github.com/jawkio/jawk/releases/tag/v7.2.00) (2026-11-12)

- New `AwkSink.printRecord(ofs, ors, ofmt, fields, record)` for Java embedders: a `print` without
  arguments to the default output, and a rule without an action, now pass the current fields `$1`
  to `$NF` to the sink. The default implementation prints `$0` as before, so existing sinks write
  the same output ([#635](https://github.com/jawkio/jawk/issues/635)).

## [v7.1.02](https://github.com/jawkio/jawk/releases/tag/v7.1.02) (2026-10-08)

- Backslashes in the replacement text of `sub()` and `gsub()` now follow gawk's documented rules
  instead of the POSIX ones: `\\` (the string written `"\\\\"` in the source) now produces `\\`
  where it previously produced `\`, `\\\&` produces `\&`, and `\\\\` produces `\\`. `\&` and `\\&`
  are unchanged. With `--posix`, the previous POSIX behavior is kept, as in mawk and One True Awk,
  and a program compiled with `--posix -K` keeps it when loaded with `-L` (the compiled program now
  records its mode, so programs compiled by earlier versions must be recompiled). `gensub()` is
  unchanged ([#614](https://github.com/jawkio/jawk/issues/614)).
- For Java embedders, `JRT.prepareReplacement()` is replaced by `JRT.prepareSubReplacement()`,
  which takes the POSIX switch, and `JRT.prepareGensubReplacement()`, which takes the highest
  capture group number ([#614](https://github.com/jawkio/jawk/issues/614)).
- In the replacement text of `sub()` and `gsub()`, a backslash followed by any character other
  than `&` or `\` is now kept literally, as in POSIX, gawk and mawk: `gsub(/'/, "'\\''")` on `'`
  now yields `'\''`. Previously the backslash was dropped (`'''`), and a `"\\$"` sequence or a
  replacement ending in a lone backslash made the substitution fail with a Java
  `IllegalArgumentException`. `gensub()` is unchanged: as in gawk, `\c` there still means a plain `c`
  ([#613](https://github.com/jawkio/jawk/issues/613)).

## [v7.1.01](https://github.com/jawkio/jawk/releases/tag/v7.1.01) (2026-08-25)

- A number compared against a string is now converted with the AWK number-to-string rule: a
  value exactly equal to an integer renders as that integer, anything else through `CONVFMT`.
  Previously the comparison used Java's `Object.toString()`, so `291` was compared as `"291.0"`
  and `104152956928` as `"1.04152956928E11"`, and a computed integer stopped comparing equal to
  its own digits. `x = "2" * 3; x == "6"` and `x ~ /^[0-9]+$/` were false and are now true; this
  affects `~`, `!~`, `==`, `!=`, `<`, `<=`, `>` and `>=` whenever one operand is a number and the
  other a string. Comparisons also honour a `CONVFMT` assigned by the script, which they did not
  before. Arithmetic on numeric literals only, and every other conversion of the same value —
  `print`, concatenation, `length()`, `sprintf`, `substr()`, `index()`, `match()`, `gsub()`,
  `split()` and array subscripts — were already correct and are unchanged
  ([#603](https://github.com/jawkio/jawk/issues/603)).
- The JSR 223 `ScriptEngineFactory` now reports the version of the Jawk that is running, the
  same one `jawk -V` prints, resolved from the jar metadata (`unknown` when Jawk runs from a
  plain class directory). Previously `getEngineVersion()`, and
  `getParameter(ScriptEngine.ENGINE_VERSION)` with it, returned the hard-coded string
  `3.3.06-SNAPSHOT`, frozen at the 3.x line and eleven releases behind, so hosts that logged
  or version-gated on it saw a Jawk that had long stopped shipping
  ([#598](https://github.com/jawkio/jawk/issues/598),
  [#599](https://github.com/jawkio/jawk/issues/599)).
- The JSR 223 `ScriptEngineFactory` now reports `POSIX` as the language version, naming the
  specification Jawk implements. Previously `getLanguageVersion()`, and
  `getParameter(ScriptEngine.LANGUAGE_VERSION)` with it, returned `1`, which corresponds to no
  AWK specification. Hosts that match on the literal `1` must match on `POSIX` instead
  ([#598](https://github.com/jawkio/jawk/issues/598),
  [#599](https://github.com/jawkio/jawk/issues/599)).
- New `JawkVersion` class in `io.jawk.util`: `JawkVersion.getVersion()` returns the version of
  the running Jawk, the single source the `-V` report and the JSR 223 engine version both read
  ([#598](https://github.com/jawkio/jawk/issues/598)).
- Every Jawk version report now reads Jawk's own Maven descriptor before the enclosing jar's
  `Implementation-Version`. A Jawk shaded into an application uber-jar shares that jar's
  manifest, so `-V` previously printed the host application's version instead of Jawk's; it now
  prints Jawk's. Reports from Jawk's own jars are unchanged, as both sources agree there
  ([#598](https://github.com/jawkio/jawk/issues/598)).

## [v7.1.00](https://github.com/jawkio/jawk/releases/tag/v7.1.00) (2026-08-20)

- The broken `stdin` extension has been removed, along with the `BlockObject` and
  `BlockManager` extension API it relied on. Its `StdinHasInput()` and `StdinBlock()`
  functions never reported a pending end of input, hanging every read loop that guarded
  its `StdinGetline()` calls, and no other AWK implementation provides these functions:
  scripts read standard input through the regular input loop, `getline`, or the
  `/dev/stdin` special filename instead. Previously `-l stdin` loaded the extension;
  it is now rejected with `Unknown extension 'stdin'`
  ([#592](https://github.com/jawkio/jawk/issues/592)).
- New `-V` / `--version` option: prints the Jawk version and the Java runtime that executes
  it, then exits with status 0. Like `-h`, it must be used by itself, and once the program
  text has been supplied it still flows to the AWK program through `ARGV`. Previously
  `--version` was rejected with `Unknown parameter` and exit status 1
  ([#590](https://github.com/jawkio/jawk/issues/590)).
- The usage printed by `-h` now names the command Jawk was invoked as: the `jawk` launchers
  written by the one-command installer pass their invocation name through the new
  `JAWK_PROGRAM_NAME` environment variable, and without that variable the usage keeps the
  `java -jar <jar>` form. Previously `jawk -h` always described a
  `java -jar jawk-standalone.jar` invocation the user never typed
  ([#591](https://github.com/jawkio/jawk/issues/591)).
- The `jawk` launcher installed by the one-command installer now honors the `JAWK_CLASSPATH`
  environment variable: when set, the launcher runs the CLI with the standalone jar and the
  given entries on the JVM class path, so custom [extension](extensions.html) jars can be
  loaded with `-l <fully.qualified.ClassName>`. Previously the launcher always used
  `java -jar`, which ignores every class path setting, and custom-classpath extensions
  required invoking `java -cp ... io.jawk.Cli` by hand
  ([#586](https://github.com/jawkio/jawk/issues/586)).
- Jawk can now be installed as a `jawk` executable with one command: `curl -fsSL
  https://jawk.io/get | sh` on Linux/macOS, `irm https://jawk.io/get.ps1 | iex` on Windows.
  The installed launcher locates a Java Runtime Environment (Java 8 or later) at run time and
  runs the standalone jar, and each GitHub release now also publishes a version-less
  `jawk-standalone.jar` alias with `.sha256` checksum files. Previously the versioned
  standalone jar had to be downloaded from the releases page by hand and invoked with
  `java -jar` ([#583](https://github.com/jawkio/jawk/issues/583)).
- The `next` statement is now accepted inside user-defined functions, as in gawk, mawk, and
  BWK awk: when the function is called from an input rule, `next` abandons the current record,
  unwinds the active function calls, and resumes the main input loop; when the function is
  called from a `BEGIN`, `END`, `BEGINFILE`, or `ENDFILE` rule, it is a fatal error at runtime,
  matching gawk. Previously any `next` inside a function was rejected at compile time with
  `SemanticException: cannot next; not within any input rules`. Direct uses in rules are
  unchanged ([#580](https://github.com/jawkio/jawk/issues/580)).
- The `--profile` function timing report now records a user-defined function call abandoned by
  `nextfile` as exited when `nextfile` unwinds it, with its actual duration. Previously each such
  call leaked an entry on the internal function timing stack (unbounded memory growth on long
  profiled runs), and the abandoned calls were either missing from the report or accounted with
  wildly wrong durations at program exit
  ([#557](https://github.com/jawkio/jawk/issues/557)).
- A conditional expression whose result feeds a further operation on a literal — shapes like
  `(v ? v : 24) * 2`, `-(v ? 5 : 24)`, or `$(v ? 1 : 2)` — now evaluates correctly under the
  default tuple optimization. Previously the peephole literal fold merged the false branch's
  literal with the operation at the branches' join point, so the true branch skipped the
  operation, produced the false branch's folded result (`(60 ? 60 : 24) * 2` yielded 48), and
  leaked a value onto the operand stack that displaced later `print` operands. Running with
  `-s`/`--no-optimize` was unaffected
  ([#578](https://github.com/jawkio/jawk/issues/578)).
- The CLI now accepts POSIX attached option-arguments for the value-taking short options:
  `-fprog.awk`, `-vx=1`, `-F:` (and the Jawk-specific `-L`, `-K`, `-l`) are equivalent to
  `-f prog.awk`, `-v x=1`, `-F :`, as in gawk, mawk, BWK awk, and goawk. Previously the glued
  form was rejected with `Unknown parameter`
  ([#574](https://github.com/jawkio/jawk/issues/574)).
- The children of `system(cmd)` and of a command input pipe (`"cmd" | getline`) now inherit
  Jawk's standard input when Jawk reads the standard input of the JVM (every CLI run), as POSIX
  requires and as gawk, mawk, and BWK awk behave: `echo hi | jawk 'BEGIN { "sort" | getline l;
  print l }'` prints `hi`, and terminal-aware commands such as `"stty size" | getline` can reach
  the controlling terminal. Previously the child's standard input was always closed, so stdin
  filters read nothing and `stty` failed with `Inappropriate ioctl for device`. Output pipes
  (`print | "cmd"`) are unchanged — the pipe itself remains the child's standard input — and
  embedded executions bound to a custom Java input stream keep the closed-stdin behavior, since
  a Java stream cannot be lent to another OS process
  ([#575](https://github.com/jawkio/jawk/issues/575)).
- An input-derived value whose text is a number surrounded by blanks — a record like `" 12 "`,
  a `getline var` result read from padded input, a `split()` piece under a non-default
  separator — is now recognized as a POSIX numeric string, so `$0 == 12` is true for the record
  `" 12 "`, as in gawk. Previously the blanks forced a string comparison. Text with internal
  blanks (`" 1 2 "`), trailing non-numeric text (`" 12x "`), or nothing but blanks is still not
  numeric, and string constants such as `x = " 12 "` still compare as strings
  ([#571](https://github.com/jawkio/jawk/issues/571)).
- A redirected `getline` now sets exactly the variables gawk documents for each form:
  `getline < file` and `cmd | getline` set `$0` and `NF` only, and `getline var < file` and
  `cmd | getline var` set `var` only. Previously every redirected form also advanced `NR` — so a
  side read shifted the record numbers of the whole main input — and took over `FILENAME`, and
  `getline var < file` clobbered `$0` while leaving `NF` describing the previous record. Note
  that for the pipe forms POSIX prescribes updating `NR`, but gawk documents and implements
  leaving it alone, and Jawk follows gawk
  ([#565](https://github.com/jawkio/jawk/issues/565)).
- `getline` from a file that cannot be opened, or a command that cannot be spawned, now returns
  `-1` with `ERRNO` carrying the gawk-style description (`No such file or directory`,
  `Is a directory`, ...), so the idiomatic `while ((getline line < f) > 0)` guard and probing for
  optional files work; the failed open is not cached, so a later `getline` from the same name
  retries it. Previously the underlying Java `IOException` aborted the whole script. A
  redirection name that evaluates to the empty string stays fatal, with gawk's message
  (`expression for `<' redirection has null string value`) instead of the Java exception
  ([#566](https://github.com/jawkio/jawk/issues/566)).
- A `getline` that reads nothing now leaves its target untouched, as POSIX requires: at end of
  input (return `0`) or on error (return `-1`), `getline < file` and `cmd | getline` no longer
  replace `$0` with the empty string and reset `NF` to 0, and the `var` forms — the redirected
  ones and the plain `getline var` at the end of the main input — no longer assign the empty
  string to the variable. As in gawk 4.0 and later, the subscript of an array target and the
  index of a field target are still evaluated on that path (so `getline a[++c] < f` advances
  `c`, and the reference creates the array element), only the assignment is skipped
  ([#569](https://github.com/jawkio/jawk/issues/569)).
- `getline` into a field — `getline $n < file`, `cmd | getline $n`, and the plain `getline $n` —
  now stores the record into that field, extending `NF` and rebuilding `$0` like any field
  assignment. Previously the field number was never emitted, so any of these forms corrupted the
  interpreter's operand stack and crashed the script as soon as a record was read
  ([#570](https://github.com/jawkio/jawk/issues/570)).
- On Windows, the filename `/dev/null` now designates the platform's null device (`NUL`) in
  redirections, in `getline`, and as an input operand, as gawk's Windows port does:
  `print > "/dev/null"` discards its output and creates no file, `getline < "/dev/null"` reports
  end of input (`0`), `close("/dev/null")` succeeds, and `awk '{ ... }' /dev/null` reads an empty
  input file. Previously the name was opened as a relative path: where a `dev` directory happened
  to exist on the current drive, a redirection created and truncated `dev\null` and kept the
  output that was meant to be discarded, and where it did not, the redirection was a fatal error
  and `getline` aborted the script. Only the name is translated, so `close()` still takes the
  spelling the script used, and the native Windows spelling `NUL` needs no translation — it is now
  accepted as an operand too, which the per-file input loop of `BEGINFILE`/`ENDFILE` used to
  report as a missing file. On POSIX platforms nothing changes: `/dev/null` is the device already
  ([#567](https://github.com/jawkio/jawk/issues/567)).
- The gawk special filenames `/dev/stdout`, `/dev/stderr`, `/dev/stdin` and their `/dev/fd/1`,
  `/dev/fd/2`, `/dev/fd/0` spellings are now recognized in redirections and in `getline`, and
  route to the streams the process already holds open: `print > "/dev/stdout"` writes to the
  standard output alongside unredirected `print`, `print > "/dev/stderr"` writes to the standard
  error alongside Jawk's own diagnostics (flushed per record), and `getline < "/dev/stdin"` reads
  the standard input. Previously each name was opened as a regular file, so an output redirection
  truncated it and wrote through an independent stream: with `2>log`, a script writing to
  `/dev/stderr` restarted at offset 0 of the log and clobbered what Jawk had written there (and
  vice versa). `>` and `>>` now behave identically on these names, since nothing is opened or
  truncated, and `close()` flushes the redirection and reports success without ever closing the
  underlying stream, so the name stays usable — closing a name no redirection is open on returns
  `-1`, as in gawk. Other `/dev/fd/N` names are still opened as ordinary files, an operand naming
  an input file is still opened as a regular file (use `-` for the standard input there), and
  sandbox mode still rejects every redirection, the special filenames included
  ([#556](https://github.com/jawkio/jawk/issues/556)).
- Arithmetic on integral operands is now computed in exact 64-bit integers when the result fits:
  `+`, `-`, `*`, an evenly-dividing `/`, `%`, unary `-` and `+`, `++`/`--`, and the corresponding
  compound assignments — on variables, array elements, and fields alike — keep all their digits
  beyond 2^53, and comparisons between two such values are exact as well. A compound assignment
  or `++`/`--` on an uninitialized variable, a missing array element, or a missing field starts
  from integer zero, so counters built that way stay exact. `print 9007199254740992 + 1` now prints `9007199254740993` (previously
  `9007199254740992`, which is also what gawk prints, as gawk computes in doubles unless run
  with `-M`). A result that overflows 64 bits still falls back to floating point
  (`print 9223372036854775806 + 2` prints `9223372036854775808`), and exponentiation and any
  operation with a fractional or string operand are unchanged. Integer results carry no negative
  zero: with `x = 0`, `1/-x` now prints `inf` (previously `-inf`). Programs precompiled with an
  earlier version are rejected and must be recompiled, since they may carry constants folded in
  floating point ([#537](https://github.com/jawkio/jawk/issues/537)).
- A field updated with a compound assignment or `++`/`--` now retains its numeric value, like a
  field assigned with `=` always did, instead of being replaced by its `CONVFMT` string, so
  repeated updates stay exact and `print $1` shows the full value. When `$0` is reconstituted,
  numeric field values are now converted with `CONVFMT`, as POSIX requires and gawk does:
  `{ $1 = 0.1 + 0.2; print }` prints `0.3 ...` (previously `0.30000000000000004 ...`, the raw
  Java rendering of the double) ([#537](https://github.com/jawkio/jawk/issues/537)).
- Array subscripts are now converted to their string key with the `CONVFMT` in effect at the
  moment the subscript is used, as POSIX requires and gawk does. Previously a single-dimension
  numeric subscript was stored as a number and converted lazily, so a later `CONVFMT` change
  retroactively altered existing keys: `a = 12.153; test[a] = "hi"; CONVFMT = "%.0f"` now keeps
  the key `12.153` when iterating with `for (i in test)` (previously the key became `12`). The
  same conversion now also applies to the key of the `in` operator and `delete`, so after the
  `CONVFMT` change above, `(12.153 in test)` is `0` because the lookup key converts to `12`.
  Integer subscripts within the signed 64-bit range are unaffected, and integral subscripts
  beyond that range now key as their exact digits like gawk: `a[2^63]` creates the key
  `9223372036854775808` (previously clamped to `9223372036854775807`). The "attempting to use
  an array in a scalar context" error for an array used as a subscript is now raised when the
  subscript is converted and reported on the line where the subscript starts (previously it was
  raised by the operation consuming the subscript and reported on the line of the enclosing
  array reference) ([#547](https://github.com/jawkio/jawk/issues/547)).
- Numeric constants with exponents (`2e3`, `1.5E-2`, `.5e+1`, ...) are now lexed as single
  numbers, as POSIX requires: `print 2e3` prints `2000` (previously the lexer stopped before the
  exponent, so `2e3` parsed as `2` concatenated with the uninitialized variable `e3` and printed
  `2`). As in gawk, an `e`/`E` not followed by a valid exponent is not part of the number:
  `1e` is the number `1` followed by the variable `e`
  ([#545](https://github.com/jawkio/jawk/issues/545)).
- String-to-number conversion keeps all the digits of long numeric strings instead of stopping
  after 26 characters: `s = sprintf("%d", 10^26); print s + 0` now prints
  `100000000000000004764729344` (previously `10000000000000000905969664`, a tenth of the value).
  Conversion now scans the leading numeric prefix rather than retrying progressively shorter
  prefixes, which also aligns two edge cases with gawk: number forms that only Java understands
  are no longer accepted (`"Infinity" + 0` and `"0x1p4" + 0` are `0`, previously infinity and
  `16`), while a complete *signed* infinity or NaN now converts, matched without regard to case
  (`"-inf" + 0` and `"-INF" + 0` are `-inf`, previously `0`; an unsigned `"inf"`, or a longer
  word such as `"-inform"`, remains `0`). Conversions that AWK already defined are unchanged, including
  numeric prefixes (`"25fix" + 0` is `25`), leading whitespace, and incomplete exponents
  (`"1e" + 0` is `1`) ([#545](https://github.com/jawkio/jawk/issues/545)).
- Numeric strings convert the same way wherever a whole number is expected, so `substr()`'s
  length argument now accepts every AWK number form: `substr("abcdefgh", 1, "1e1")` yields
  `abcdefgh` (previously `a`, because the length was parsed as an integer and silently truncated
  at the `e`). A length beyond the integer range yields the rest of the string instead of an
  empty one, and a padded length such as `" 3"` is honored
  ([#545](https://github.com/jawkio/jawk/issues/545)).
- An integer literal too large for a 64-bit integer is a floating-point constant, as in gawk,
  instead of aborting the run: `print 99999999999999999999999` prints `99999999999999991611392`
  (previously the parser failed with `NumberFormatException`)
  ([#545](https://github.com/jawkio/jawk/issues/545)).
- `printf` and `sprintf` are now implemented natively with POSIX AWK / gawk semantics instead of
  delegating to the Printf4J library, which emulated glibc's `printf()`
  ([#528](https://github.com/jawkio/jawk/issues/528)):
    - `%s` converts numeric values with AWK's number-to-string rules: integral values print
      without a fractional part (`printf "%s", i` after `i++` now prints `1`, not `1.0`), and
      non-integral values honor the script's current `CONVFMT` value.
    - `%c` prints the character for a numeric code point (`printf "%c", 65` prints `A`,
      previously `A` only for literal numbers, not for numeric strings or fields), or the first
      character of a string value.
    - Dynamic precision (`%.*f`) is now supported in addition to dynamic width (`%*d`), including
      negative values (negative width left-justifies, negative precision means no precision), as
      are gawk positional specifiers (`%2$s`) and the `'` grouping flag (`%'d`); mixing
      positional and sequential specifiers in one format string is a fatal error, as in gawk.
    - Out-of-range integer conversions follow gawk: negative values wrap to unsigned 64-bit for
      `%u`/`%o`/`%x`/`%X`, values beyond 64 bits print the full decimal expansion for `%d`/`%i`
      and fall back to `%g` notation for `%u`/`%o`/`%x`/`%X`.
    - NaN and infinities print as `nan`, `inf`, and `-inf` (previously Java's `NaN` /
      `Infinity`), in `print`, `printf`, and number-to-string conversions.
    - `%e`, `%f`, and `%g` round the exact binary value of the double, with halfway cases to
      even, like the C library used by gawk (`printf "%.0f", 2.5` prints `2`, previously `3`),
      and `%g` strips trailing zeros before padding (previously only when no padding applied).
      The same rounding applies to number-to-string conversions through `CONVFMT` and `OFMT`:
      with `CONVFMT="%.3f"`, `1.2345 ""` is `1.234` (previously `1.235`, from rounding the
      shortest decimal representation instead of the exact binary value, which is slightly
      below the halfway point) ([#546](https://github.com/jawkio/jawk/issues/546)).
    - `printf` with too few arguments is now a fatal error, as in gawk (previously the leftover
      specifiers were printed verbatim).
    - Unknown conversion specifiers (including `%n`, which Printf4J turned into a newline, and
      invalid length modifiers such as `ll` or `hh`) are printed verbatim without consuming an
      argument, as in gawk; the `h`, `j`, `l`, `L`, `t`, and `z` length modifiers are each
      accepted at most once and ignored.
- Integral values beyond the 64-bit range are no longer saturated to 2^63-1: `print 2^100` now
  prints the full decimal expansion `1267650600228229401496703205376` (previously
  `9223372036854775807`), and `int()` preserves such values
  ([#528](https://github.com/jawkio/jawk/issues/528)).
- New `JavaStringFormatAwkSink` for Java embedders: a sink whose `printf`/`sprintf` use Java's
  standard `String.format(...)` instead of AWK's formatting rules, giving scripts access to
  Java-only conversions such as `%,d` grouping and `%tY` date/time
  ([#528](https://github.com/jawkio/jawk/issues/528)).
- Breaking change for Java embedders: `AwkSink.printf(...)` now receives the script's current
  `CONVFMT` value as a parameter (between `ofmt` and `format`), just like it already received
  `OFMT`, and `AwkSink.sprintf(...)` now takes `CONVFMT` as its first parameter
  (`sprintf(convfmt, format, values...)`). Custom sinks must be updated to the new signatures;
  overriding `sprintf` still customizes both `printf` and `sprintf` output. The
  `org.metricshub:printf4j` dependency has been removed; its formatting logic now lives in
  `io.jawk.jrt.AwkPrintf` ([#528](https://github.com/jawkio/jawk/issues/528)).

## [v7.0.01](https://github.com/jawkio/jawk/releases/tag/v7.0.01) (2026-07-31)

- `print` outputs numeric-looking strings verbatim, as POSIX requires: `print "0100"` now prints
  `0100` (previously `100`), and input-derived values such as `$1` keep their original text.
  `OFMT` applies only when printing actual non-integral numbers, and `CONVFMT` governs
  number-to-string conversion everywhere else
  ([#529](https://github.com/jawkio/jawk/issues/529)).
- Range patterns (`begpat, endpat`) evaluate their conditions lazily: the end condition is not
  evaluated until the range has started, so conditions with side effects behave as in gawk and
  One True Awk ([#115](https://github.com/jawkio/jawk/issues/115)).
- `print (a), (b)` parses correctly: a single parenthesized expression followed by a comma
  continues the output list, a parenthesized group before `in` is a membership key, and
  `((i, j) in array)` is accepted as an expression
  ([#535](https://github.com/jawkio/jawk/issues/535)).

## [v7.0.00](https://github.com/jawkio/jawk/releases/tag/v7.0.00) (2026-07-30)

- The full set of gawk language extensions is now enabled by default: `BEGINFILE` / `ENDFILE`
  special rules, the `nextfile` statement, the `ERRNO` and `ARGIND` special variables,
  `@include`, `@namespace`, typed regexp literals (`@/re/`), indirect function calls (`@f()`),
  and gawk-compatible runtime array/scalar typing diagnostics.
- All gawk built-in functions are now implemented: `asort()`, `asorti()`, `typeof()`,
  `isarray()`, `mkbool()`, `gensub()`, `patsplit()`, `strtonum()`, `systime()`, `mktime()`,
  `strftime()`, `bindtextdomain()`, `dcgettext()`, `dcngettext()`, plus `SYMTAB`, `FUNCTAB`,
  and `PROCINFO["sorted_in"]`-controlled array traversal. As a consequence, these names are
  reserved by default and can no longer be used as variables (see
  [Compatibility](compatibility.html)).
- The new strict `--posix` mode disables all gawk extensions when you want the standard and
  nothing else.
- The CLI handles `--` and the `-` operand per POSIX, and passes unknown options through to the
  AWK script in `ARGV` once the program text has been supplied, which makes `#!` interpreter
  scripts work as in gawk.

## [v6.4.01](https://github.com/jawkio/jawk/releases/tag/v6.4.01) (2026-06-03)

- Input-derived values (fields, `getline` results, `split()` pieces) now follow POSIX
  "numeric string" (strnum) semantics: they compare numerically when both operands are numeric,
  and as strings otherwise, matching gawk and One True Awk.

## [v6.2.00](https://github.com/jawkio/jawk/releases/tag/v6.2.00) (2026-05-04)

- New persistent memory support: the `--persist <file>` CLI option (or the
  `JAWK_PERSISTENT_MEMORY` environment variable) saves user-defined global variables to a file
  and restores them on the next run, in the spirit of gawk's persistent memory feature.

## [v6.1.00](https://github.com/jawkio/jawk/releases/tag/v6.1.00) (2026-04-19)

- gawk-style arrays of arrays (`a[i][j]`) are now supported.
- New `--posix` CLI option.

## [v6.0.00](https://github.com/jawkio/jawk/releases/tag/v6.0.00) (2026-04-16)

- Breaking change for Java embedders: the project moved to [jawk.io](https://jawk.io), with new
  Maven coordinates and the `io.jawk` package (previously `org.metricshub.jawk`), and the Java
  API was overhauled (`AwkSink` for customized output, `InputSource` for structured input, and a
  purely behavioral `AwkSettings`).
- The `-r` CLI option, which disabled the trapping of Java's `IllegalFormatException` in `printf`
  and `sprintf`, was removed along with the output refactoring. It is no longer recognized as an
  option: before the program text it is rejected as an unknown option, and after it — like any
  unknown option once `-f` or `-L` has supplied the program — it ends option processing and reaches
  the script through `ARGV`, where it is taken for an input file name. (This entry was added in a
  later release: the removal was not recorded at the time.)
- Fixed `print` argument list parsing (argument continuation detection).

## [v5.0.00](https://github.com/jawkio/jawk/releases/tag/v5.0.00) (2025-11-04)

- Java embedding API changes only (`AssocArray` became a real `java.util.Map`, refined extension
  metadata APIs); no changes to AWK script behavior.

## [v4.1.00](https://github.com/jawkio/jawk/releases/tag/v4.1.00) (2025-09-29)

- Removed the deprecated Jawk-specific language extensions: the `_INTEGER`, `_DOUBLE`, and
  `_STRING` typecast keywords (and the `-y` CLI flag), and the `_sleep` and `_dump` keywords
  (and the `-x` CLI flag).
- Removed the logging framework: Jawk no longer emits SLF4J messages; runtime warnings go to
  standard error.
- Environment variables with non-numeric values no longer trigger spurious
  `NumberFormatException` log messages.

## [v4.0.01](https://github.com/jawkio/jawk/releases/tag/v4.0.01) (2025-08-08)

- Fixed field splitting with a regex `FS` producing leading or trailing separators, and a
  tokenizer regression, raising One True Awk test-suite compatibility from 94.2% to 97.8%.

## [v4.0.00](https://github.com/jawkio/jawk/releases/tag/v4.0.00) (2025-07-29)

A large conformance release aligning Jawk with [One True Awk](https://github.com/onetrueawk/awk):

- Statements and control flow: `getline` without an lvalue, `exit` code handling, early-exit
  logic, pattern negation, range (condition pair) evaluation, post-increment/decrement on
  uninitialized variables and on `$` fields, newlines in `for` loops, and `^=` (power
  assignment).
- Fields and records: dynamic field numbers (`$(expr)`), `NF` tracking, `FS` parsing on empty
  lines, `split()` return count and whitespace-regex handling, and `SUBSEP` handling.
- Output: ternary expressions inside `print`, `print` argument handling, pipe output handling
  and flushing, and `ORS` flushing.
- Values and arrays: numeric string validation via `BigDecimal`, numeric detection when printing
  fields, array iteration in insertion order, array deletion with numeric keys, and array
  comparison.
- `rand()` produces a deterministic sequence for a given `srand()` seed.

## [v3.3.05](https://github.com/jawkio/jawk/releases/tag/v3.3.05) (2025-04-03)

- Java embedders only: packages renamed from `org.sentrysoftware.jawk` to `org.metricshub.jawk`;
  no changes to AWK script behavior.

## [v3.3.04](https://github.com/jawkio/jawk/releases/tag/v3.3.04) (2025-02-13)

- Fixed `sub()` with dollar references, and `sub()` / `gsub()` with `&` references in the
  replacement string.

## [v3.3.03](https://github.com/jawkio/jawk/releases/tag/v3.3.03) (2024-08-29)

- Fixed `gsub()` on array elements.
- Removed the spurious SLF4J connection message from standard output.

## [v3.3.02](https://github.com/jawkio/jawk/releases/tag/v3.3.02) (2024-08-09)

- Fixed operator associativity: most operations are left-associative, exponentiation (`^`) is
  right-associative.

## [v3.3.01](https://github.com/jawkio/jawk/releases/tag/v3.3.01) (2024-08-09)

- `substr()` no longer fails on out-of-range arguments.
- Output redirection (`>`) is supported within `print` statements.
- Fixed the argument order in extension function calls.

## [v3.3.00](https://github.com/jawkio/jawk/releases/tag/v3.3.00) (2024-02-04)

- Fixed the evaluation order in string concatenation and in function argument lists.

## [v3.2.00](https://github.com/jawkio/jawk/releases/tag/v3.2.00) (2024-02-01)

- `exit NN` returns the proper exit code from `BEGIN` and main rules.
- Full support for the `ORS` special variable.
- Full support for range patterns (`/start/, /end/`).
- `NR` is updated even when the program has no main rule.

## [v3.1.02](https://github.com/jawkio/jawk/releases/tag/v3.1.02) (2024-01-18)

- `!x` on an uninitialized variable now correctly evaluates to true.

## [v3.1.01](https://github.com/jawkio/jawk/releases/tag/v3.1.01) (2024-01-17)

- Fixed escaping in regexp constants, notably octal sequences.
- Improved syntax error messages.

## [v3.1.00](https://github.com/jawkio/jawk/releases/tag/v3.1.00) (2024-01-17)

- Newlines are allowed after `&&`, `||`, `?`, `:`, and `,`.
- Unary plus (`+a`) is supported.
- Fixed precedence of ternary and concatenation expressions; parsing and lexing follow gawk
  precedence rules for all operators.
- Fixed parsing of escape sequences in regular expression constants.
- Jawk runs on Java 8 and later.

## [v3.0.00](https://github.com/jawkio/jawk/releases/tag/v3.0.00) (2023-12-14)

- `printf()` and `sprintf()` use the [Printf4J](https://github.com/metricshub/printf4j) library
  for C-style formatting.
- Java embedders: packages renamed from `org.jawk` to `org.sentrysoftware.jawk`; the library is
  licensed under LGPL and released on Maven Central.

## [v2.1.00 (beta)](https://github.com/jawkio/jawk/releases/tag/v2.1.00-SNAPSHOT7) (2023)

- Octal (`"\033"`) and hexadecimal (`"\x1B"`) escape sequences are supported in strings.

## See Also

- [Compatibility and Compliance](compatibility.html)
- [GitHub releases](https://github.com/jawkio/jawk/releases)
