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

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.jawk.jrt.JRT;

/**
 * Immutable layout of the global variables of a compiled tuple stream: the
 * name stored at each global offset, the offset of each name, and which of
 * these globals are user-defined.
 * <p>
 * A layout is built once per compiled program or expression, at the end of
 * its compilation (see {@link AwkTuples#getGlobalVariableLayout()}), and
 * shared, read-only, by every runtime that executes it, on any thread.
 * </p>
 * <p>
 * The globals of a script are of two kinds. Its <em>user-defined</em> globals
 * are the variables of the script: a runtime that is reused keeps them, by
 * name, from one script to the next. The <em>runtime</em> globals are those
 * that the runtime sets up for each run ({@code ARGV}, {@code ENVIRON},
 * {@code SYMTAB}...): they start anew each time.
 * </p>
 * <p>
 * This class is runtime plumbing between the tuple stream and the
 * interpreter. It is public only because they live in different packages: it
 * is not an API for embedders, and may change in any release.
 * </p>
 */
public final class GlobalVariableLayout {

	/**
	 * Globals that the runtime sets up for each run, even though they have a
	 * global slot like the variables of the script.
	 */
	private static final Set<String> RUNTIME_GLOBALS = Collections.unmodifiableSet(
			new HashSet<String>(
					Arrays.asList("ARGV", "ARGC", "ENVIRON", "RSTART", "RLENGTH", "IGNORECASE", "SYMTAB", "FUNCTAB")));

	/**
	 * The layouts in use, so that the scripts that have the same globals share
	 * one layout: a runtime then tells with one comparison of references that
	 * a script can run on the globals that another one laid out. A layout that
	 * no compiled script refers to any longer is dropped.
	 */
	private static final Map<GlobalVariableLayout, WeakReference<GlobalVariableLayout>> SHARED = new WeakHashMap<GlobalVariableLayout, WeakReference<GlobalVariableLayout>>();

	private final List<String> namesByOffset;
	private final Map<String, Integer> offsetsByName;
	private final String[] userGlobalNames;
	private final int[] userGlobalOffsets;
	private final int[] runtimeGlobalOffsets;
	private final int hash;

	private GlobalVariableLayout(List<String> namesByOffset, Map<String, Integer> offsetsByName, String[] userGlobalNames,
			int[] userGlobalOffsets, int[] runtimeGlobalOffsets) {
		this.namesByOffset = namesByOffset;
		this.offsetsByName = offsetsByName;
		this.userGlobalNames = userGlobalNames;
		this.userGlobalOffsets = userGlobalOffsets;
		this.runtimeGlobalOffsets = runtimeGlobalOffsets;
		this.hash = 31 * namesByOffset.hashCode() + Arrays.hashCode(userGlobalOffsets);
	}

	/**
	 * Returns whether a global of the given name is a user-defined one: a
	 * variable of the script, as opposed to the special variables, and to the
	 * globals that the runtime sets up for each run ({@code ARGV},
	 * {@code ENVIRON}, {@code SYMTAB}...).
	 *
	 * @param name global variable name (may be {@code null})
	 * @param posix whether the script is in POSIX mode, in which the gawk-only
	 *        {@code ERRNO} and {@code ARGIND} are ordinary variables
	 * @return {@code true} for a user-defined global
	 */
	public static boolean isUserDefinedGlobal(String name, boolean posix) {
		return name != null && !JRT.isJrtManagedSpecialVariable(name, posix) && !RUNTIME_GLOBALS.contains(name);
	}

	/**
	 * Builds the layout of {@code numGlobals} global slots of a script that is
	 * not in POSIX mode. See {@link #of(int, Map, boolean)}.
	 *
	 * @param numGlobals number of global slots
	 * @param offsetsByName offset of each named global (may be {@code null})
	 * @return the immutable layout
	 */
	public static GlobalVariableLayout of(int numGlobals, Map<String, Integer> offsetsByName) {
		return of(numGlobals, offsetsByName, false);
	}

