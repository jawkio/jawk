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
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;
import io.jawk.jrt.BSDRandom;

/**
 * Unit tests for {@link BSDRandom} verifying deterministic sequences.
 */
public class BSDRandomTest {

	@Test
	public void testDeterministicSequence() {
		BSDRandom rng = new BSDRandom(1);
		double[] expected = {
				0.8401877171547095,
				0.3943829268190930,
				0.7830992237586059,
				0.7984400334760733,
				0.9116473579367843,
				0.1975513692933840,
				0.3352227557148890,
				0.7682295948119040,
				0.2777747108031878,
				0.5539699557954305 };
		for (double expectedValue : expected) {
			assertEquals(expectedValue, rng.nextDouble(), 1e-15);
		}
	}

	@Test
	public void testSeedIsReportedBeforeAnyValueIsDrawn() {
		BSDRandom rng = new BSDRandom(1);
		assertEquals(1, rng.getSeed());
		rng.setSeed(42);
		assertEquals(42, rng.getSeed());
		rng.setSeed(0);
		assertEquals(0, rng.getSeed());
	}

	@Test
	public void testReseedingRestartsTheSequence() {
		BSDRandom rng = new BSDRandom(1);
		double[] first = draw(rng, 5);
		// Several seedings in a row, with no value drawn in between: only the last one counts
		rng.setSeed(7);
		rng.setSeed(1);
		assertArrayEquals(first, draw(rng, 5), 0.0);
		assertEquals(1, rng.getSeed());
	}

	@Test
	public void testReseedingAfterUseMatchesFreshGenerator() {
		BSDRandom reused = new BSDRandom(1);
		draw(reused, 100);
		reused.setSeed(12345);
		assertArrayEquals(draw(new BSDRandom(12345), 50), draw(reused, 50), 0.0);
	}

	@Test
	public void testSeedZeroBehavesLikeSeedOne() {
		assertArrayEquals(draw(new BSDRandom(1), 10), draw(new BSDRandom(0), 10), 0.0);
	}

	@Test
	public void testDifferentSeedsGiveDifferentSequences() {
		assertNotEquals(new BSDRandom(1).nextDouble(), new BSDRandom(2).nextDouble(), 0.0);
	}

	private static double[] draw(BSDRandom rng, int count) {
		double[] values = new double[count];
		for (int i = 0; i < count; i++) {
			values[i] = rng.nextDouble();
		}
		return values;
	}
}
