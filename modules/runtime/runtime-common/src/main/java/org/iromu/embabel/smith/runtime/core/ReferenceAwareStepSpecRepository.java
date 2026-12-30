/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.api.reference.LlmReference;
import com.embabel.agent.core.Action;
import com.embabel.agent.skills.script.ScriptTool;
import com.embabel.agent.spec.model.ActionSpec;
import com.embabel.agent.spec.model.PromptedActionSpec;
import com.embabel.agent.spec.model.StepSpec;
import com.embabel.agent.spec.model.StepSpecContext;
import com.embabel.agent.spec.persistence.StepSpecRepository;

// Upstream skips an unresolved reference in silence; this wrapper makes the lookup hit and the miss visible.
public final class ReferenceAwareStepSpecRepository implements StepSpecRepository {

	private final StepSpecRepository delegate;

	private final Map<String, AgentSpecReferences> byStepName;

	/** Null where the boot's skills folder carries nothing to offer to every step. */
	private final LlmReference runtimeSkills;

	// Mutated while the platform deploys the scope and read for the report afterwards;
	// the monitor on wrap() and the accessors keeps a reader from seeing a half-built
	// set.
	private final Set<String> unresolved = new LinkedHashSet<>();

	private final Set<String> attached = new LinkedHashSet<>();

	private final Set<String> scriptOffer = new LinkedHashSet<>();

	private final Set<String> formOffer = new LinkedHashSet<>();

	public ReferenceAwareStepSpecRepository(StepSpecRepository delegate, Map<String, AgentSpecReferences> byStepName) {
		this(delegate, byStepName, null);
	}

	public ReferenceAwareStepSpecRepository(StepSpecRepository delegate, Map<String, AgentSpecReferences> byStepName,
			LlmReference runtimeSkills) {
		this.delegate = delegate;
		this.byStepName = Map.copyOf(byStepName);
		this.runtimeSkills = runtimeSkills;
	}

	@Override
	public StepSpec<?> save(StepSpec<?> stepSpec) {
		return wrap(this.delegate.save(stepSpec));
	}

	@Override
	public Iterable<StepSpec<?>> saveAll(Iterable<? extends StepSpec<?>> stepSpecs) {
		List<StepSpec<?>> saved = new ArrayList<>();
		for (StepSpec<?> stepSpec : this.delegate.saveAll(stepSpecs)) {
			saved.add(wrap(stepSpec));
		}
		return saved;
	}

	@Override
	public Iterable<StepSpec<?>> findAll() {
		List<StepSpec<?>> found = new ArrayList<>();
		for (StepSpec<?> stepSpec : this.delegate.findAll()) {
			found.add(wrap(stepSpec));
		}
		return found;
	}

	public synchronized List<String> unresolved() {
		return List.copyOf(this.unresolved);
	}

	// A deployed AgentScope publishes no tool list; this is the only offline record of
	// what a step was attached to.
	public synchronized List<String> attached() {
		return List.copyOf(this.attached);
	}

	// Asked of the reference, not inferred from the engine, so a refused script is not
	// counted as offered.
	public synchronized List<String> scriptsOffered() {
		return List.copyOf(this.scriptOffer);
	}

	public synchronized List<String> formsOffered() {
		return List.copyOf(this.formOffer);
	}

	private synchronized StepSpec<?> wrap(StepSpec<?> stepSpec) {
		if (!(stepSpec instanceof PromptedActionSpec action)) {
			return stepSpec;
		}
		AgentSpecReferences carried = this.byStepName.get(action.getName());
		List<LlmReference> attached = new ArrayList<>();
		List<String> containers = new ArrayList<>();
		List<String> forms = new ArrayList<>();
		for (String declared : action.getReferences()) {
			LlmReference holder = (carried != null) ? carried.carried().get(declared) : null;
			if (holder == null) {
				this.unresolved.add("step '" + action.getName() + "' declares reference '" + declared
						+ "' that the spec carries nowhere: no skill and no step declares it");
				continue;
			}
			if (!attached.contains(holder)) {
				attached.add(holder);
				containers.add(holder.getName());
				forms.add(declared + " " + carried.forms().get(declared));
			}
		}
		// The runtime's own folder rides every step, declared or not — unless a spec
		// already carries the name, where the spec's copy wins.
		if ((this.runtimeSkills != null)
				&& attached.stream().noneMatch((held) -> held.getName().equals(this.runtimeSkills.getName()))) {
			attached.add(this.runtimeSkills);
			containers.add(this.runtimeSkills.getName());
			forms.add(this.runtimeSkills.getName() + " " + AgentSpecReferences.DIRECT);
		}
		if (containers.isEmpty()) {
			return stepSpec;
		}
		this.attached.add(action.getName() + " -> " + containers);
		this.formOffer.add(action.getName() + " forms " + forms);
		this.scriptOffer.add(action.getName() + " " + callableScripts(attached));
		return new ResolvedAction(namesContainers(action, containers), List.copyOf(attached));
	}

	private static String callableScripts(List<LlmReference> attached) {
		List<String> offering = attached.stream()
			.filter((reference) -> reference.tools().stream().anyMatch(ScriptTool.class::isInstance))
			.map(LlmReference::getName)
			.toList();
		return offering.isEmpty() ? "offers no script tool" : "can call a script via " + offering;
	}

	private static PromptedActionSpec namesContainers(PromptedActionSpec action, List<String> containers) {
		return action.copy(action.getName(), action.getDescription(), action.getLlm(), action.getInputTypeNames(),
				action.getOutputTypeName(), action.getPre(), action.getPost(), action.getCost(), action.getValue(),
				action.getCanRerun(), action.getPrompt(), action.getToolGroups(), action.getTools(), containers,
				action.getNullable(), action.getExport(), action.getStepType());
	}

	static StepSpecContext carrying(StepSpecContext context, List<LlmReference> references) {
		if (references.isEmpty()) {
			return context;
		}
		List<LlmReference> available = new ArrayList<>(context.getAvailableReferences());
		for (LlmReference reference : references) {
			if (available.stream().noneMatch((held) -> held.getName().equals(reference.getName()))) {
				available.add(reference);
			}
		}
		return context.copy(context.getName(), context.getDataDictionary(), context.getToolGroups(), context.getTools(),
				available);
	}

	/** Nothing else in the deploy path can put a reference into the context. */
	private record ResolvedAction(PromptedActionSpec spec, List<LlmReference> attached) implements ActionSpec {

		@Override
		public String getName() {
			return this.spec.getName();
		}

		@Override
		public String getDescription() {
			return this.spec.getDescription();
		}

		@Override
		public String getStepType() {
			return this.spec.getStepType();
		}

		@Override
		public Action emit(StepSpecContext context) {
			return this.spec.emit(carrying(context, this.attached));
		}

	}

}
