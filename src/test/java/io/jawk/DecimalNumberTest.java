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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.jawk.backend.AVM;
import io.jawk.ext.AbstractExtension;
import io.jawk.ext.annotations.JawkAssocArray;
import io.jawk.ext.annotations.JawkFunction;
import io.jawk.ext.annotations.JawkRawValue;
import io.jawk.jrt.AwkDecimal;
import io.jawk.jrt.AwkSink;
import io.jawk.jrt.InputSource;
import io.jawk.util.AwkSettings;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/**
 * Exact decimal numbers, in scripts and at the border with Java code.
 */
public class DecimalNumberTest {

	private static final InputSource NO_INPUT = new InputSource() {

		@Override
		public boolean nextRecord() {
			return false;
		}

		@Override
		public String getRecordText() {
			return null;
		}

		@Override
		public List<String> getFields() {
			return null;
		}

		@Override
		public boolean isFromFilenameList() {
			return false;
		}
	};

	private static void check(String script, String... lines) throws Exception {
		AwkTestSupport.awkTest(script).script(script).expectLines(lines).runAndAssert();
	}

	@Test
	public void decimalArithmeticIsExact() throws Exception {
		check(
				"BEGIN { print 0.1 + 0.2 == 0.3, 0.3 - 0.1 == 0.2, 1.1 * 3 == 3.3, 1 - 0.9 == 0.1, 1.1 ^ 2 == 1.21, 10 ^ -2 == 0.01 }",
				"1 1 1 1 1 1");
		check("BEGIN { print 5.5 % 0.1, -5.5 % 2, int(0.3 / 0.1), int(-2.9), int(4.35 * 100) }", "0 -1.5 3 -2 435");
		check("BEGIN { for (i = 0; i < 100000; i++) s += 0.1; print s, s == 10000 }", "10000 1");
		check("BEGIN { x = 0.1; x += 0.2; x *= 10; print x == 3, x++, x; y = 0.5; y--; print y, -y }", "1 3 4", "-0.5 0.5");
	}

	@Test
	public void variablesAndLiteralsComputeAlike() throws Exception {
		// The first line may be folded at compile time, not the second one
		check(
				"BEGIN { print 0.1 + 0.2 == 0.3, 1 / 8 == 0.125, 2.50 * 2;"
						+ " a = 0.1; b = 0.2; c = 1; d = 8; e = 2.50; print a + b == 0.3, c / d == 0.125, e * 2 }",
				"1 1 5",
				"1 1 5");
	}

	@Test
	public void quotientsAreExactOrTheClosestDoubles() throws Exception {
		check(
				"BEGIN { print 1 / 10 + 2 / 10 == 3 / 10, (1 / 3) * 3 == 1, 7 / 1000 == 0.007, 1 / 0.1, 1 / 3 == 0.333333333333333 }",
				"1 1 1 10 0");
		check(
				"BEGIN { for (n = 1; n < 1000; n++) { x = n / 1000; if (x * 1000 != n || (x \"\") + 0 != x) bad++ } print bad + 0 }",
				"0");
	}

	@Test
	public void otherResultsAreDoubles() throws Exception {
		check("BEGIN { printf \"%.17g %.17g\\n\", sqrt(0.01) + 0.2, 1 / 3 }", "0.30000000000000004 0.33333333333333331");
		check(
				"BEGIN { x = 0.1234567891; y = x * x; print y, x ^ 0.5; printf \"%g %g\\n\", 1e300 * 1.5, 1e-300 / 2 }",
				"0.0152416 0.351364",
				"1.5e+300 5e-301");
		check(
				"BEGIN { print 9223372036854775807 + 0.5, 0.5 + 2 ^ 70, 1.5 * 10 ^ 18 }",
				"9223372036854775808 1180591620717411303424 1500000000000000000");
	}

	@Test
	public void numbersPrintTheirOwnDigits() throws Exception {
		check(
				"BEGIN { print 1.10, 0.1 + 0.2, 1e-3, 3.0, 1e3, 1234567.891, .5, 100000000.5 * 2 }",
				"1.1 0.3 0.001 3 1000 1.23457e+06 0.5 200000001");
		check(
				"BEGIN { OFMT = \"%.2f\"; CONVFMT = \"%.3f\"; x = 2.0625; print x; print x \"\"; print x + 0.9375 }",
				"2.06",
				"2.062",
				"3");
		check(
				"BEGIN { printf \"%.17f %.1f %.1f %.2f %e %g %d %x %5.1f|%s\\n\", 0.1, 0.15, 0.25, 1.005, 0.1, 0.1, 2.9, 255.5, 2.25, 0.30 }",
				"0.10000000000000000 0.2 0.2 1.00 1.000000e-01 0.1 2 ff   2.2|0.3");
	}

