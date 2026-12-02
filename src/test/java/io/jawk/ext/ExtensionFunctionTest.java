package io.jawk.ext;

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
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import java.io.IOException;
import org.junit.Test;
import io.jawk.ext.annotations.JawkFunction;

public class ExtensionFunctionTest {

	private static final RuntimeException UNCHECKED = new IllegalStateException("no value");
	private static final IOException CHECKED = new IOException("disk");

	private static final class ThrowingExtension extends AbstractExtension {

		@Override
		public String getExtensionName() {
			return "throwing";
		}

		@JawkFunction("unchecked")
		public Object unchecked(Object value) {
			throw UNCHECKED;
		}

		@JawkFunction("checked")
		public Object checked(Object value) throws IOException {
			throw CHECKED;
		}

		@JawkFunction("join")
		public String join(String... values) {
			return String.join("-", values);
		}
	}

	private final ThrowingExtension extension = new ThrowingExtension();

	private Object invoke(String keyword, Object... args) {
		return extension.getExtensionFunctions().get(keyword).invoke(extension, args);
	}

	@Test
	public void uncheckedExceptionReachesCallerAsIs() {
		try {
			invoke("unchecked", "x");
			fail("Expected the exception of the extension");
		} catch (IllegalStateException ex) {
			assertSame(UNCHECKED, ex);
		}
	}

	@Test
	public void checkedExceptionIsWrappedWithItAsCause() {
		try {
			invoke("checked", "x");
			fail("Expected an IllegalStateException");
		} catch (IllegalStateException ex) {
			assertSame(CHECKED, ex.getCause());
		}
	}

	@Test
	public void varArgsAreSpread() {
		assertEquals("a-b-c", invoke("join", "a", "b", "c"));
		assertEquals("", invoke("join"));
	}
}
