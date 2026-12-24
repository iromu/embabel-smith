/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.lang.reflect.Method;
import java.util.Set;

import com.embabel.agent.core.Action;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.IoBinding;
import com.embabel.agent.spec.model.ActionSpec;
import com.embabel.agent.spec.model.StepSpecContext;

/**
 * The form step type a pack's {@code stepType: form} stages under. Its emit builds the
 * park action onto the upstream hitl layer: a {@link FormAwaitable} rendering one control
 * per declared property of the step's output type, thrown by a {@link FormParkAction}
 * through ActionRunner's type-agnostic catch. The output type is resolved from the run's
 * data dictionary — a declared dynamic type, with no Class anywhere behind the form.
 *
 * @author Ivan Rodriguez
 */
public record SmithFormStepSpec(String name, String description, String instruction,
		String outputTypeName) implements ActionSpec {

	/**
	 * The format's step-type value; the staged YAML's discriminator is this class's name.
	 */
	public static final String STEP_TYPE = "form";

	// IoBinding is a Kotlin value class: its constructors compile to hyphenated
	// synthetic methods that Java source cannot name, so the two the emit needs are
	// reached reflectively, resolved once. The same reach SmithGoalSpec makes.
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

	@Override
	public String getStepType() {
		return STEP_TYPE;
	}

	@Override
	public String getName() {
		return this.name;
	}

	@Override
	public String getDescription() {
		return this.description;
	}

	@Override
	public Action emit(StepSpecContext context) {
		DomainType type = resolveOutputType(context.getDataDictionary());
		String binding = variableNameFor(this.outputTypeName);
		String title = (this.instruction != null && !this.instruction.isBlank()) ? this.instruction : this.description;
		FormAwaitable awaitable = new FormAwaitable(type, binding, title);
		return new FormParkAction(this.name, awaitable, Set.of(ioBinding(binding, type.getName())));
	}

	// The validator refuses a form step whose output type nothing declares, so a miss
	// here is the backstop for a path that bypasses validation: it names the step and
	// the type rather than emitting an action that could never satisfy the goal.
	private DomainType resolveOutputType(DataDictionary dictionary) {
		for (DomainType candidate : dictionary.getDomainTypes()) {
			if (candidate.getName().equals(this.outputTypeName)) {
				return candidate;
			}
		}
		for (DomainType candidate : dictionary.getDomainTypes()) {
			if (simpleName(candidate.getName()).equals(this.outputTypeName)) {
				return candidate;
			}
		}
		throw new IllegalStateException("form step '" + this.name + "' declares output type '" + this.outputTypeName
				+ "', which the run's data dictionary does not carry");
	}

	private static IoBinding ioBinding(String name, String typeName) {
		try {
			String backing = (String) BINDING_OF.invoke(null, name, typeName);
			return (IoBinding) BINDING_BOX.invoke(null, backing);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException("IoBinding's value-class constructors are unreachable", ex);
		}
	}

	// The variable name upstream's variableNameFor derives: the simple name in sentence
	// case, so the binding the action produces is the one the goal's input binding
	// requires.
	private static String variableNameFor(String typeName) {
		String simple = simpleName(typeName);
		if (simple.isEmpty()) {
			return simple;
		}
		if ((simple.length() > 1) && Character.isUpperCase(simple.charAt(0))
				&& Character.isUpperCase(simple.charAt(1))) {
			return simple;
		}
		return Character.toLowerCase(simple.charAt(0)) + simple.substring(1);
	}

	private static String simpleName(String typeName) {
		return typeName.substring(typeName.lastIndexOf('.') + 1);
	}

}