	@Test
	public void inputIsExact() throws Exception {
		AwkTestSupport.awkTest("Amounts sum up exactly")
				.script("{ s += $1; if ($1 == 0.10) n++ } END { print s == 0.6, s, n; print $1 - 0.3 == 0, $1 }")
				.stdin("0.1\n+.20\n0.30\n")
				.expectLines("1 0.6 1", "1 0.30")
				.runAndAssert();
	}

	@Test
	public void conditionsSubscriptsAndSorting() throws Exception {
		check(
				"BEGIN { print (0.0 ? \"t\" : \"f\"), (0.1 - 0.1 ? \"t\" : \"f\"), (0.01 ? \"t\" : \"f\"), !0.5 }",
				"f f t 0");
		check(
				"BEGIN { a[0.1 + 0.2] = \"x\"; a[1.5 * 2] = \"y\"; print a[0.3], a[\"0.3\"], a[3], a[\"3\"], (3.0 in a), length(a) }",
				"x x y y 1 2");
		check(
				"BEGIN { a[1] = 0.3; a[2] = 1 / 3; a[3] = 0.25; a[4] = 2 ^ 70; a[5] = -0.5; a[6] = 1; n = asort(a); for (i = 1; i <= n; i++) printf \"%s \", a[i]; print \"\" }",
				"-0.5 0.25 0.3 0.333333 1 1180591620717411303424 ");
		check(
				"BEGIN { print typeof(0.5), typeof(0.1 + 0.2), substr(\"hello\", 2.0, 2), length(0.10) }",
				"number number el 3");
	}

	@Test
	public void decimalsKeepTheirPlaceInSymtab() throws Exception {
		check("BEGIN { x = 0.1; SYMTAB[\"x\"] += 0.2; print x == 0.3, SYMTAB[\"x\"] == 0.3 }", "1 1");
	}

	@Test
	public void aZeroOfAnyKindKeepsASumExact() throws Exception {
		AwkTestSupport.awkTest("An input of -0.00 does not make a sum inexact")
				.script("{ s += $1; t += -$1 } END { print s == 0, t == 0, 0.7 + mkbool(0) + 0.1 == 0.8 }")
				.stdin("0.10\n-0.00\n0\n0.20\n-0.30\n")
				.expectLines("1 1 1")
				.runAndAssert();
	}

	@Test
	public void numbersBeyondDoublesPrintAsIntegers() throws Exception {
		check(
				"BEGIN { x = 1234567890123456789 * 0.1; print x; a[x]; a[x + 1]; print length(a) }",
				"123456789012345679",
				"2");
		// So do those whose fraction is too small for a double
		check(
				"BEGIN { print 4500000.7 * 1073741824, 4503599627370497.25, 4503599627370495.5; x = 4503599627370497.3; a[x]; a[x + 1]; print length(a) }",
				"4831838959619277 4503599627370497 4.5036e+15",
				"2");
	}

	@Test
	public void literalsAreTheNumbersOfTheirText() throws Exception {
		AwkTestSupport.awkTest("A literal next to an integer is not this integer")
				.script("{ print int(0.99999999999999999), int($1), 1.00000000000000001 == 1, $2 == 1, 2.0 == 2 }")
				.stdin("0.99999999999999999 1.00000000000000001\n")
				.expectLines("0 0 0 0 1")
				.runAndAssert();
	}

	@Test
	public void functionsOfJawkReceiveTheExactNumber() throws Exception {
		check(
				"BEGIN { CONVFMT = \"%.2f\"; x = 2.675; print x \"\", gensub(/z/, \"\", 1, x), toupper(x);"
						+ " x = 1234567890.12345678; print strtonum(x) == x; y = sqrt(0.01); print strtonum(y) * 3 == y * 3; a[1] = x; asort(a); print a[1] == x }",
				"2.68 2.68 2.68",
				"1",
				"1",
				"1");
	}

	@Test
	public void barePrintIsPrintOfTheRecord() throws Exception {
		check("BEGIN { OFMT = \"%.1f\"; $0 = 0.15; print; print $0 }", "0.2", "0.2");
	}

	@Test
	public void sprintfDoesNotDependOnTheSink() throws Exception {
		String expression = "sprintf(\"%.1f %.17f %d\", 0.15, 0.1, 9007199254740993.0)";
		assertEquals("0.2 0.10000000000000000 9007199254740993", new Awk().eval(expression));
		StringBuilder results = new StringBuilder();
		new Awk().script("BEGIN { print " + expression + " }").execute(new TypesSink() {
			@Override
			public void print(String ofs, String ors, String ofmt, Object... values) {
				results.append(values[0]);
			}
		});
		assertEquals("0.2 0.10000000000000000 9007199254740993", results.toString());
	}

