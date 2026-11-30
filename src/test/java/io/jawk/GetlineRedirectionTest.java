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

import org.junit.Test;
import io.jawk.frontend.ast.ParserException;
import io.jawk.jrt.AwkRuntimeException;

/**
 * Tests for the redirected forms of {@code getline}: {@code getline [var] <
 * file} and {@code cmd | getline [var]}. Each form sets exactly the variables
 * gawk documents for it — the {@code $0} forms set {@code $0} and {@code NF},
 * the {@code var} forms set only the variable — and no redirected form touches
 * NR, FNR, or FILENAME. A {@code getline} that reads nothing, because the
 * source is exhausted (return 0) or cannot be opened (return -1), leaves its
 * target untouched, sets ERRNO on -1, and never aborts the script.
 */
public class GetlineRedirectionTest {

	@Test
	public void getlineVarFromFileSetsOnlyTheVariable() throws Exception {
		AwkTestSupport.awkTest("getline var < file leaves $0, NF, NR, FNR, and FILENAME alone")
				.script(
						"{ getline extra < \"{{other}}\";"
								+ " print NR, FNR, (FILENAME == \"{{main}}\"), NF, \"[\" $0 \"]\", extra }")
				.file("main", "from file\n")
				.file("other", "from other\n")
				.operand("{{main}}")
				.expectLines("1 1 1 2 [from file] from other")
				.runAndAssert();
	}

	@Test
	public void getlineIntoRecordFromFileSetsOnlyRecordAndNF() throws Exception {
		AwkTestSupport.awkTest("getline < file replaces $0 and NF but leaves NR, FNR, and FILENAME alone")
				.script("{ getline < \"{{other}}\";" + " print NR, FNR, (FILENAME == \"{{main}}\"), NF, \"[\" $0 \"]\" }")
				.file("main", "from file\n")
				.file("other", "one two three\n")
				.operand("{{main}}")
				.expectLines("1 1 1 3 [one two three]")
				.runAndAssert();
	}

	@Test
	public void getlineFromFileInBeginLeavesNrAndFilenameAlone() throws Exception {
		AwkTestSupport.awkTest("a redirected getline in BEGIN does not invent NR or FILENAME")
				.script("BEGIN { getline x < \"{{f}}\"; print NR, FNR, \"[\" FILENAME \"]\", \"[\" x \"]\" }")
				.file("f", "a b c\n")
				.expectLines("0 0 [] [a b c]")
				.runAndAssert();
	}

	@Test
	public void getlineVarFromFileYieldsAStringOfNumbersComparableAsNumber() throws Exception {
		AwkTestSupport.awkTest("a record read by getline var < file compares as a number, like main input")
				.script("BEGIN { getline x < \"{{f}}\"; print (x == 12), (x == \"12\") }")
				.file("f", "12\n")
				.expectLines("1 1")
				.runAndAssert();
	}

	@Test
	public void commandGetlineIntoRecordLeavesCountersAndFilenameAlone() throws Exception {
		// gawk documents cmd | getline as setting $0 and NF only: unlike the
		// POSIX table, NR is not advanced, and FILENAME is not touched either.
		AwkTestSupport.awkTest("cmd | getline sets $0 and NF but leaves NR, FNR, and FILENAME alone")
				.script("{ \"echo c1\" | getline;" + " print NR, FNR, (FILENAME == \"{{main}}\"), NF, \"[\" $0 \"]\" }")
				.file("main", "from file\n")
				.operand("{{main}}")
				.expectLines("1 1 1 1 [c1]")
				.runAndAssert();
	}

	@Test
	public void commandGetlineVarSetsOnlyTheVariable() throws Exception {
		AwkTestSupport.awkTest("cmd | getline var leaves $0, NF, NR, FNR, and FILENAME alone")
				.script("{ \"echo c1\" | getline x;" + " print NR, FNR, (FILENAME == \"{{main}}\"), NF, \"[\" $0 \"]\", x }")
				.file("main", "from file\n")
				.operand("{{main}}")
				.expectLines("1 1 1 2 [from file] c1")
				.runAndAssert();
	}