	/**
	 * Builds the layout of {@code numGlobals} global slots from a
	 * name-to-offset map. Offsets outside {@code [0, numGlobals)} are ignored,
	 * and a slot that no name maps to has a {@code null} name.
	 * <p>
	 * Equal layouts (see {@link #equals(Object)}) are one and the same object,
	 * as long as one of them is in use.
	 * </p>
	 *
	 * @param numGlobals number of global slots
	 * @param offsetsByName offset of each named global (may be {@code null})
	 * @param posix whether the script was compiled in POSIX mode (see
	 *        {@link #isUserDefinedGlobal(String, boolean)})
	 * @return the immutable layout
	 */
	public static GlobalVariableLayout of(int numGlobals, Map<String, Integer> offsetsByName, boolean posix) {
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
		String[] userNames = new String[numGlobals];
		int[] userOffsets = new int[numGlobals];
		int[] runtimeOffsets = new int[numGlobals];
		int userCount = 0;
		int runtimeCount = 0;
		for (int i = 0; i < numGlobals; i++) {
			String name = names.get(i);
			if (name == null) {
				continue;
			}
			offsets.put(name, Integer.valueOf(i));
			if (isUserDefinedGlobal(name, posix)) {
				userNames[userCount] = name;
				userOffsets[userCount++] = i;
			} else {
				runtimeOffsets[runtimeCount++] = i;
			}
		}
		return shared(
				new GlobalVariableLayout(
						Collections.unmodifiableList(names),
						Collections.unmodifiableMap(offsets),
						Arrays.copyOf(userNames, userCount),
						Arrays.copyOf(userOffsets, userCount),
						Arrays.copyOf(runtimeOffsets, runtimeCount)));
	}

	/**
	 * Returns the layout that the scripts of the same globals share.
	 *
	 * @param layout a layout that was just built
	 * @return the equal layout already in use, or else the given one
	 */
	private static GlobalVariableLayout shared(GlobalVariableLayout layout) {
		synchronized (SHARED) {
			WeakReference<GlobalVariableLayout> reference = SHARED.get(layout);
			GlobalVariableLayout existing = reference == null ? null : reference.get();
			if (existing != null) {
				return existing;
			}
			SHARED.put(layout, new WeakReference<GlobalVariableLayout>(layout));
			return layout;
		}
	}

	/**
	 * Two layouts are equal when they have the same name at each offset, and
	 * the same user-defined globals. A script can then run on globals that
	 * the other one laid out, as they are: the expressions that only read
	 * fields, for instance, all have the same layout.
	 *
	 * @param other object to compare with
	 * @return {@code true} for a layout of the same slots
	 */
	@Override
	public boolean equals(Object other) {
		if (this == other) {
			return true;
		}
		if (!(other instanceof GlobalVariableLayout)) {
			return false;
		}
		GlobalVariableLayout that = (GlobalVariableLayout) other;
		return hash == that.hash
				&& namesByOffset.equals(that.namesByOffset)
				&& Arrays.equals(userGlobalOffsets, that.userGlobalOffsets);
	}

	@Override
	public int hashCode() {
		return hash;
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
	 * Returns the number of user-defined globals of this layout.
	 *
	 * @return number of user-defined globals
	 */
	public int getUserGlobalCount() {
		return userGlobalNames.length;
	}

	/**
	 * Returns the name of a user-defined global.
	 *
	 * @param index index of the user-defined global, in offset order, from 0
	 *        to {@link #getUserGlobalCount()} excluded
	 * @return its name
	 */
	public String getUserGlobalName(int index) {
		return userGlobalNames[index];
	}

	/**
	 * Returns the offset of a user-defined global.
	 *
	 * @param index index of the user-defined global, in offset order, from 0
	 *        to {@link #getUserGlobalCount()} excluded
	 * @return its offset in the globals
	 */
	public int getUserGlobalOffset(int index) {
		return userGlobalOffsets[index];
	}

	/**
	 * Returns the number of named globals of this layout that the runtime
	 * sets up for each run.
	 *
	 * @return number of runtime globals
	 */
	public int getRuntimeGlobalCount() {
		return runtimeGlobalOffsets.length;
	}

	/**
	 * Returns the offset of a global that the runtime sets up for each run.
	 *
	 * @param index index of the runtime global, in offset order, from 0 to
	 *        {@link #getRuntimeGlobalCount()} excluded
	 * @return its offset in the globals
	 */
	public int getRuntimeGlobalOffset(int index) {
		return runtimeGlobalOffsets[index];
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