	@Test
	public void sinksFormatNumbersAsTheScriptDoes() throws Exception {
		StringBuilder results = new StringBuilder();
		new Awk().script(
				"BEGIN { OFMT = \"%.1f\"; printf \"%.1f %.2f\", 0.15, 2.675; print sprintf(\"%.1f %.2f\", 0.15, 2.675); print 0.15, 7;"
						+ " print sprintf(\"%.17f\", sqrt(0.01)) }")
				.execute(new TypesSink() {
					@Override
					public void print(String ofs, String ors, String ofmt, Object... values) {
						for (Object value : values) {
							results.append(formatPrintArgument(value, ofmt)).append('|');
						}
					}

					@Override
					public void printf(String ofs, String ors, String ofmt, String convfmt, String format, Object... values) {
						results.append(sprintf(convfmt, format, values)).append('|');
					}
				});
		assertEquals("0.2 2.68|0.2 2.68|0.2|7|0.10000000000000001|", results.toString());
	}

	/** A sink of the host application, which writes as those of Jawk do. */
	private static class TextSink extends AwkSink {

		protected final StringBuilder text = new StringBuilder();

		@Override
		public void print(String ofs, String ors, String ofmt, Object... values) {
			for (int i = 0; i < values.length; i++) {
				text.append(i == 0 ? "" : ofs).append(formatPrintArgument(values[i], ofmt));
			}
			text.append(ors);
		}

		@Override
		public void printf(String ofs, String ors, String ofmt, String convfmt, String format, Object... values) {
			text.append(sprintf(convfmt, format, values));
		}
	}

	@Test
	public void sinksTellDoublesFromDecimals() throws Exception {
		String script = "BEGIN { printf \"%.17f %.1f %.1f %s\\n\", sqrt(0.01), sqrt(0.0225), 0.15, 1 / 3; OFMT = \"%.17f\";"
				+ " print sqrt(0.01), 0.1, 1 / 3; $0 = sqrt(0.01); print; print $0; $0 = 0.1; print; print $0 }";
		TextSink sink = new TextSink();
		new Awk().script(script).execute(sink);
		assertEquals(new Awk().script(script).execute(), sink.text.toString());
		assertTrue(
				sink.text.toString(),
				sink.text.toString()
						.startsWith("0.10000000000000001 0.1 0.2 0.333333\n0.10000000000000001 0.10000000000000000 "));

		TextSink fieldsSink = new TextSink() {
			@Override
			public void printRecord(String ofs, String ors, String ofmt, List<Object> fields, Object record) {
				for (Object field : fields) {
					text.append(formatPrintArgument(field, ofmt)).append('|');
				}
			}
		};
		new Awk().script("{ OFMT = \"%.17f\"; $2 = sqrt(0.01); $3 = 0.1; print }").input("a b c").execute(fieldsSink);
		assertEquals("a|0.10000000000000001|0.10000000000000000|", fieldsSink.text.toString());

		TextSink collectingSink = new TextSink() {
			@Override
			public void printRecord(String ofs, String ors, String ofmt, List<Object> fields, Object record) {
				text.append(sprintf(ofmt, "%.17f %.1f %.1f %.17f|", fields.toArray()));
			}
		};
		new Awk()
				.script("{ $1 = sqrt(0.01); $2 = sqrt(0.0225); $3 = 0.15; $4 = 0.1; print; $1 = 0.1; $4 = sqrt(0.01); print }")
				.input("a")
				.execute(collectingSink);
		assertEquals(
				"0.10000000000000001 0.1 0.2 0.10000000000000000|0.10000000000000000 0.1 0.2 0.10000000000000001|",
				collectingSink.text.toString());
	}

	@Test
	public void evalReturnsDoubles() throws Exception {
		Awk awk = new Awk();
		assertEquals(0.3, awk.eval("0.1 + 0.2"));
		assertEquals(2.5, awk.eval("5 / 2"));
		assertEquals(2L, awk.eval("0.5 * 4"));
		assertEquals(0.1, awk.compileExpression("0.10").getConstantValue());
		// A double beyond 2^53 has no fractional part
		assertEquals(9007199254740994L, awk.eval("9007199254740993.5"));
		assertEquals(876528000061728394L, awk.eval("$1 * 0.5", "1753056000123456789"));
	}

	@Test
	public void variablesCrossTheBorderAsDoubles() throws Exception {
		AwkSettings settings = new AwkSettings();
		settings.putVariable("host", 0.1);
		settings.putVariable("list", Arrays.asList(0.1, 7));
		Awk awk = new Awk(settings);
		try (AVM avm = awk.createAvm()) {
			avm.execute(
					awk.compile("BEGIN { x = host + 0.2; ok = x == 0.3 && list[0] + 0.2 == 0.3; a[1] = x; a[2] = x \"\" }"),
					NO_INPUT);
			assertEquals(1L, ((Number) avm.getVariable("ok")).longValue());
			assertEquals(0.3, avm.getVariable("x"));
			Map<?, ?> array = (Map<?, ?>) avm.getVariable("a");
			// The one place where Java code sees the number of the script
			assertTrue(array.get(1L) instanceof AwkDecimal);
			assertEquals("0.3", array.get(1L).toString());
		}
	}