	@Test
	public void getlineIntoRecordAtEndOfInputLeavesRecordUntouched() throws Exception {
		AwkTestSupport.awkTest("getline < file returning 0 leaves $0 and NF as they were")
				.script("BEGIN { $0 = \"a b c\"; print (getline < \"{{empty}}\"), NF, \"[\" $0 \"]\" }")
				.file("empty", "")
				.expectLines("0 3 [a b c]")
				.runAndAssert();
	}

	@Test
	public void commandGetlineIntoRecordAtEndOfInputLeavesRecordUntouched() throws Exception {
		AwkTestSupport.awkTest("cmd | getline returning 0 leaves $0 and NF as they were")
				.script("BEGIN { $0 = \"a b c\"; print (\"exit 0\" | getline), NF, \"[\" $0 \"]\" }")
				.expectLines("0 3 [a b c]")
				.runAndAssert();
	}

	@Test
	public void getlineVarAtEndOfInputLeavesVariableUntouched() throws Exception {
		AwkTestSupport.awkTest("getline var < file returning 0 leaves the variable as it was")
				.script("BEGIN { x = \"keep\"; print (getline x < \"{{empty}}\"), \"[\" x \"]\" }")
				.file("empty", "")
				.expectLines("0 [keep]")
				.runAndAssert();
	}

	@Test
	public void commandGetlineVarAtEndOfInputLeavesVariableUntouched() throws Exception {
		AwkTestSupport.awkTest("cmd | getline var returning 0 leaves the variable as it was")
				.script("BEGIN { x = \"keep\"; print (\"exit 0\" | getline x), \"[\" x \"]\" }")
				.expectLines("0 [keep]")
				.runAndAssert();
	}

	@Test
	public void unredirectedGetlineVarAtEndOfInputLeavesVariableUntouched() throws Exception {
		AwkTestSupport.awkTest("a plain getline var at the end of the main input leaves the variable as it was")
				.script("{ x = \"keep\"; print (getline x), \"[\" x \"]\" }")
				.stdin("one\n")
				.expectLines("0 [keep]")
				.runAndAssert();
	}

	@Test
	public void getlineIntoFieldAtEndOfInputLeavesFieldsUntouched() throws Exception {
		AwkTestSupport.awkTest("getline $2 < file returning 0 leaves the fields as they were")
				.script("BEGIN { $0 = \"a b c\"; print (getline $2 < \"{{empty}}\"), NF, \"[\" $0 \"]\" }")
				.file("empty", "")
				.expectLines("0 3 [a b c]")
				.runAndAssert();
	}

	@Test
	public void getlineIntoArrayElementAtEndOfInputLeavesElementUntouched() throws Exception {
		AwkTestSupport.awkTest("getline arr[i] < file returning 0 leaves the element as it was")
				.script("BEGIN { a[1] = \"keep\"; print (getline a[1] < \"{{empty}}\"), \"[\" a[1] \"]\" }")
				.file("empty", "")
				.expectLines("0 [keep]")
				.runAndAssert();
	}

	@Test
	public void getlineIntoFieldFromFileAssignsTheField() throws Exception {
		AwkTestSupport.awkTest("getline $n < file stores the record into field n and rebuilds $0")
				.script("BEGIN { $0 = \"x y\"; print (getline $2 < \"{{f}}\"), NF, \"[\" $0 \"]\" }")
				.file("f", "o1\n")
				.expectLines("1 2 [x o1]")
				.runAndAssert();
	}

	@Test
	public void getlineIntoFieldBeyondNFExtendsTheRecord() throws Exception {
		AwkTestSupport.awkTest("getline $n < file past NF extends the record with empty fields, like $n = v")
				.script("BEGIN { $0 = \"x y\"; print (getline $5 < \"{{f}}\"), NF, \"[\" $0 \"]\" }")
				.file("f", "o1\n")
				.expectLines("1 5 [x y   o1]")
				.runAndAssert();
	}

