/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.embabel.agent.api.common.PlannerType;
import com.embabel.agent.api.common.autonomy.AgentProcessExecution;
import com.embabel.agent.api.common.autonomy.ProcessExecutionException;
import com.embabel.agent.api.common.autonomy.ProcessWaitingException;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.api.tool.Subagent;
import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.Budget;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.DomainInstanceKt;
import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.EarlyTerminationPolicy;
import com.embabel.agent.core.Goal;
import com.embabel.agent.core.IoBinding;
import com.embabel.agent.core.JvmType;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.core.ToolGroupDescription;
import com.embabel.agent.core.hitl.FormResponse;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.agent.spec.StepSpecAgentScopeBuilder;
import com.embabel.agent.spec.model.BackgroundMessage;
import com.embabel.agent.spec.yml.YmlStepSpecRepository;
import com.embabel.agent.tools.agent.PromptedTextCommunicator;
import com.embabel.plan.common.condition.ConditionDetermination;
import com.embabel.plan.common.condition.ConditionStep;
import com.embabel.plan.common.condition.ConditionWorldState;
import com.embabel.ux.form.FormSubmission;
import org.iromu.embabel.smith.runtime.guardrails.GuardRailFactory;
import org.iromu.embabel.smith.runtime.guardrails.ReplyGuardrailChecker;
import org.iromu.embabel.smith.runtime.guardrails.SideEffectGuardrailEngine;
import org.iromu.embabel.smith.runtime.guardrails.SkillKnowledgeAlignmentChecker;
import org.iromu.embabel.smith.runtime.guardrails.SkillPrescriptions;
import org.iromu.embabel.smith.runtime.guardrails.TypedObjectGuardrailChecker;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.iromu.embabel.smith.specformat.model.LlmSpec;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.iromu.embabel.smith.specformat.model.SubagentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public class RuntimeCore {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final Logger log = LoggerFactory.getLogger(RuntimeCore.class);

	private final AgentPlatform platform;

	private final ReplyGuardrailChecker replyGuardrails = new ReplyGuardrailChecker();

	private final TypedObjectGuardrailChecker typedObjectGuardrails = new TypedObjectGuardrailChecker();

	private final SkillKnowledgeAlignmentChecker skillAlignment = new SkillKnowledgeAlignmentChecker();

	// Ingested sources by the deployed agent's name: a resumed process — possibly
	// restored after a restart — carries its agent, and the spec whose guardrails the
	// resumed output must satisfy is the one that agent came from.
	private final Map<String, IngestedSource> ingestedByAgent = new ConcurrentHashMap<>();

	private final AgentSpecReader reader = new AgentSpecReader();

	private final AgentSpecTypeMapper typeMapper = new AgentSpecTypeMapper();

	private final StepSpecAssembler assembler = new StepSpecAssembler();

	private final PlannerResolver plannerResolver = new PlannerResolver();

	private final TrustTierPolicy tierPolicy = new TrustTierPolicy();

	/**
	 * Not read from config: embedded hosts (studio, A2A) ingest without booting the CLI
	 * that would read the property.
	 */
	private final SkillScriptExecutionEngine scriptEngine;

	/**
	 * Passed by the host like scriptEngine: a run happens wherever it was built, not
	 * where a CLI property was read.
	 */
	private final Budget budget;

	/**
	 * The skills folder scanned for the skills every step of every agent may use; null
	 * falls back to {@link EmbabelSmithProperties#DEFAULT_SKILLS_DIR}, passed by the host
	 * like scriptEngine.
	 */
	private final String skillsDir;

	public RuntimeCore(AgentPlatform platform) {
		this(platform, null);
	}

	public RuntimeCore(AgentPlatform platform, SkillScriptExecutionEngine scriptEngine) {
		this(platform, scriptEngine, null);
	}

	public RuntimeCore(AgentPlatform platform, SkillScriptExecutionEngine scriptEngine, Budget budget) {
		this(platform, scriptEngine, budget, null);
	}

	public RuntimeCore(AgentPlatform platform, SkillScriptExecutionEngine scriptEngine, Budget budget,
			String skillsDir) {
		this.platform = platform;
		this.scriptEngine = scriptEngine;
		this.budget = (budget != null) ? budget : Budget.DEFAULT;
		this.skillsDir = skillsDir;
	}

	public IngestedSource ingest(ResolvedSpecSource source) {
		return ingest(source, null);
	}

	// The model and the role are pinned onto staged step specs; an ingest never rewrites
	// the source it was given.
	public IngestedSource ingest(ResolvedSpecSource source, String model) {
		return ingest(source, model, null);
	}

	public IngestedSource ingest(ResolvedSpecSource source, String model, String role) {
		List<AgentSpec> specs = new ArrayList<>();
		List<IngestedSource.ExcludedSpec> excluded = new ArrayList<>();
		List<ResolvedSpec> deployed = new ArrayList<>();
		for (ResolvedSpec resolved : source.specs()) {
			AgentSpec spec;
			try {
				spec = this.reader.read(resolved.root());
			}
			catch (IOException ex) {
				throw new IllegalStateException("Failed to read agent spec '" + resolved.name() + "' from source '"
						+ source.origin().uri() + "': " + ex.getMessage(), ex);
			}
			// A spec the lifecycle state machine retired is out of the library, so it is
			// not deployed at all: left in the platform its actions stay plannable from
			// a live spec's goal. No sidecar is no state recorded, which stays runnable.
			if (LifecycleSidecar.retired(resolved.root())) {
				excluded.add(new IngestedSource.ExcludedSpec(spec.name(), spec.goal().name(), producedTypeNames(spec),
						LifecycleSidecar.declaredState(resolved.root()).orElse(null)));
			}
			else {
				specs.add(spec);
				deployed.add(resolved);
			}
		}
		if (specs.isEmpty()) {
			// A spec the validator turned away is left out of the result with a warning
			// naming it and the reason, and on this path nothing later gets to print it:
			// the run ends here. So the refusal rides on the message that ends it, which
			// is the only place a reader of a four-second exit 1 will look.
			throw new IllegalStateException("spec source '" + source.origin().uri() + "' contains no agent specs"
					+ retiredNote(excluded) + refusedNote(source.warnings()));
		}
		checkGoalNameCollisions(specs);

		DataDictionary types = this.platform
			.plus(DataDictionary.fromDomainTypes("embabel-smith-spec-types", combinedTypes(specs)));

		Path stepsDir;
		try {
			Path staged = Files.createTempDirectory("embabel-smith-steps-");
			// The step repository reads these files lazily for the deployed agent's life,
			// long after ingest returns: StagedDirs owns the directory until the exit.
			StagedDirs.track(staged);
			stepsDir = this.assembler.assemble(deployed.stream().map(ResolvedSpec::root).toList(), staged, model, role);
		}
		catch (IOException ex) {
			throw new IllegalStateException(
					"Failed to assemble step specs from source '" + source.origin().uri() + "': " + ex.getMessage(),
					ex);
		}

		String suffix = Long.toHexString(System.nanoTime());
		Map<String, AgentSpecReferences> referencesByStep = referencesOf(specs, deployed);
		RuntimeSkills runtimeSkills = RuntimeSkills.at(this.skillsDir, runtimeSkillsEngine(this.scriptEngine, specs));
		List<String> subagentNotes = new ArrayList<>();
		List<Tool> subagentTools = subagentTools(specs, types, subagentNotes);
		registerSubagentTargets(specs, deployed, types, referencesByStep, runtimeSkills, subagentTools, subagentNotes,
				suffix, model, role);
		// The smith goal and form step types are registered so the repository's mapper
		// resolves the step types the assembler writes for an export-carrying goal and a
		// form step.
		ReferenceAwareStepSpecRepository steps = new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(stepsDir.toString(), List.of(SmithGoalSpec.class, SmithFormStepSpec.class)),
				referencesByStep, runtimeSkills.reference());
		// The subagent tools are what the source answers with; emit offers a step only
		// the tools its own staged list names, which the assembler merged the names into.
		StepSpecAgentScopeBuilder builder = new StepSpecAgentScopeBuilder("embabel-smith-spec-scope-" + suffix,
				this.platform, steps, types, List.of(), subagentTools);
		Agent agent = builder.deploy()
			.createAgent("embabel-smith-spec-agent-" + suffix, "spec", "agent specs from " + source.origin().uri());
		this.platform.deploy(agent);
		// Read after the deploy: the scope builder is what asks the repository for its
		// steps, so a declaration that resolved to nothing is only known once it has.
		// The alignment checker's prescription source: the skill documents this ingest
		// saw, held in memory so a post-run edit cannot move what the check reads.
		IngestedSource ingested = new IngestedSource(source, specs, excluded, agent,
				report(source.warnings(), referencesByStep, runtimeSkills, steps.attached(), steps.unresolved(),
						steps.scriptsOffered(), steps.formsOffered(), unresolvedRoles(specs),
						modelNotes(specs, model, role), subagentNotes),
				SkillPrescriptions.snapshot(deployed, runtimeSkills.folder()));
		this.ingestedByAgent.put(agent.getName(), ingested);
		return ingested;
	}

	private Map<String, AgentSpecReferences> referencesOf(List<AgentSpec> specs, List<ResolvedSpec> deployed) {
		Map<String, AgentSpecReferences> byStep = new LinkedHashMap<>();
		for (int i = 0; i < specs.size(); i++) {
			AgentSpec spec = specs.get(i);
			List<ReferenceSpec> declarations = spec.steps()
				.stream()
				.flatMap((step) -> step.references().stream())
				.filter(ReferenceSpec::isDeclaration)
				.distinct()
				.toList();
			AgentSpecReferences references = AgentSpecReferences.at(deployed.get(i).root(), spec.name(), declarations,
					Set.of(), sideEffectGuarded(this.scriptEngine, spec));
			for (ActionStepSpec step : spec.steps()) {
				byStep.putIfAbsent(step.name(), references);
			}
		}
		return byStep;
	}

	// The platform builds the toolCallInspectors internally per step, so a spec's
	// side-effect guardrails are enforced here, by wrapping the engine the spec's skills
	// will run in. A spec that declares none is handed the engine unchanged.
	private SkillScriptExecutionEngine sideEffectGuarded(SkillScriptExecutionEngine engine, AgentSpec spec) {
		List<GuardrailSpec> sideEffect = new ArrayList<>();
		addSideEffectDeterministic(sideEffect, spec.guardrails());
		for (ActionStepSpec step : spec.steps()) {
			addSideEffectDeterministic(sideEffect, step.guardrails());
		}
		return sideEffectGuarded(engine, sideEffect);
	}

	// The runtime's own skills folder rides every step of every agent, so its scripts run
	// under the union of the source's side-effect rails rather than none. Package-private
	// so a test can pin the engine runtime-wide skills are handed.
	static SkillScriptExecutionEngine runtimeSkillsEngine(SkillScriptExecutionEngine engine, List<AgentSpec> specs) {
		List<GuardrailSpec> sideEffect = new ArrayList<>();
		for (AgentSpec spec : specs) {
			addSideEffectDeterministic(sideEffect, spec.guardrails());
			for (ActionStepSpec step : spec.steps()) {
				addSideEffectDeterministic(sideEffect, step.guardrails());
			}
		}
		return sideEffectGuarded(engine, sideEffect);
	}

	private static SkillScriptExecutionEngine sideEffectGuarded(SkillScriptExecutionEngine engine,
			List<GuardrailSpec> sideEffect) {
		if ((engine == null) || sideEffect.isEmpty()) {
			return engine;
		}
		return new SideEffectGuardrailEngine(engine, GuardRailFactory.buildSeamRails(sideEffect));
	}

	private static void addSideEffectDeterministic(List<GuardrailSpec> into, List<GuardrailSpec> declared) {
		if (declared == null) {
			return;
		}
		for (GuardrailSpec spec : declared) {
			if (!spec.targetsSideEffect()) {
				continue;
			}
			if (spec.isDeterministic()) {
				into.add(spec);
			}
			else if (spec.isModelBased()) {
				log.warn("Skipping model-based guardrail '{}' at the side-effect seam — enforcement is pending",
						spec.concern());
			}
		}
	}

	// --- subagent composition -------------------------------------------------

	/**
	 * The tools the source's subagent declarations build: one tool per distinct declared
	 * name — a {@link Subagent} where the consuming type binds a class, a smith-built
	 * delegating tool where it is a declared dynamic type.
	 * @param specs the ingested specs
	 * @param types the source's data dictionary
	 * @param notes the report lines the declarations leave
	 * @return the tools for the scope builder's tools slot
	 */
	private List<Tool> subagentTools(List<AgentSpec> specs, DataDictionary types, List<String> notes) {
		List<Tool> tools = new ArrayList<>();
		Set<String> built = new HashSet<>();
		for (AgentSpec spec : specs) {
			for (ActionStepSpec step : spec.steps()) {
				if (step.subagents() == null) {
					continue;
				}
				for (SubagentSpec subagent : step.subagents()) {
					String name = subagent.name();
					if ((name == null) || name.isBlank() || !built.add(name)) {
						continue;
					}
					DomainType consuming = resolveConsumingType(subagent.consuming(), types);
					if (consuming == null) {
						notes.add("step '" + step.name() + "' names subagent '" + name + "' consuming '"
								+ subagent.consuming()
								+ "', a type the call has no class to bind; no tool is offered for it");
						continue;
					}
					if (consuming instanceof DynamicType dynamic) {
						tools.add(subagentDelegate(name, dynamic));
					}
					else {
						tools.add(Subagent.byName(name).consuming(((JvmType) consuming).getClazz()));
					}
				}
			}
		}
		return tools;
	}

	// A consuming type binds when the dictionary or the classpath answers it: a framework
	// type or a classpath class binds directly; a declared dynamic type has no class, so
	// the delegating tool carries the call instead.
	private static DomainType resolveConsumingType(String consuming, DataDictionary types) {
		if ((consuming == null) || consuming.isBlank()) {
			return new JvmType(UserInput.class);
		}
		for (DomainType candidate : types.getDomainTypes()) {
			if (candidate.getName().equals(consuming)) {
				return candidate;
			}
		}
		for (DomainType candidate : types.getDomainTypes()) {
			if (simpleName(candidate.getName()).equals(consuming)) {
				return candidate;
			}
		}
		try {
			return new JvmType(Class.forName(consuming));
		}
		catch (ClassNotFoundException ex) {
			return null;
		}
	}

	// The declared dynamic consuming type has no class for Subagent.consuming, so a
	// smith-built tool carries the call instead: the type's properties are the argument
	// schema the calling model sees, and the value a call carries rides to the target as
	// a map tagged with the type's name.
	private Tool subagentDelegate(String name, DynamicType consuming) {
		String variable = variableNameFor(consuming.getName());
		return Tool.create(name, "Delegate to agent '" + name + "'", Tool.InputSchema.of(consuming),
				(args) -> runSubagentTarget(name, variable, consuming, args));
	}

	// The target runs as a child of the caller's process — a spawned blackboard, the
	// run's channel and listeners, the shape Subagent spawns — with the tagged value
	// bound under the default name and the name the platform derives for the declared
	// type, so the target's plan reads it by either.
	private Tool.Result runSubagentTarget(String name, String variable, DynamicType consuming, String args) {
		AgentProcess parent = AgentProcess.get();
		if (parent == null) {
			throw new IllegalStateException(
					"No parent agent process found. Subagent must be called within an agent context.");
		}
		Map<String, Object> value;
		try {
			value = MAPPER.readValue(args, new TypeReference<Map<String, Object>>() {
			});
			value.put(DomainInstanceKt.TYPE_NAME_KEY, consuming.getName());
		}
		catch (JacksonException ex) {
			return Tool.Result.error("Error parsing subagent input: " + ex.getMessage(), ex);
		}
		Agent target = this.platform.agents()
			.stream()
			.filter((agent) -> agent.getName().equals(name))
			.findFirst()
			.orElseThrow(() -> new IllegalArgumentException("Subagent '" + name + "' not found; available agents: "
					+ this.platform.agents().stream().map(Agent::getName).toList()));
		Map<String, Object> bindings = new LinkedHashMap<>();
		bindings.put(IoBinding.DEFAULT_BINDING, value);
		bindings.put(variable, value);
		try {
			AgentProcess process = this.platform.runAgentFrom(target, childProcessOptions(parent), bindings);
			AgentProcessExecution execution = AgentProcessExecution.Companion.fromProcessStatus(value, process);
			return Tool.Result.withArtifact(PromptedTextCommunicator.INSTANCE.communicateResult(execution),
					execution.getOutput());
		}
		catch (ProcessExecutionException failure) {
			if (failure instanceof ProcessWaitingException waiting) {
				return Tool.Result.text(PromptedTextCommunicator.INSTANCE.communicateAwaitable(target, waiting));
			}
			return Tool.Result.error("Subagent '" + name + "' did not complete: " + failure.getMessage(), failure);
		}
	}

	// The child process options mirror what Subagent spawns from its parent.
	private static ProcessOptions childProcessOptions(AgentProcess parent) {
		return ProcessOptions.DEFAULT.withBlackboard(parent.getProcessContext().getBlackboard().spawn())
			.withVerbosity(parent.getProcessOptions().getVerbosity())
			.withOutputChannel(parent.getProcessContext().getOutputChannel())
			.withIdentities(parent.getProcessOptions().getIdentities())
			.withListeners(parent.getProcessOptions().getListeners());
	}

	// A declared subagent name answers to a spec of the source — by spec name, then by
	// the goal name it exports — and that spec deploys as a named agent so the call
	// resolves through the platform. The source agent stays the planning surface: the
	// named agent exists for resolution, not for planning.
	private void registerSubagentTargets(List<AgentSpec> specs, List<ResolvedSpec> deployed, DataDictionary types,
			Map<String, AgentSpecReferences> referencesByStep, RuntimeSkills runtimeSkills, List<Tool> subagentTools,
			List<String> notes, String suffix, String model, String role) {
		Map<String, ResolvedSpec> bySpecName = new LinkedHashMap<>();
		Map<String, ResolvedSpec> byGoalName = new LinkedHashMap<>();
		for (int i = 0; i < specs.size(); i++) {
			AgentSpec spec = specs.get(i);
			bySpecName.putIfAbsent(spec.name(), deployed.get(i));
			byGoalName.putIfAbsent(spec.goal().name(), deployed.get(i));
		}
		Set<String> registered = new HashSet<>();
		for (AgentSpec spec : specs) {
			for (ActionStepSpec step : spec.steps()) {
				if (step.subagents() == null) {
					continue;
				}
				for (SubagentSpec subagent : step.subagents()) {
					String name = subagent.name();
					if ((name == null) || name.isBlank() || !registered.add(name)) {
						continue;
					}
					ResolvedSpec target = bySpecName.get(name);
					if (target == null) {
						target = byGoalName.get(name);
					}
					if (target == null) {
						notes.add("step '" + step.name() + "' names subagent '" + name
								+ "', which no spec of the source carries; the call resolves only if the platform already answers an agent under that name");
						continue;
					}
					deployNamedTarget(target, name, types, referencesByStep, runtimeSkills, subagentTools, suffix,
							model, role);
				}
			}
		}
	}

	private void deployNamedTarget(ResolvedSpec target, String registeredName, DataDictionary types,
			Map<String, AgentSpecReferences> referencesByStep, RuntimeSkills runtimeSkills, List<Tool> subagentTools,
			String suffix, String model, String role) {
		Path stepsDir;
		try {
			Path staged = Files.createTempDirectory("embabel-smith-subagent-");
			// The subagent's step repository reads these files lazily for its life:
			// StagedDirs owns the directory until the exit.
			StagedDirs.track(staged);
			stepsDir = this.assembler.assemble(List.of(target.root()), staged, model, role);
		}
		catch (IOException ex) {
			throw new IllegalStateException(
					"Failed to assemble the subagent target '" + target.name() + "': " + ex.getMessage(), ex);
		}
		ReferenceAwareStepSpecRepository steps = new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(stepsDir.toString(), List.of(SmithGoalSpec.class, SmithFormStepSpec.class)),
				referencesByStep, runtimeSkills.reference());
		StepSpecAgentScopeBuilder builder = new StepSpecAgentScopeBuilder(
				"embabel-smith-subagent-scope-" + registeredName + "-" + suffix, this.platform, steps, types, List.of(),
				subagentTools);
		this.platform
			.deploy(builder.deploy().createAgent(registeredName, "spec", "subagent target '" + target.name() + "'"));
	}

	private static String simpleName(String typeName) {
		return typeName.substring(typeName.lastIndexOf('.') + 1);
	}

	private RunReport report(List<String> dropped, Map<String, AgentSpecReferences> referencesByStep,
			RuntimeSkills runtimeSkills, List<String> attached, List<String> unresolved, List<String> scriptOffer,
			List<String> formOffer, List<String> unresolvedRoles, List<String> modelNotes, List<String> subagentNotes) {
		List<String> lines = new ArrayList<>(dropped);
		for (AgentSpecReferences references : referencesByStep.values().stream().distinct().toList()) {
			lines.addAll(references.notes());
		}
		lines.addAll(runtimeSkills.notes());
		lines.addAll(attached);
		lines.addAll(scriptOffer);
		lines.addAll(formOffer);
		lines.addAll(unresolved);
		lines.addAll(unresolvedRoles);
		lines.addAll(modelNotes);
		lines.addAll(subagentNotes);
		return new RunReport(lines);
	}

	// The run's pin overwrites a step-declared model: the report names the model each
	// declaring step actually runs with, so the overwrite is never silent. A pinned role
	// is the weaker pin — a declared model outranks it — so the report also says when
	// the role pin does not land.
	private List<String> modelNotes(List<AgentSpec> specs, String model, String role) {
		List<String> lines = new ArrayList<>();
		boolean hasModel = (model != null) && !model.isBlank();
		boolean hasRole = (role != null) && !role.isBlank();
		if (!hasModel && !hasRole) {
			return lines;
		}
		if (hasModel && hasRole) {
			lines.add("the run is pinned to model '" + model + "' and role '" + role
					+ "'; a pinned model outranks a pinned role, so the role changes no step");
		}
		for (AgentSpec spec : specs) {
			for (ActionStepSpec step : spec.steps()) {
				LlmSpec llm = step.llm();
				if (llm == null) {
					continue;
				}
				String line;
				if (hasModel && (llm.model() != null)) {
					line = "step '" + step.name() + "' declares model '" + llm.model() + "'; the run is pinned to '"
							+ model + "', so the step runs with '" + model + "'";
				}
				else if (hasRole && !hasModel && (llm.model() != null)) {
					line = "step '" + step.name() + "' declares model '" + llm.model()
							+ "'; the run is pinned to role '" + role
							+ "', but a declared model outranks a pinned role, so the step runs with '" + llm.model()
							+ "'";
				}
				else if (hasRole && !hasModel && (llm.role() != null)) {
					line = "step '" + step.name() + "' declares role '" + llm.role() + "'; the run is pinned to role '"
							+ role + "', so the step runs with role '" + role + "'";
				}
				else {
					continue;
				}
				if (!lines.contains(line)) {
					lines.add(line);
				}
			}
		}
		return lines;
	}

	// A role nothing answers leaves an empty tool loop a log cannot tell from a model
	// choosing not to use a tool.
	private List<String> unresolvedRoles(List<AgentSpec> specs) {
		List<String> available = this.platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map(ToolGroupDescription::getRole)
			.toList();
		List<String> lines = new ArrayList<>();
		for (AgentSpec spec : specs) {
			for (ActionStepSpec step : spec.steps()) {
				List<String> unanswered = step.toolGroups()
					.stream()
					.filter((role) -> !available.contains(role))
					.toList();
				if (!unanswered.isEmpty()) {
					String line = "step '" + step.name() + "' declares " + unanswered + ", registered nothing from "
							+ unanswered.stream().map((role) -> role + ": no tool group answers the role").toList()
							+ "; the roles this platform resolves are " + available;
					if (!lines.contains(line)) {
						lines.add(line);
					}
				}
			}
		}
		return lines;
	}

	// The platform rethrows action errors rather than recording them, so this converts
	// them to a failed outcome.
	public RunOutcome run(IngestedSource ingested, String goalName, String input, String plannerOverride,
			TrustTier tier) {
		return run(ingested, goalName, input, plannerOverride, tier, null);
	}

	// A listener rides the run's own ProcessOptions, so it hears only this process's
	// events — a host following the run live needs no correlation of its own.
	public RunOutcome run(IngestedSource ingested, String goalName, String input, String plannerOverride,
			TrustTier tier, AgenticEventListener listener) {
		checkLifecycle(ingested, goalName);
		AgentSpec goalSpec = ingested.specForGoal(goalName);
		checkTier(ingested.specs(), tier);
		PlannerResolver.Decision choice = this.plannerResolver.decide(plannerOverride, goalSpec);
		PlannerType planner = choice.planner();

		Goal goal = findGoal(ingested.agent(), goalName);
		Agent goalAgent = ingested.agent().withSingleGoal(goal);
		this.platform.deploy(goalAgent);

		try {
			ProcessOptions options = ProcessOptions.DEFAULT.withBudget(this.budget).withPlannerType(planner);
			if (listener != null) {
				options = options.withListener(listener);
			}
			// A budget on its own stops nothing on 1.5.4 — see
			// RunBounds#terminationPolicy —
			// so a run whose operator moved one of the three knobs also gets the policy
			// that enforces it. An untouched boot hands the platform its own options
			// unchanged.
			EarlyTerminationPolicy policy = RunBounds.terminationPolicy(this.budget);
			if (policy != null) {
				options = options.withAdditionalEarlyTerminationPolicy(policy);
			}
			AgentProcess process = this.platform.runAgentFrom(goalAgent, options, startingData(goal, input));
			RunOutcome result = outcome(process, goal, planner, choice, ingested);
			// The spec's reply guardrails never reach the platform's assistant-message
			// enforcement, so they are checked here against the delivered output.
			this.replyGuardrails.check(goalSpec, result.output(), process.getBlackboard());
			// Typed-object guardrails inspect the converted objects off the blackboard,
			// the post-conversion seam reachable by a Java host on 1.5.6. Only a
			// delivered
			// run has something converted to inspect: a parked run's blackboard holds
			// intermediates, and a failed run must keep its own failure message, so the
			// check is gated on delivery.
			if (result.success()) {
				this.typedObjectGuardrails.check(goalSpec, process.getBlackboard());
				// The alignment check reads the run's typed evidence off the blackboard
				// and
				// checks the delivered output against the prescription the ingest
				// snapshotted.
				this.skillAlignment.check(goalSpec, result.output(), process.getBlackboard(), ingested.prescriptions());
			}
			return result;
		}
		catch (GuardRailViolationException ex) {
			return new RunOutcome(null, false, null, ex.getMessage(), planner.name(), choice);
		}
		catch (RuntimeException ex) {
			return new RunOutcome(null, false, null, "Goal '" + goalName + "' run aborted: " + ex.getMessage(),
					planner.name(), choice);
		}
	}

	// Resuming a run parked at a form step: the platform finds the process by id — a
	// live one, or one a snapshot store restores after a restart — and the submission
	// binds the declared output type, completing the goal.
	public RunOutcome resume(String processId, Map<String, Object> submitted) {
		AgentProcess process = this.platform.getAgentProcess(processId);
		if (process == null) {
			throw new IllegalStateException("no agent process with id " + processId + " is known to the platform");
		}
		return resume(process, submitted);
	}

	// The park leg's resumption: the process may have been restored from a snapshot, so
	// this takes the process itself rather than looking it up by id.
	RunOutcome resume(AgentProcess process, Map<String, Object> submitted) {
		if (!(process.lastResult() instanceof FormAwaitable awaitable)) {
			throw new IllegalStateException("process " + process.getId() + " is not parked at a form step (status: "
					+ process.getStatus() + ")");
		}
		checkResumeLifecycle(process);
		FormSubmission submission = new FormSubmission(awaitable.getPayload().getId(), new LinkedHashMap<>(submitted),
				UUID.randomUUID().toString(), Instant.now());
		FormResponse response = new FormResponse(UUID.randomUUID().toString(), awaitable.getId(), submission, false,
				Instant.now());
		awaitable.onResponse(response, process);
		process.run();
		return resumedOutcome(process);
	}

	private RunOutcome resumedOutcome(AgentProcess process) {
		if (process.getStatus() == AgentProcessStatusCode.COMPLETED) {
			Object last = process.lastResult();
			if (last != null) {
				var model = MAPPER.valueToTree(last);
				String delivered = jsonText(model);
				AgentSpec spec = guardrailSpecFor(process);
				if (spec == null) {
					// Fail closed: a delivered output with no resolvable guardrail spec
					// is not delivered unchecked — the run fails instead.
					return new RunOutcome(process, false, null, null, "Resumed process " + process.getId()
							+ " has no ingested spec to check its delivered output against; the output is not delivered unchecked",
							null, null);
				}
				try {
					checkDeliveredOutput(spec, process, delivered);
				}
				catch (GuardRailViolationException ex) {
					return new RunOutcome(null, false, null, ex.getMessage(), null, null);
				}
				return new RunOutcome(process, true, delivered, model, null, null, null);
			}
		}
		return new RunOutcome(process, false, null, null,
				"The resumed run did not complete (status=" + process.getStatus().name() + ")", null, null);
	}

	// A resumed run delivers like any other run, so its output is checked the way run()
	// checks it: the reply rails against the delivered text and the blackboard, the
	// typed-object rails against the blackboard's converted objects, the alignment check
	// against the prescription the run's ingest snapshotted.
	private void checkDeliveredOutput(AgentSpec spec, AgentProcess process, String delivered) {
		this.replyGuardrails.check(spec, delivered, process.getBlackboard());
		this.typedObjectGuardrails.check(spec, process.getBlackboard());
		this.skillAlignment.check(spec, delivered, process.getBlackboard(), prescriptionsFor(process));
	}

	// The prescription snapshot the resumed run's ingest took: a process no known ingest
	// carries has none, and the alignment check then has no verdict to reach.
	private SkillPrescriptions prescriptionsFor(AgentProcess process) {
		IngestedSource ingested = this.ingestedByAgent.get(process.getAgent().getName());
		return (ingested != null) ? ingested.prescriptions() : SkillPrescriptions.empty();
	}

	// The spec the resumed process ran: the ingested source its agent came from, resolved
	// by the goal the process ran. A process no known ingest carries — a core that did
	// not ingest this source — has no spec to check against.
	private AgentSpec guardrailSpecFor(AgentProcess process) {
		IngestedSource ingested = this.ingestedByAgent.get(process.getAgent().getName());
		if ((ingested == null) || (process.getGoal() == null)) {
			return null;
		}
		String goalName = process.getGoal().getName();
		return ingested.specs()
			.stream()
			.filter((spec) -> (spec.goal() != null) && goalName.equals(spec.goal().name()))
			.findFirst()
			.orElse(null);
	}

	// Retirement is decided at ingest time, so a run parked before its spec was retired
	// carries the pre-retirement source. Resume re-reads the spec's current sidecar, so
	// retiring a spec revokes the runs parked against it the way a fresh run of the
	// retired goal is blocked.
	private void checkResumeLifecycle(AgentProcess process) {
		if (process.getAgent() == null) {
			return;
		}
		AgentSpec spec = guardrailSpecFor(process);
		if (spec == null) {
			return;
		}
		IngestedSource ingested = this.ingestedByAgent.get(process.getAgent().getName());
		if ((ingested == null) || (ingested.source() == null)) {
			return;
		}
		Path root = ingested.source()
			.specs()
			.stream()
			.filter((resolved) -> spec.name().equals(resolved.name()))
			.map(ResolvedSpec::root)
			.findFirst()
			.orElse(null);
		if ((root != null) && LifecycleSidecar.retired(root)) {
			throw new LifecycleBlockedException(spec.name(), process.getGoal().getName());
		}
	}

	public List<DomainType> combinedTypes(List<AgentSpec> specs) {
		List<DomainType> types = new ArrayList<>();
		types.add(new JvmType(UserInput.class));
		types.add(new JvmType(BackgroundMessage.class));
		Set<String> seen = new HashSet<>();
		for (AgentSpec spec : specs) {
			for (DynamicType type : this.typeMapper.toDynamicTypes(spec)) {
				if (seen.add(type.getName())) {
					types.add(type);
				}
			}
		}
		return types;
	}

	// A retired spec's goal must read as the policy block it is, not as a goal nobody
	// exported.
	private void checkLifecycle(IngestedSource ingested, String goalName) {
		if (!ingested.goalNames().contains(goalName)) {
			ingested.excludedSpecForGoal(goalName).ifPresent((excluded) -> {
				throw new LifecycleBlockedException(excluded.name(), goalName);
			});
		}
	}

	private void checkGoalNameCollisions(List<AgentSpec> specs) {
		Map<String, List<String>> goalToSpecs = new LinkedHashMap<>();
		for (AgentSpec spec : specs) {
			goalToSpecs.computeIfAbsent(spec.goal().name(), (key) -> new ArrayList<>()).add(spec.name());
		}
		for (Map.Entry<String, List<String>> entry : goalToSpecs.entrySet()) {
			if (entry.getValue().size() > 1) {
				throw new IllegalStateException(
						"duplicate goal name '" + entry.getKey() + "' is exported by multiple specs: "
								+ entry.getValue() + "; a source cannot ingest them unambiguously");
			}
		}
	}

	private static String retiredNote(List<IngestedSource.ExcludedSpec> excluded) {
		return excluded.isEmpty() ? ""
				: " (excluded as retired: " + excluded.stream().map(IngestedSource.ExcludedSpec::name).toList() + ")";
	}

	// A type produced only by a retired spec is named so the failure does not read as a
	// wrong input.
	private static String retiredProducerNote(IngestedSource ingested, List<String> unmet) {
		List<String> named = new ArrayList<>();
		for (String condition : unmet) {
			String typeName = typeNameOf(condition);
			for (IngestedSource.ExcludedSpec excluded : ingested.excluded()) {
				if (excluded.producedTypeNames().contains(typeName) && nobodyDeployedProduces(ingested, typeName)) {
					String state = (excluded.state() != null) ? excluded.state() : "retired";
					named.add("'" + typeName + "' is produced only by spec '" + excluded.name() + "', excluded as "
							+ state + " — the capability existed and the lifecycle policy took it out of the"
							+ " library, so it is not missing from the input");
				}
			}
		}
		return named.isEmpty() ? "" : " " + String.join("; ", named) + ".";
	}

	// A condition key is binding:Type, so only the type half compares against what a spec
	// produces.
	private static String typeNameOf(String condition) {
		int separator = condition.lastIndexOf(':');
		return (separator < 0) ? condition : condition.substring(separator + 1);
	}

	private static boolean nobodyDeployedProduces(IngestedSource ingested, String typeName) {
		return ingested.specs().stream().noneMatch((spec) -> producedTypeNames(spec).contains(typeName));
	}

	// Steps' outputs only — the goal's own output type is an unmet precondition, not a
	// product.
	private static List<String> producedTypeNames(AgentSpec spec) {
		List<String> produced = new ArrayList<>();
		for (ActionStepSpec step : spec.steps()) {
			if (notBlank(step.outputTypeName()) && !produced.contains(step.outputTypeName())) {
				produced.add(step.outputTypeName());
			}
		}
		return List.copyOf(produced);
	}

	private static boolean notBlank(String value) {
		return value != null && !value.isBlank();
	}

	private static String refusedNote(List<String> warnings) {
		return warnings.isEmpty() ? "" : " (refused by the source: " + String.join("; ", warnings) + ")";
	}

	private void checkTier(List<AgentSpec> specs, TrustTier tier) {
		List<TrustTierPolicy.Violation> violations = this.tierPolicy.violations(specs, tier);
		if (!violations.isEmpty()) {
			throw new TrustTierBlockedException(tier, violations);
		}
	}

	// The run's process data: the UserInput entry the string always carries, plus a value
	// for each starting type the goal declares beyond it when it resolves to a class —
	// a dynamic declaration has no class to carry (a named residual, research 06). A
	// declared domain type is built from the same string by deserializing it, keyed by
	// the variable name the platform derives for the type, so a class-resolvable
	// domain-typed entry point runs from the run's input rather than from nothing.
	private static Map<String, Object> startingData(Goal goal, String input) {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("userInput", new UserInput(input));
		Set<Class<?>> starting = goal.getExport().getStartingInputTypes();
		if (starting != null) {
			for (Class<?> type : starting) {
				if (!UserInput.class.equals(type)) {
					data.put(variableNameFor(type), deserialize(input, type));
				}
			}
		}
		return data;
	}

	private static Object deserialize(String input, Class<?> type) {
		try {
			return MAPPER.readValue(input, type);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("the run input could not be read as the declared starting type '"
					+ type.getName() + "': " + ex.getMessage(), ex);
		}
	}

	// The variable name the platform derives for a type: the simple name in sentence
	// case, matching SmithGoalSpec's binding name so a declared type lands under the key
	// a plan reads it by.
	private static String variableNameFor(Class<?> type) {
		String simple = type.getSimpleName();
		if (simple.isEmpty()) {
			return simple;
		}
		if ((simple.length() > 1) && Character.isUpperCase(simple.charAt(0))
				&& Character.isUpperCase(simple.charAt(1))) {
			return simple;
		}
		return Character.toLowerCase(simple.charAt(0)) + simple.substring(1);
	}

	// The same derivation over a declared type name, so a dynamic consuming type's
	// value lands under the variable name the target's emit binds its input by.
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

	private Goal findGoal(Agent agent, String name) {
		return agent.getGoals()
			.stream()
			.filter((goal) -> name.equals(goal.getName()))
			.findFirst()
			.orElseThrow(
					() -> new IllegalStateException("goal '" + name + "' is not present in the deployed agent; goals: "
							+ agent.getGoals().stream().map(Goal::getName).toList()));
	}

	private RunOutcome outcome(AgentProcess process, Goal goal, PlannerType planner, PlannerResolver.Decision choice,
			IngestedSource ingested) {
		if (process.getStatus() == AgentProcessStatusCode.COMPLETED) {
			Object last = process.lastResult();
			if (last != null) {
				if (last instanceof BackgroundMessage message) {
					return new RunOutcome(process, true, message.getContent(), null, planner.name(), choice);
				}
				if (last instanceof String text) {
					return new RunOutcome(process, true, text, null, planner.name(), choice);
				}
				// A structured goal output rides the outcome as a tree, so a surface
				// binds
				// its widgets to the fields; the text form is the same tree as JSON,
				// never
				// the class's toString.
				var model = MAPPER.valueToTree(last);
				return new RunOutcome(process, true, jsonText(model), model, null, planner.name(), choice);
			}
		}
		// A run parked on an awaitable — a form step awaiting the operator's submission —
		// is not a failure: it is waiting. The outcome says so, and the process carries
		// the awaitable so a surface can render the form and resume the run.
		if (process.getStatus() == AgentProcessStatusCode.WAITING) {
			return new RunOutcome(process, false, null, null, parkedMessage(process, goal), planner.name(), choice);
		}
		return new RunOutcome(process, false, null, failureMessage(process, goal, ingested), planner.name(), choice);
	}

	private static String parkedMessage(AgentProcess process, Goal goal) {
		String awaited = "an operator response";
		if (process.lastResult() instanceof FormAwaitable awaitable) {
			awaited = "the operator's submission on the form '" + awaitable.getPayload().getTitle() + "'";
		}
		return "Goal '" + goal.getName() + "' is parked (status=WAITING): the run awaits " + awaited
				+ "; resume the process with the submitted values to continue.";
	}

	private static String jsonText(JsonNode model) {
		try {
			return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(model);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("the goal output could not be rendered as JSON", ex);
		}
	}

	private String failureMessage(AgentProcess process, Goal goal, IngestedSource ingested) {
		String status = process.getStatus().name();
		// The status code cannot tell a reader that a budget ran out — none of its values
		// names a bound — so the comparison is made here, from what the run spent. It is
		// appended to both shapes of failure because a bound can end either: a plan that
		// ran out of actions never satisfied the goal's preconditions, and a plan that
		// ran out of them with the goal still unmet looks exactly like a wrong input.
		String bound = boundClause(process);
		List<String> unmet = unmetPreconditions(process, goal);
		if (unmet != null) {
			return "Goal '" + goal.getName() + "' not achieved (status=" + status + "): unmet precondition(s) " + unmet
					+ "." + bound + retiredProducerNote(ingested, unmet)
					+ " If the input does not satisfy the spec's preconditions, the plan cannot reach the goal.";
		}
		StringBuilder message = new StringBuilder("Goal '").append(goal.getName())
			.append("' not achieved (status=")
			.append(status)
			.append(")");
		if (process.getFailureInfo() != null) {
			message.append(" Failure info: ").append(process.getFailureInfo());
		}
		message.append(bound);
		message.append(" If the input does not satisfy the spec's preconditions, the plan cannot reach the goal.");
		return message.toString();
	}

	private String boundClause(AgentProcess process) {
		String reached = RunBounds.stopReached(process, this.budget);
		return reached.isEmpty() ? "" : " " + reached;
	}

	private List<String> unmetPreconditions(AgentProcess process, Goal goal) {
		if (!(process.getLastWorldState() instanceof ConditionWorldState worldState)
				|| !(goal instanceof ConditionStep)) {
			return null;
		}
		List<String> unmet = new ArrayList<>();
		for (String precondition : ((ConditionStep) goal).getPreconditions().keySet()) {
			if (worldState.getState().get(precondition) != ConditionDetermination.TRUE) {
				unmet.add(precondition);
			}
		}
		return unmet.isEmpty() ? null : unmet;
	}

}
