package io.jawk.intermediate;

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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Immutable layout of the global variables of a compiled tuple stream: the
 * name stored at each global offset, and the offset of each name.
 * <p>
 * A layout is built once per compiled program or expression (see
 * {@link AwkTuples#getGlobalVariableLayout(int)}) and shared, read-only, by
 * every runtime that executes it, on any thread.
 * </p>
 * <p>
 * This class is runtime plumbing between the tuple stream and the
 * interpreter. It is public only because they live in different packages: it
 * is not an API for embedders, and may change in any release.
 * </p>
 */
public final class GlobalVariableLayout {

	private final List<String> namesByOffset;
	private final Map<String, Integer> offsetsByName;

	private GlobalVariableLayout(List<String> namesByOffset, Map<String, Integer> offsetsByName) {
		this.namesByOffset = namesByOffset;
		this.offsetsByName = offsetsByName;
	}

	/**
	 * Builds the layout of {@code numGlobals} global slots from a
	 * name-to-offset map. Offsets outside {@code [0, numGlobals)} are ignored,
	 * and a slot that no name maps to has a {@code null} name.
	 *
	 * @param numGlobals number of global slots
	 * @param offsetsByName offset of each named global (may be {@code null})
	 * @return the immutable layout
	 */
	public static GlobalVariableLayout of(int numGlobals, Map<String, Integer> offsetsByName) {
		List<String> names = new ArrayList<String>(Collections.nCopies(numGlobals, (String) null));
		if (offsetsByName != null) {
			for (Map.Entry<String, Integer> entry : offsetsByName.entrySet()) {
				int offset = entry.getValue().intValue();
				if (offset >= 0 && offset < numGlobals) {
					names.set(offset, entry.getKey());
				}
			}
		}
		Map<String, Integer> offsets = new LinkedHashMap<String, Integer>();
		for (int i = 0; i < numGlobals; i++) {
			String name = names.get(i);
			if (name != null) {
				offsets.put(name, Integer.valueOf(i));
			}
		}
		return new GlobalVariableLayout(Collections.unmodifiableList(names), Collections.unmodifiableMap(offsets));
	}

	/**
	 * Returns the number of global slots of this layout.
	 *
	 * @return number of global slots
	 */
	public int size() {
		return namesByOffset.size();
	}

	/**
	 * Returns the name of the global stored at each offset.
	 *
	 * @return unmodifiable list of names, {@code null} for an unnamed slot
	 */
	@SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "The collection is unmodifiable and never changes after construction")
	public List<String> getNamesByOffset() {
		return namesByOffset;
	}

	/**
	 * Returns the offset of each named global, in offset order.
	 *
	 * @return unmodifiable name-to-offset map
	 */
	@SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "The collection is unmodifiable and never changes after construction")
	public Map<String, Integer> getOffsetsByName() {
		return offsetsByName;
	}
}