	@Test
	public void commandGetlineIntoFieldAssignsTheField() throws Exception {
		AwkTestSupport.awkTest("cmd | getline $n stores the record into field n")
				.script("BEGIN { $0 = \"x y\"; print (\"echo piped\" | getline $2), NF, \"[\" $0 \"]\" }")
				.expectLines("1 2 [x piped]")
				.runAndAssert();
	}

	@Test
	public void unredirectedGetlineIntoFieldAssignsTheField() throws Exception {
		AwkTestSupport.awkTest("a plain getline $n reads the next main-input record into field n")
				.script("NR == 1 { r = (getline $1); print r, NF, \"[\" $0 \"]\" }")
				.stdin("a b\nc d\n")
				.expectLines("1 2 [c d b]")
				.runAndAssert();
	}

	@Test
	public void subscriptOfArrayTargetIsEvaluatedWhenNothingIsRead() throws Exception {
		// The gawk >= 4.0 dark corner its getline5 test pins: the subscript of
		// an array target runs even when getline reads nothing, and the mere
		// reference creates the element — but the read assigns it nothing.
		AwkTestSupport.awkTest("getline arr[++c] < file at end of input still evaluates ++c and creates the element")
				.script(
						"BEGIN { while ((getline a[++c] < \"{{one}}\") > 0) { }"
								+ " print c, length(a), (1 in a), (2 in a), \"[\" a[1] \"]\" }")
				.file("one", "r1\n")
				.expectLines("2 2 1 1 [r1]")
				.runAndAssert();
	}

	@Test
	public void fieldIndexOfFieldTargetIsEvaluatedWhenNothingIsRead() throws Exception {
		AwkTestSupport.awkTest("getline $(++n) < file at end of input still evaluates ++n and keeps the fields")
				.script("BEGIN { $0 = \"x y\"; n = 1;" + " print (getline $(++n) < \"{{empty}}\"), n, NF, \"[\" $0 \"]\" }")
				.file("empty", "")
				.expectLines("0 2 2 [x y]")
				.runAndAssert();
	}

