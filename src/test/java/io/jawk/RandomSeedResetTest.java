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

import org.junit.Test;
import io.jawk.jrt.BSDRandom;
import io.jawk.jrt.JRT;

/**
 * Verifies that a reused runtime restarts the {@code rand()} sequence at each
 * execution and evaluation, whether or not the previous ones drew a value.
 */
public class RandomSeedResetTest {

	private static final String SCRIPT = "$1 == \"rand\" { print rand(), rand(), rand() }\n"
			+ "$1 == \"indirect\" { f = \"rand\"; print @f(), @f(), @f() }\n" + "$1 == \"none\" { print \"none\" }\n"
			+ "$1 == \"srand\" { a = srand(5); b = srand(7); c = rand(); d = srand(7); print a, b, d, (c == rand()) }\n"
			+ "$1 == \"indirectsrand\" { f = \"srand\"; a = @f(5); b = @f(); print a, b }\n"
			+ "$1 == \"randsrand\" { rand(); print srand(9) }\n";

	private static final String SEED_ONE_VALUES = "0.840188 0.394383 0.783099";

	@Test
	public void randSequenceRestartsAtEachExecution() throws Exception {
		AwkTestSupport.awkTest("rand() restarts from seed 1 at each execution of a reused runtime")
				.script(SCRIPT)
				.executionsOnSharedRuntime(
						"rand\n",
						"rand\n",
						"none\n",
						"rand\n",
						"indirect\n",
						"none\n",
						"none\n",
						"indirect\n")
				.expectLines(
						SEED_ONE_VALUES,
						SEED_ONE_VALUES,
						"none",
						SEED_ONE_VALUES,
						SEED_ONE_VALUES,
						"none",
						"none",
						SEED_ONE_VALUES)
				.runAndAssert();
	}

	@Test
	public void randSequenceContinuesWithinOneExecution() throws Exception {
		AwkTestSupport.awkTest("rand() keeps drawing from the same sequence within one execution")
				.script(SCRIPT)
				.executionsOnSharedRuntime("rand\nrand\n", "rand\n")
				.expectLines(SEED_ONE_VALUES, "0.79844 0.911647 0.197551", SEED_ONE_VALUES)
				.runAndAssert();
	}

	@Test
	public void srandReturnsSeedOneAfterEachReset() throws Exception {
		AwkTestSupport.awkTest("srand() returns the previous seed, which is 1 after a reset")
				.script(SCRIPT)
				.executionsOnSharedRuntime(
						"srand\n",
						"srand\n",
						"rand\n",
						"indirectsrand\n",
						"none\n",
						"randsrand\n",
						"randsrand\n",
						"rand\n")
				.expectLines("1 5 7 1", "1 5 7 1", SEED_ONE_VALUES, "1 5", "none", "1", "1", SEED_ONE_VALUES)
				.runAndAssert();
	}

	@Test
	public void randSequenceRestartsAtEachEval() throws Exception {
		Awk awk = new Awk();
		AwkExpression random = awk.compileExpression("rand()");
		AwkExpression plain = awk.compileExpression("$1 + 1");
		AwkExpression seeded = awk.compileExpression("srand(3) + srand()");
		double expected = new BSDRandom(1).nextDouble();

		assertEquals(expected, JRT.toDouble(awk.eval(random, "x")), 0.0);
		assertEquals(expected, JRT.toDouble(awk.eval(random, "x")), 0.0);
		assertEquals(2.0, JRT.toDouble(awk.eval(plain, "1")), 0.0);
		assertEquals(expected, JRT.toDouble(awk.eval(random, "x")), 0.0);
		// srand(3) returns the seed of the reset (1), srand() the seed just set (3)
		assertEquals(4.0, JRT.toDouble(awk.eval(seeded, "x")), 0.0);
		assertEquals(4.0, JRT.toDouble(awk.eval(seeded, "x")), 0.0);
		assertEquals(expected, JRT.toDouble(awk.eval(random, "x")), 0.0);
	}
}
