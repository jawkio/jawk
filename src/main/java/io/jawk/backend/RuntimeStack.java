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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import io.jawk.intermediate.GlobalVariableLayout;
import io.jawk.intermediate.UninitializedObject;

/**
 * Runtime stack used by the AVM interpreter.
 */
class RuntimeStack {

	static final UninitializedObject BLANK = new UninitializedObject();
	private static final Object[] NULL_LOCALS_SENTINEL = new Object[0];

	private Object[] globals = null;
	/**
	 * The globals kept aside while a frame is bound (see
	 * {@link #bindGlobalFrame(Object[])}). The names of the globals are theirs,
	 * not the frame's.
	 */
	private Object[] retainedGlobals = null;
	private boolean globalFrameBound;
	private List<String> globalNamesByOffset = Collections.emptyList();
	private Map<String, Integer> globalOffsetsByName = Collections.emptyMap();
	/** Compiled layout of {@link #globals}; {@code null} when they were bound by name. */
	private GlobalVariableLayout globalLayout = null;
	/** Cleared globals array of the last compiled layout, kept for the next run of the same layout. */
	private Object[] reusableGlobals = null;
	private GlobalVariableLayout reusableGlobalLayout = null;
	private Object[] locals = null;
	private Deque<Object[]> localsStack = new ArrayDeque<Object[]>();
	private Deque<Integer> returnIndexes = new ArrayDeque<Integer>();

	@SuppressWarnings("unused")
	public void dump() {
		System.out.println("globals = " + Arrays.toString(globals));
		System.out.println("globalNamesByOffset = " + globalNamesByOffset);
		System.out.println("locals = " + Arrays.toString(locals));
		System.out.println("localsStack = " + localsStack);
		System.out.println("returnIndexes = " + returnIndexes);
	}

	Object[] getNumGlobals() {
		return globals;
	}

	void reset() {
		clearGlobals();
		resetTransientState();
	}

	void clearGlobals() {
		// While a frame is bound, the compiled layout is the layout of
		// the globals kept aside, not of the frame.
		Object[] laidOut = namedGlobals();
		if (laidOut != null && globalLayout != null) {
			// Keep the array for the next run of the same compiled layout, without
			// retaining the values of this run.
			Arrays.fill(laidOut, null);
			reusableGlobals = laidOut;
			reusableGlobalLayout = globalLayout;
		}
		globals = null;
		retainedGlobals = null;
		globalFrameBound = false;
		globalLayout = null;
		globalNamesByOffset = Collections.emptyList();
		globalOffsetsByName = Collections.emptyMap();
	}

	void resetTransientState() {
		locals = null;
		localsStack.clear();
		returnIndexes.clear();
		returnValue = null;
	}

	/** Must be one of the first methods executed. */
	void setNumGlobals(GlobalVariableLayout layout) {
		if (reusableGlobalLayout == layout) {
			// Same compiled layout as the previous run: its array is already cleared.
			globals = reusableGlobals;
		} else {
			globals = new Object[layout.size()];
		}
		reusableGlobals = null;
		reusableGlobalLayout = null;
		globalLayout = layout;
		globalNamesByOffset = layout.getNamesByOffset();
		globalOffsetsByName = layout.getOffsetsByName();
		// must accept multiple executions
		// expandFrameIfNecessary(num_globals);
	}

	/*
	 * // this assumes globals = Object[0] upon initialization
	 * private void expandFrameIfNecessary(int num_globals) {
	 * if (num_globals == globals.length)
	 * // no need for expansion;
	 * // do nothing
	 * return;
	 * Object[] new_frame = new Object[num_globals];
	 * for (int i=0;i<globals.length;++i)
	 * new_frame[i] = globals[i];
	 * globals = new_frame;
	 * }
	 */

	void rebindGlobals(List<String> namesByOffset) {
		globals = new Object[namesByOffset.size()];
		for (int i = 0; i < globals.length; i++) {
			globals[i] = null;
		}
		globalLayout = null;
		setGlobalLayoutMetadata(namesByOffset);
	}

	/**
	 * Makes the given frame the globals that the tuples address by offset, and
	 * keeps the current globals aside until {@link #unbindGlobalFrame()}.
	 * <p>
	 * The frame has the layout of one compiled script, so that the script runs
	 * on its own slots instead of on a copy of all the globals.
	 * While it is bound, the methods that take a name ({@link #hasGlobalVariable},
	 * {@link #getGlobalVariable}, {@link #setGlobalVariable},
	 * {@link #snapshotGlobalVariables}) still address the globals kept aside.
	 * </p>
	 *
	 * @param frame the slots of the expression, already filled
	 */
	void bindGlobalFrame(Object[] frame) {
		if (globalFrameBound) {
			throw new IllegalStateException("A frame of globals is already bound.");
		}
		retainedGlobals = globals;
		globals = frame;
		globalFrameBound = true;
	}

	/**
	 * Puts back the globals that {@link #bindGlobalFrame(Object[])} kept aside.
	 *
	 * @return the frame that was bound, or {@code null} when none was (the
	 *         globals were cleared in the meantime, for example)
	 */
	Object[] unbindGlobalFrame() {
		if (!globalFrameBound) {
			return null;
		}
		Object[] frame = globals;
		globals = retainedGlobals;
		retainedGlobals = null;
		globalFrameBound = false;
		return frame;
	}

	boolean isGlobalFrameBound() {
		return globalFrameBound;
	}

