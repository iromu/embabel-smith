/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.Export;
import com.embabel.agent.core.Goal;
import com.embabel.agent.core.IoBinding;
import com.embabel.agent.core.JvmType;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.spec.model.StepSpec;
import com.embabel.agent.spec.model.StepSpecContext;

/**
 * The goal step type a pack's goal stages under once it carries an export declaration.
 *
 * Upstream's goal step type hardcodes the emitted {@code Export} to the local,
 * UserInput-only form. This one builds the Export from the format's declarations. A goal
 * carrying none emits exactly what the upstream type emits.
 *
 * @author Ivan Rodriguez
 */
public record SmithGoalSpec(String name, String description, String outputTypeName, Boolean export, Boolean remote,
		String exportName, List<String> startingInputTypeNames) implements StepSpec<Goal> {

	/**
	 * The format's step-type value; the staged YAML's discriminator is this class's name.
	 */
	public static final String STEP_TYPE = "goal";

	// IoBinding is a Kotlin value class: its constructors compile to hyphenated
	// synthetic methods that Java source cannot name, so the two the emit needs are
	// reached reflectively, resolved once.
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
	public Goal emit(StepSpecContext context) {
		DataDictionary dictionary = context.getDataDictionary();
		// The no-argument form is the platform's default Export, the form an unexported
		// goal carries upstream.
		Export export = Boolean.TRUE.equals(this.export) ? declaredExport(dictionary) : new Export();
		// The pre, value, tags and examples are the platform's defaults upstream's goal
		// step type emits: empty sets and a value function that always reads 0.0.
		return new Goal(this.name, this.description, Set.of(), Set.of(entryBinding()), resolveOutputType(dictionary),
				(worldState) -> 0.0, Set.of(), Set.of(), export);
	}

	// The goal's input binding stays the output-derived entry upstream's goal step type
	// emits, whatever starting types are declared: the platform turns every input
	// binding into a goal precondition, so binding a declared starting type there would
	// make the plan require it at the goal's end — and a UserInput declaration would
	// satisfy the goal from the run's initial supply alone, skipping every step. The
	// declared types ride the Export's starting input types instead.
	private IoBinding entryBinding() {
		return ioBinding(variableNameFor(this.outputTypeName), this.outputTypeName);
	}

	private Export declaredExport(DataDictionary dictionary) {
		return new Export(this.exportName, Boolean.TRUE.equals(this.remote), true, startingInputClasses(dictionary));
	}

	private Set<Class<?>> startingInputClasses(DataDictionary dictionary) {
		List<String> declared = (this.startingInputTypeNames != null) ? this.startingInputTypeNames : List.of();
		if (declared.isEmpty()) {
			// A goal declaring no starting inputs keeps the entry point upstream emits.
			return Set.of(UserInput.class);
		}
		Set<Class<?>> classes = new LinkedHashSet<>();
		for (String name : declared) {
			Class<?> resolved = resolveClass(dictionary, name);
			// A dynamic or unknown name has no Class to carry: the declaration stays in
			// the YAML for the validator rather than a false entry here — the run path
			// supplies class-resolvable declared types only.
			if (resolved != null) {
				classes.add(resolved);
			}
		}
		return classes;
	}

	private static Class<?> resolveClass(DataDictionary dictionary, String name) {
		for (DomainType candidate : dictionary.getDomainTypes()) {
			if (candidate.getName().equals(name) && (candidate instanceof JvmType jvm)) {
				return jvm.getClazz();
			}
		}
		for (DomainType candidate : dictionary.getDomainTypes()) {
			if ((candidate instanceof JvmType jvm) && simpleName(jvm.getName()).equals(name)) {
				return jvm.getClazz();
			}
		}
		try {
			return Class.forName(name);
		}
		catch (ClassNotFoundException ex) {
			return null;
		}
	}

	private DomainType resolveOutputType(DataDictionary dictionary) {
		for (DomainType candidate : dictionary.getDomainTypes()) {
			if (candidate.getName().equals(this.outputTypeName)) {
				return candidate;
			}
		}
		// Upstream synthesizes the output type when the dictionary does not carry it,
		// with the description defaulting to the name and creation permitted.
		return new DynamicType(this.outputTypeName, this.outputTypeName, List.of(), List.of(), true);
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
	// case, so a declared type binds under the name a run supplies a class-resolvable
	// declared type by.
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