	@Test
	public void negativeFieldTargetIsRejectedEvenWhenNothingIsRead() throws Exception {
		// gawk rejects the invalid field target whether or not a record was
		// available; the target reference is evaluated either way.
		AwkTestSupport.awkTest("getline $(-1) < file is fatal at end of input too")
				.script("BEGIN { r = (getline $(-1) < \"{{empty}}\"); print r }")
				.file("empty", "")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void emptyFileNameIsFatal() throws Exception {
		// gawk: fatal: expression for `<' redirection has null string value.
		// The empty name reports a fatal error rather than -1, so an unset
		// filename variable is not mistaken for a merely missing file.
		AwkTestSupport.awkTest("getline from an empty filename is a fatal error, as in gawk")
				.script("BEGIN { r = (getline x < \"\"); print r }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void emptyCommandIsFatal() throws Exception {
		// gawk: fatal: expression for `|' redirection has null string value.
		AwkTestSupport.awkTest("getline from an empty command is a fatal error, as in gawk")
				.script("BEGIN { r = (\"\" | getline x); print r }")
				.expectThrow(AwkRuntimeException.class)
				.runAndAssert();
	}

	@Test
	public void getlineFromMissingFileReturnsMinusOneAndSetsErrno() throws Exception {
		AwkTestSupport.awkTest("getline var from a missing file returns -1, sets ERRNO, and the script continues")
				.script(
						"BEGIN { $0 = \"a b c\"; x = \"keep\";" + " r = (getline x < (TEMPDIR \"/no-such-file.txt\"));"
								+ " print r, NF, \"[\" $0 \"]\", \"[\" x \"]\", \"[\" ERRNO \"]\";" + " print \"still running\" }")
				.withTempDir()
				.expectLines("-1 3 [a b c] [keep] [No such file or directory]", "still running")
				.runAndAssert();
	}

	@Test
	public void getlineIntoRecordFromMissingFileReturnsMinusOne() throws Exception {
		AwkTestSupport.awkTest("getline into $0 from a missing file returns -1 and leaves the record alone")
				.script("BEGIN { $0 = \"a b c\";" + " print (getline < (TEMPDIR \"/no-such-file.txt\")), NF, \"[\" $0 \"]\" }")
				.withTempDir()
				.expectLines("-1 3 [a b c]")
				.runAndAssert();
	}

	@Test
	public void getlineFromDirectoryReturnsMinusOneWithIsADirectory() throws Exception {
		AwkTestSupport.awkTest("getline from a directory returns -1 with the gawk ERRNO description")
				.script("BEGIN { r = (getline x < TEMPDIR);" + " print r, \"[\" ERRNO \"]\" }")
				.withTempDir()
				.expectLines("-1 [Is a directory]")
				.runAndAssert();
	}

	@Test
	public void getlineAtEndOfInputLeavesErrnoAlone() throws Exception {
		AwkTestSupport.awkTest("a getline that merely reaches end of input does not set ERRNO")
				.script("BEGIN { print (getline < \"{{empty}}\"), \"[\" ERRNO \"]\" }")
				.file("empty", "")
				.expectLines("0 []")
				.runAndAssert();
	}

	@Test
	public void failedOpenIsRetriedOnceTheFileAppears() throws Exception {
		// gawk does not cache a failed open: the same getline succeeds once the
		// file exists.
		AwkTestSupport.awkTest("a getline that failed to open retries instead of reporting -1 forever")
				.script(
						"BEGIN { f = (TEMPDIR \"/late.txt\");" + " r1 = (getline x < f);" + " print \"created\" > f; close(f);"
								+ " r2 = (getline x < f);" + " print r1, r2, \"[\" x \"]\" }")
				.withTempDir()
				.expectLines("-1 1 [created]")
				.runAndAssert();
	}

	@Test
	public void commandGetlineIsFollowedByAComparison() throws Exception {
		// The expected results of the tests on the grouping of getline below are
		// those of gawk 5.2.1 and mawk 1.3.4, which agree, except where a test says
		// "as in gawk"
		AwkTestSupport.awkTest("while (cmd | getline var > 0) compares the result of getline")
				.script("BEGIN { while (\"echo hi\" | getline x > 0) n++; print n, x }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("while (cmd | getline > 0) compares the result of getline")
				.script("BEGIN { while (\"echo hi\" | getline > 0) n++; print n, $0 }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("if (cmd | getline var > 0) compares the result of getline")
				.script("BEGIN { if (\"echo hi\" | getline x > 0) print \"ok\", x }")
				.expectLines("ok hi")
				.runAndAssert();
		AwkTestSupport.awkTest("for (; cmd | getline var > 0; ) compares the result of getline")
				.script("BEGIN { for (; \"echo hi\" | getline x > 0; ) n++; print n, x }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var == 1 compares the result of getline")
				.script("BEGIN { r = \"echo hi\" | getline x == 1; print r, x }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var != 1 compares the result of getline")
				.script("BEGIN { r = \"echo hi\" | getline x != 1; print r, x }")
				.expectLines("0 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var <= 0 compares the result of getline")
				.script("BEGIN { r = \"echo hi\" | getline x <= 0; print r, x }")
				.expectLines("0 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var >= 1 compares the result of getline")
				.script("BEGIN { r = \"echo hi\" | getline x >= 1; print r, x }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var < 0 is a comparison, not a redirection")
				.script("BEGIN { r = \"echo hi\" | getline x < 0; print r, x }")
				.expectLines("0 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var < 5 is a comparison, not a redirection")
				.script("BEGIN { r = \"echo hi\" | getline x < 5; print r, x }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var > 0 is the left operand of &&")
				.script("BEGIN { c = \"echo 3\"; if (c | getline n > 0 && n > 2) print \"big\" }")
				.expectLines("big")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var > 0 is the condition of a ternary")
				.script("BEGIN { c = \"echo 3\"; x = c | getline n > 0 ? \"yes\" : \"no\"; print x, n }")
				.expectLines("yes 3")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var > 0 is a pattern")
				.script("\"echo hi\" | getline x > 0 { print x, $0 }")
				.stdin("a b c\n")
				.expectLines("hi a b c")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized cmd | getline var is still compared")
				.script("BEGIN { while ((\"echo hi\" | getline x) > 0) n++; print n, x }")
				.expectLines("1 hi")
				.runAndAssert();
	}

	@Test
	public void commandGetlineIsFollowedByArithmetic() throws Exception {
		AwkTestSupport.awkTest("cmd | getline var + 1 adds to the result of getline")
				.script("BEGIN { r = \"echo hi\" | getline x + 1; print r, x }")
				.expectLines("2 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline + 1 adds to the result of getline")
				.script("BEGIN { r = \"echo hi\" | getline + 1; print r, $0 }")
				.expectLines("2 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var - 1 subtracts from the result of getline")
				.script("BEGIN { r = \"echo hi\" | getline x - 1; print r, x }")
				.expectLines("0 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var * 5 multiplies the result of getline")
				.script("BEGIN { r = \"echo hi\" | getline x * 5; print r, x }")
				.expectLines("5 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var / 2 divides the result of getline")
				.script("BEGIN { r = \"echo 5\" | getline x / 2; print r, x }")
				.expectLines("0.5 5")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var % 2 takes the modulo of the result of getline")
				.script("BEGIN { r = \"echo 5\" | getline x % 2; print r, x }")
				.expectLines("1 5")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var ^ 2 raises the result of getline")
				.script("BEGIN { r = \"echo hi\" | getline x ^ 2 + 1; print r, x }")
				.expectLines("2 hi")
				.runAndAssert();
	}

	@Test
	public void commandGetlineIsFollowedByAConcatenation() throws Exception {
		AwkTestSupport.awkTest("cmd | getline var is concatenated with a string")
				.script("BEGIN { r = \"echo hi\" | getline x \"a\"; print r, x }")
				.expectLines("1a hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline is concatenated with a string")
				.script("BEGIN { r = \"echo hi\" | getline \"a\"; print r, $0 }")
				.expectLines("1a hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var is concatenated with several strings")
				.script("BEGIN { r = \"echo hi\" | getline x \"a\" \"b\"; print r, x }")
				.expectLines("1ab hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var is concatenated with a negated operand")
				.script("BEGIN { r = \"echo hi\" | getline x !0; print r, x }")
				.expectLines("11 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var is concatenated with a sum")
				.script("BEGIN { r = \"echo hi\" | getline x 1 + 1; print r, x }")
				.expectLines("12 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline into an array element is concatenated")
				.script("BEGIN { r = \"echo hi\" | getline a[\"k\"] \"z\"; print r, a[\"k\"] }")
				.expectLines("1z hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var is concatenated with another getline")
				.script("BEGIN { r = \"echo hi\" | getline x getline y; print r, x, y }")
				.stdin("a b c\n")
				.expectLines("11 hi a b c")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation after cmd | getline var is compared")
				.script("BEGIN { r = \"echo hi\" | getline x \"a\" == \"1a\"; print r, x }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation after cmd | getline var is compared in a condition")
				.script("BEGIN { if (\"echo hi\" | getline x \"\" == \"1\") print \"ok\", x }")
				.expectLines("ok hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var is concatenated in a parenthesized print")
				.script("BEGIN { print(\"echo hi\" | getline x \"a\"); print x }")
				.expectLines("1a", "hi")
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var is concatenated in a function argument")
				.script("BEGIN { print length(\"echo hi\" | getline x \"aa\"), x }")
				.expectLines("3 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized cmd | getline var is still concatenated")
				.script("BEGIN { print (\"echo hi\" | getline x) \"a\", x }")
				.expectLines("1a hi")
				.runAndAssert();
	}

	@Test
	public void commandOfCommandGetlineIsTheWholeConcatenationOnItsLeft() throws Exception {
		AwkTestSupport.awkTest("The command is a concatenation of strings, as in gawk")
				.script("BEGIN { r = \"echo \" \"hi\" | getline x; print r, x }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("The command is a concatenation with a variable, as in gawk")
				.script("BEGIN { c = \"echo\"; r = c \" hi\" | getline x; print r, x }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("A comparison is not part of the command")
				.script("BEGIN { r = 1 == \"echo hi\" | getline x; print r, x }")
				.expectLines("1 hi")
				.runAndAssert();
		AwkTestSupport.awkTest("A comma does not follow cmd | getline var")
				.script("BEGIN { r = \"echo hi\" | getline x, y = 2; print r }")
				.expectThrow(ParserException.class)
				.runAndAssert();
		AwkTestSupport.awkTest("cmd | getline var++ is not an increment of the variable")
				.script("BEGIN { r = \"echo hi\" | getline x++; print r, x }")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void getlineFileNameEndsBeforeAConcatenation() throws Exception {
		AwkTestSupport.awkTest("getline < file \"B\" concatenates the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" \"B\"; print x, $0 }")
				.file("f", "L1\nL2\n")
				.expectLines("1B L1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline var < file \"B\" concatenates the result of getline")
				.script("BEGIN { x = getline line < \"{{f}}\" \"B\"; print x, line }")
				.file("f", "L1\nL2\n")
				.expectLines("1B L1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < \"file\" \".txt\" reads the first part only")
				.script("BEGIN { x = getline < \"no-such-file\" \".txt\"; print x }")
				.expectLines("-1.txt")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file is concatenated with several operands")
				.script("BEGIN { x = getline < \"{{f}}\" 2 3; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("123")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file is concatenated with a negated operand")
				.script("BEGIN { x = getline < \"{{f}}\" !0; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("11")
				.runAndAssert();
		AwkTestSupport.awkTest("getline var < file is concatenated with the variable just read")
				.script("BEGIN { x = getline line < \"{{f}}\" line; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1L1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file is concatenated on both sides")
				.script("BEGIN { x = \"A\" getline < \"{{f}}\" \"B\"; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("A1B")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file is added, then concatenated")
				.script("BEGIN { x = 2 + getline < \"{{f}}\" \"B\"; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("3B")
				.runAndAssert();
		AwkTestSupport.awkTest("getline var < file is concatenated with another getline var < file")
				.script("BEGIN { f = \"{{f}}\"; getline a < f getline b < f; print a b }")
				.file("f", "L1\nL2\n")
				.expectLines("L1L2")
				.runAndAssert();
		AwkTestSupport.awkTest("The file name is an array element, not the concatenation that follows")
				.script("BEGIN { a[\"k\"] = \"{{f}}\"; x = getline line < a[\"k\"] \"B\"; print x, line }")
				.file("f", "L1\nL2\n")
				.expectLines("1B L1")
				.runAndAssert();
		AwkTestSupport.awkTest("The file name is a function call, not the concatenation that follows")
				.script("function f() { return \"{{f}}\" } BEGIN { x = getline line < f() \"B\"; print x, line }")
				.file("f", "L1\nL2\n")
				.expectLines("1B L1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file \"B\" is concatenated in a print")
				.script("BEGIN { print getline < \"{{f}}\" \"B\" }")
				.file("f", "L1\nL2\n")
				.expectLines("1B")
				.runAndAssert();
		AwkTestSupport.awkTest("getline var < file \"B\" is concatenated in a parenthesized print")
				.script("BEGIN { print(getline line < \"{{f}}\" \"B\") }")
				.file("f", "L1\nL2\n")
				.expectLines("1B")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file \"BB\" is concatenated in a function argument")
				.script("BEGIN { print length(getline < \"{{f}}\" \"BB\") }")
				.file("f", "L1\nL2\n")
				.expectLines("3")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized file name is still a concatenation")
				.script("BEGIN { f = \"{{f}}\"; x = getline line < (f \"\"); print x, line }")
				.file("f", "L1\nL2\n")
				.expectLines("1 L1")
				.runAndAssert();
	}

	@Test
	public void getlineFileNameEndsBeforeAComparison() throws Exception {
		AwkTestSupport.awkTest("getline < file == 1 compares the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" == 1; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file != 1 compares the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" != 1; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file > 0 compares the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" > 0; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file >= 2 compares the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" >= 2; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file < 5 compares the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" < 5; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file ~ 1 matches the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" ~ 1; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file in a tests the result of getline")
				.script("BEGIN { a[1]; x = getline < \"{{f}}\" in a; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file && 0 tests the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" && 0; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file || 0 tests the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" || 0; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file ? : tests the result of getline")
				.script("BEGIN { x = getline < \"{{f}}\" ? \"y\" : \"n\"; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("y")
				.runAndAssert();
		AwkTestSupport.awkTest("getline var < file > 0 ? : tests the comparison")
				.script("BEGIN { x = getline line < \"{{f}}\" > 0 ? \"yes\" : \"no\"; print x, line }")
				.file("f", "L1\nL2\n")
				.expectLines("yes L1")
				.runAndAssert();
		AwkTestSupport.awkTest("if (getline var < file > 0) reads the file")
				.script("BEGIN { if (getline line < \"{{f}}\" > 0) print \"ok\", line }")
				.file("f", "L1\nL2\n")
				.expectLines("ok L1")
				.runAndAssert();
		AwkTestSupport.awkTest("while (getline var < file > 0) reads every line of the file")
				.script("BEGIN { while (getline line < \"{{f}}\" > 0 && n < 5) n++; print n, line }")
				.file("f", "L1\nL2\n")
				.expectLines("2 L2")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation after getline < file is compared")
				.script("BEGIN { x = getline < \"{{f}}\" 1 == 11; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("The concatenation before getline < file is compared")
				.script("BEGIN { x = \"1\" getline < \"{{f}}\" == 11; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("A parenthesized getline var < file is still compared")
				.script("BEGIN { while ((getline line < \"{{f}}\") > 0) n++; print n, line }")
				.file("f", "L1\nL2\n")
				.expectLines("2 L2")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file is still the right operand of a comparison")
				.script("BEGIN { x = 1 == getline < \"{{f}}\"; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("1")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file is still negated")
				.script("BEGIN { x = !getline < \"{{f}}\"; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("0")
				.runAndAssert();
		AwkTestSupport.awkTest("getline < file is still multiplied")
				.script("BEGIN { x = 2 * getline < \"{{f}}\"; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("2")
				.runAndAssert();
		AwkTestSupport.awkTest("A comma does not follow getline < file")
				.script("BEGIN { x = getline < \"{{f}}\", y = 2; print x, y }")
				.file("f", "L1\nL2\n")
				.expectThrow(ParserException.class)
				.runAndAssert();
	}

	@Test
	public void getlineFileNameKeepsTheArithmeticThatFollows() throws Exception {
		// As in gawk, where the file name is the sum: the file "1" does not exist.
		// mawk ends the name before the + and gives 2.
		AwkTestSupport.awkTest("getline < file + 1 reads the file named by the sum, as in gawk")
				.script("BEGIN { x = getline < \"{{f}}\" + 1; print x }")
				.file("f", "L1\nL2\n")
				.expectLines("-1")
				.runAndAssert();
	}
}