	@Test
	public void persistedNumbersStayExact() throws Exception {
		Awk awk = new Awk();
		AwkProgram program = awk.compile("BEGIN { total += 0.1; third = 1 / 3; exact = 1234567.1234567891 } END { }");
		Map<String, Object> memory = Collections.emptyMap();
		for (int i = 0; i < 3; i++) {
			try (AVM avm = awk.createAvm()) {
				avm.restorePersistentMemory(memory);
				avm.executePersistingGlobals(program, NO_INPUT, Collections.<String>emptyList(), null);
				memory = avm.snapshotPersistentMemory();
			}
		}
		assertEquals(0.3, memory.get("total"));
		assertEquals(new BigDecimal("1234567.1234567891"), ((AwkDecimal) memory.get("exact")).toBigDecimal());
		assertEquals(1.0 / 3.0, memory.get("third"));
	}

	/** A sink of the host application, which records the types it receives. */
	private static class TypesSink extends AwkSink {

		private final StringBuilder types = new StringBuilder();

		private void record(List<?> values) {
			for (Object value : values) {
				types.append(value.getClass().getSimpleName()).append(' ');
			}
		}

		@Override
		public void print(String ofs, String ors, String ofmt, Object... values) {
			record(Arrays.asList(values));
		}

		@Override
		public void printf(String ofs, String ors, String ofmt, String convfmt, String format, Object... values) {
			record(Arrays.asList(values));
		}

		@Override
		public void printRecord(String ofs, String ors, String ofmt, List<Object> fields, Object record) {
			record(fields);
			record(Collections.singletonList(record));
		}

		@Override
		public void flush() {
			// Nothing to write
		}

		@Override
		public PrintStream getPrintStream() {
			return System.out;
		}
	}

	@Test
	public void sinksReceiveDoubles() throws Exception {
		TypesSink sink = new TypesSink();
		new Awk().script("{ $2 = 0.5; print 0.5, 1; printf \"%s\", $2 * 3; $0 = 0.25; print }").input("a b").execute(sink);
		assertFalse(sink.types.toString(), sink.types.toString().contains("AwkDecimal"));
		assertTrue(sink.types.toString(), sink.types.toString().startsWith("Double Long Double "));
	}

	/** Extension functions which tell the types they receive. */
	public static final class TypesExtension extends AbstractExtension {

		@Override
		public String getExtensionName() {
			return "types";
		}

		/** Returns the types of two arguments. */
		@JawkFunction("types")
		public String types(Object plain, @JawkRawValue Object raw) {
			return plain.getClass().getSimpleName() + " " + raw.getClass().getSimpleName();
		}

		/** Returns the type of an element, and replaces it with a Double. */
		@JawkFunction("swap")
		public String swap(@JawkAssocArray Map<Object, Object> array) {
			Object value = array.get("x");
			array.put("x", 0.7);
			return value.getClass().getSimpleName();
		}

		/** Returns a Double. */
		@JawkFunction("tenth")
		public Double tenth() {
			return 0.1;
		}
	}

	@Test
	public void doublesGivenToSpecialVariablesAreDecimals() throws Exception {
		for (String name : new String[] { "FS", "RS", "OFS", "ORS", "SUBSEP", "x" }) {
			AwkTestSupport.awkTest("A Double given to " + name + " is a decimal number")
					.script("BEGIN { printf \"%d %s\\n\", " + name + " + 0.2 == 0.3, " + name + " }")
					.preassign(name, Double.valueOf(0.1))
					.expect("1 0.1\n")
					.runAndAssert();
		}
		AwkTestSupport.awkTest("Counters given as Doubles")
				.script("{ print NR, FNR, NR == 6 }")
				.preassign("NR", Double.valueOf(5))
				.stdin("a\n")
				.expectLines("6 1 1")
				.runAndAssert();
	}

	@Test
	public void extensionsExchangeDoubles() throws Exception {
		AwkTestSupport.awkTest("Extension functions exchange doubles")
				.script(
						"BEGIN { a[\"x\"] = 0.5; print types(0.5, 0.1 + 0.2), swap(a), a[\"x\"] - 0.4 == 0.3, tenth() + 0.2 == 0.3 }")
				.withExtensions(new TypesExtension())
				.expectLines("Double Double Double 1 1")
				.runAndAssert();
	}
}
