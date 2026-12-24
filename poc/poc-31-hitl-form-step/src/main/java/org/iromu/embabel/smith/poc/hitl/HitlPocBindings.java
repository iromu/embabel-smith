/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import java.lang.reflect.Method;

import com.embabel.agent.core.IoBinding;

/**
 * Reflective reach into IoBinding's value-class constructors: they compile to hyphenated
 * synthetic methods that Java source cannot name — the same pattern SmithGoalSpec uses.
 * Agent's version needs no such reach: its @JvmOverloads secondary constructor takes the
 * version as a plain String.
 *
 * @author Ivan Rodriguez
 */
public final class HitlPocBindings {

	private static final Method BINDING_OF;

	private static final Method BINDING_BOX;

	static {
		try {
			BINDING_OF = IoBinding.class.getMethod("constructor-impl", String.class, String.class);
			BINDING_BOX = IoBinding.class.getMethod("box-impl", String.class);
		}
		catch (NoSuchMethodException ex) {
			throw new ExceptionInInitializerError(ex);
		}
	}

	private HitlPocBindings() {
	}

	public static IoBinding ioBinding(String name, String typeName) {
		try {
			String backing = (String) BINDING_OF.invoke(null, name, typeName);
			return (IoBinding) BINDING_BOX.invoke(null, backing);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException("IoBinding's value-class constructors are unreachable", ex);
		}
	}

}
