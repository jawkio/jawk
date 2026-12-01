package io.jawk.backend;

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

import java.util.List;
import io.jawk.jrt.InputSource;

/**
 * A rewindable {@link InputSource} over fixed record texts, split with
 * {@code FS} by the runtime, as a host feeds the rows of a table.
 * <p>
 * An {@code eval(expression, input)} consumes the source, so a benchmark calls
 * {@link #rewind()} before each use instead of allocating a new source: the
 * cost left in the measurement is two field writes.
 * </p>
 * <p>
 * This class only uses the {@link InputSource} contract of Jawk 7.3.00, so the
 * benchmarks that use it compile against that release too.
 * </p>
 */
final class BenchmarkInputSource implements InputSource {

	private final String[] records;
	private int next;
	private String current;

	/**
	 * Creates a source that yields the given records, in order.
	 *
	 * @param records texts of the records, each one exposed as {@code $0}
	 */
	BenchmarkInputSource(String... records) {
		this.records = records.clone();
	}

	/**
	 * Starts the records over from the first one.
	 *
	 * @return this source
	 */
	BenchmarkInputSource rewind() {
		this.next = 0;
		this.current = null;
		return this;
	}

	@Override
	public boolean nextRecord() {
		if (this.next >= this.records.length) {
			return false;
		}
		this.current = this.records[this.next++];
		return true;
	}

	@Override
	public String getRecordText() {
		return this.current;
	}

	@Override
	public List<String> getFields() {
		return null;
	}

	@Override
	public boolean isFromFilenameList() {
		return false;
	}
}