	/**
	 * Returns whether the globals that the tuples address are those of the
	 * given compiled layout, so that the script of that layout can run on them
	 * as they are.
	 *
	 * @param layout layout of a compiled script
	 * @return {@code true} when the current globals were laid out by it
	 */
	boolean isLaidOutBy(GlobalVariableLayout layout) {
		return !globalFrameBound && globals != null && globalLayout == layout;
	}

	/**
	 * Stores a value in the global of the given name, and adds a global of that
	 * name when there is none. A {@code null} value adds nothing: a global
	 * that was never read nor assigned needs no slot. An uninitialized value
	 * does add one, because it may have been assigned (<code>x = unset</code>).
	 *
	 * @param name name of the global
	 * @param value its value
	 */
	void retainGlobalVariable(String name, Object value) {
		Integer offset = globalOffsetsByName.get(name);
		Object[] named = namedGlobals();
		if (offset != null) {
			named[offset.intValue()] = value;
			return;
		}
		if (value == null) {
			return;
		}
		int count = named == null ? 0 : named.length;
		Object[] grown = new Object[count + 1];
		List<String> names = new ArrayList<String>(count + 1);
		for (int i = 0; i < count; i++) {
			grown[i] = named[i];
			names.add(getGlobalName(i));
		}
		grown[count] = value;
		names.add(name);
		if (globalFrameBound) {
			retainedGlobals = grown;
		} else {
			globals = grown;
		}
		// one more slot than the compiled layout, if these globals had one
		globalLayout = null;
		setGlobalLayoutMetadata(names);
	}

	Map<String, Object> snapshotGlobalVariables() {
		Map<String, Object> snapshot = new LinkedHashMap<String, Object>();
		Object[] named = namedGlobals();
		if (named == null) {
			return snapshot;
		}
		for (int i = 0; i < named.length && i < globalNamesByOffset.size(); i++) {
			String name = globalNamesByOffset.get(i);
			if (name != null) {
				snapshot.put(name, named[i]);
			}
		}
		return snapshot;
	}

	/**
	 * Returns the names of the globals that the names stand for (see
	 * {@link #getGlobalVariable(String)}).
	 *
	 * @return unmodifiable set of names, in slot order
	 */
	Set<String> getGlobalNames() {
		return Collections.unmodifiableSet(globalOffsetsByName.keySet());
	}

	boolean hasGlobalVariable(String name) {
		return globalOffsetsByName.containsKey(name);
	}

	Object getGlobalVariable(String name) {
		Integer offset = globalOffsetsByName.get(name);
		return offset == null ? null : namedGlobals()[offset.intValue()];
	}

	void setGlobalVariable(String name, Object value) {
		Integer offset = globalOffsetsByName.get(name);
		if (offset != null) {
			namedGlobals()[offset.intValue()] = value;
		}
	}

	/**
	 * Returns the globals that the names stand for: the ones kept aside while
	 * a frame is bound, the current ones otherwise.
	 *
	 * @return the globals addressed by name, {@code null} when there are none
	 */
	private Object[] namedGlobals() {
		return globalFrameBound ? retainedGlobals : globals;
	}

	String getGlobalName(int offset) {
		return offset >= 0 && offset < globalNamesByOffset.size() ? globalNamesByOffset.get(offset) : null;
	}

	Object getVariable(long offset, boolean isGlobal) {
		if (isGlobal) {
			return globals[(int) offset];
		} else {
			return locals[(int) offset];
		}
	}

	Object[] getVariableFrame(boolean isGlobal) {
		return isGlobal ? globals : locals;
	}

	int frameCount() {
		return localsStack.size();
	}

	Object setVariable(long offset, Object val, boolean isGlobal) {
		if (isGlobal) {
			globals[(int) offset] = val;
			return val;
		} else {
			locals[(int) offset] = val;
			return val;
		}
	}

	// for _DELETE_ARRAY_
	void removeVariable(long offset, boolean isGlobal) {
		if (isGlobal) {
			globals[(int) offset] = null;
		} else {
			locals[(int) offset] = null;
		}
	}

	void setFilelistVariable(int offset, Object value) {
		globals[offset] = value;
	}

	void pushFrame(long numFormalParams, int positionIdx) {
		localsStack.push(locals == null ? NULL_LOCALS_SENTINEL : locals);
		locals = new Object[(int) numFormalParams];
		returnIndexes.push(positionIdx);
	}

	/** returns the position index */
	int popFrame() {
		Object[] restoredLocals = localsStack.pop();
		locals = restoredLocals == NULL_LOCALS_SENTINEL ? null : restoredLocals;
		return returnIndexes.pop();
	}

	void popAllFrames() {
		for (int i = localsStack.size(); i > 0; i--) {
			Object[] restoredLocals = localsStack.pop();
			locals = restoredLocals == NULL_LOCALS_SENTINEL ? null : restoredLocals;
			returnIndexes.pop();
		}
	}

	private Object returnValue;

	void setReturnValue(Object obj) {
		returnValue = obj;
	}

	Object getReturnValue() {
		Object retval;
		if (returnValue == null) {
			retval = BLANK;
		} else {
			retval = returnValue;
		}
		returnValue = null;
		return retval;
	}

	private void setGlobalLayoutMetadata(List<String> namesByOffset) {
		globalNamesByOffset = new ArrayList<String>(namesByOffset);
		Map<String, Integer> offsetsByName = new LinkedHashMap<String, Integer>();
		for (int i = 0; i < namesByOffset.size(); i++) {
			String name = namesByOffset.get(i);
			if (name != null) {
				offsetsByName.put(name, Integer.valueOf(i));
			}
		}
		globalOffsetsByName = offsetsByName;
	}
}
