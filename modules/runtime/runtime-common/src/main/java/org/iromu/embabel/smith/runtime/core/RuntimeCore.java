/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.api.common.PlannerType;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.Budget;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.EarlyTerminationPolicy;
import com.embabel.agent.core.Goal;
import com.embabel.agent.core.JvmType;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.core.ToolGroupDescription;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.agent.spec.StepSpecAgentScopeBuilder;
import com.embabel.agent.spec.model.BackgroundMessage;
import com.embabel.agent.spec.yml.YmlStepSpecRepository;
import com.embabel.plan.common.condition.ConditionDetermination;
import com.embabel.plan.common.condition.ConditionStep;
import com.embabel.plan.common.condition.ConditionWorldState;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;

public class RuntimeCore {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private final AgentPlatform platform;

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

	// The model is pinned onto staged step specs; an ingest never rewrites the source it
	// was given.
	public IngestedSource ingest(ResolvedSpecSource source, String model) {
		List<AgentSpec> packs = new ArrayList<>();
		List<IngestedSource.ExcludedPack> excluded = new ArrayList<>();
		List<ResolvedSpec> deployed = new ArrayList<>();
		for (ResolvedSpec resolved : source.packs()) {
			AgentSpec pack;
			try {
				pack = this.reader.read(resolved.root());
			}
			catch (IOException ex) {
				throw new IllegalStateException("Failed to read agent spec '" + resolved.name() + "' from source '"
						+ source.origin().uri() + "': " + ex.getMessage(), ex);
			}
			// A pack the lifecycle state machine retired is out of the library, so it is
			// not deployed at all: left in the platform its actions stay plannable from
			// a live pack's goal. No sidecar is no state recorded, which stays runnable.
			if (LifecycleSidecar.retired(resolved.root())) {
				excluded.add(new IngestedSource.ExcludedPack(pack.name(), pack.goal().name(), producedTypeNames(pack),
						LifecycleSidecar.declaredState(resolved.root()).orElse(null)));
			}
			else {
				packs.add(pack);
				deployed.add(resolved);
			}
		}
		if (packs.isEmpty()) {
			// A pack the validator turned away is left out of the result with a warning
			// naming it and the reason, and on this path nothing later gets to print it:
			// the run ends here. So the refusal rides on the message that ends it, which
			// is the only place a reader of a four-second exit 1 will look.
			throw new IllegalStateException("spec source '" + source.origin().uri() + "' contains no agent specs"
					+ retiredNote(excluded) + refusedNote(source.warnings()));
		}
		checkGoalNameCollisions(packs);

		DataDictionary types = this.platform
			.plus(DataDictionary.fromDomainTypes("embabel-smith-spec-types", combinedTypes(packs)));

		Path stepsDir;
		try {
			stepsDir = this.assembler.assemble(deployed.stream().map(ResolvedSpec::root).toList(),
					Files.createTempDirectory("embabel-smith-steps-"), model);
		}
		catch (IOException ex) {
			throw new IllegalStateException(
					"Failed to assemble step specs from source '" + source.origin().uri() + "': " + ex.getMessage(),
					ex);
		}

		String suffix = Long.toHexString(System.nanoTime());
		Map<String, PackReferences> referencesByStep = referencesOf(packs, deployed);
		RuntimeSkills runtimeSkills = RuntimeSkills.at(this.skillsDir, this.scriptEngine);
		ReferenceAwareStepSpecRepository steps = new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(stepsDir.toString(), List.of()), referencesByStep, runtimeSkills.reference());
		StepSpecAgentScopeBuilder builder = new StepSpecAgentScopeBuilder("embabel-smith-spec-scope-" + suffix,
				this.platform, steps, types, List.of(), List.of());
		Agent agent = builder.deploy()
			.createAgent("embabel-smith-spec-agent-" + suffix, "spec", "agent specs from " + source.origin().uri());
		this.platform.deploy(agent);
		// Read after the deploy: the scope builder is what asks the repository for its
		// steps, so a declaration that resolved to nothing is only known once it has.
		return new IngestedSource(source, packs, excluded, agent,
				report(source.warnings(), referencesByStep, runtimeSkills, steps.attached(), steps.unresolved(),
						steps.scriptsOffered(), steps.formsOffered(), unresolvedRoles(packs)));
	}

	private Map<String, PackReferences> referencesOf(List<AgentSpec> packs, List<ResolvedSpec> deployed) {
		Map<String, PackReferences> byStep = new LinkedHashMap<>();
		for (int i = 0; i < packs.size(); i++) {
			AgentSpec pack = packs.get(i);
			PackReferences references = PackReferences.at(deployed.get(i).root(), pack.name(), Set.of(),
					this.scriptEngine);
			for (ActionStepSpec step : pack.steps()) {
				byStep.putIfAbsent(step.name(), references);
			}
		}
		return byStep;
	}

	private RunReport report(List<String> dropped, Map<String, PackReferences> referencesByStep,
			RuntimeSkills runtimeSkills, List<String> attached, List<String> unresolved, List<String> scriptOffer,
			List<String> formOffer, List<String> unresolvedRoles) {
		List<String> lines = new ArrayList<>(dropped);
		for (PackReferences references : referencesByStep.values().stream().distinct().toList()) {
			lines.addAll(references.notes());
		}
		lines.addAll(runtimeSkills.notes());
		lines.addAll(attached);
		lines.addAll(scriptOffer);
		lines.addAll(formOffer);
		lines.addAll(unresolved);
		lines.addAll(unresolvedRoles);
		return new RunReport(lines);
	}

	// A role nothing answers leaves an empty tool loop a log cannot tell from a model
	// choosing not to use a tool.
	private List<String> unresolvedRoles(List<AgentSpec> packs) {
		List<String> available = this.platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map(ToolGroupDescription::getRole)
			.toList();
		List<String> lines = new ArrayList<>();
		for (AgentSpec pack : packs) {
			for (ActionStepSpec step : pack.steps()) {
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
		AgentSpec goalPack = ingested.packForGoal(goalName);
		checkTier(ingested.packs(), tier);
		PlannerResolver.Decision choice = this.plannerResolver.decide(plannerOverride, goalPack);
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
			AgentProcess process = this.platform.runAgentFrom(goalAgent, options,
					Map.of("userInput", new UserInput(input)));
			return outcome(process, goal, planner, choice, ingested);
		}
		catch (RuntimeException ex) {
			return new RunOutcome(null, false, null, "Goal '" + goalName + "' run aborted: " + ex.getMessage(),
					planner.name(), choice);
		}
	}

	public List<DomainType> combinedTypes(List<AgentSpec> packs) {
		List<DomainType> types = new ArrayList<>();
		types.add(new JvmType(UserInput.class));
		types.add(new JvmType(BackgroundMessage.class));
		Set<String> seen = new HashSet<>();
		for (AgentSpec pack : packs) {
			for (DynamicType type : this.typeMapper.toDynamicTypes(pack)) {
				if (seen.add(type.getName())) {
					types.add(type);
				}
			}
		}
		return types;
	}

	// A retired pack's goal must read as the policy block it is, not as a goal nobody
	// exported.
	private void checkLifecycle(IngestedSource ingested, String goalName) {
		if (!ingested.goalNames().contains(goalName)) {
			ingested.excludedPackForGoal(goalName).ifPresent((excluded) -> {
				throw new LifecycleBlockedException(excluded.name(), goalName);
			});
		}
	}

	private void checkGoalNameCollisions(List<AgentSpec> packs) {
		Map<String, List<String>> goalToPacks = new LinkedHashMap<>();
		for (AgentSpec pack : packs) {
			goalToPacks.computeIfAbsent(pack.goal().name(), (key) -> new ArrayList<>()).add(pack.name());
		}
		for (Map.Entry<String, List<String>> entry : goalToPacks.entrySet()) {
			if (entry.getValue().size() > 1) {
				throw new IllegalStateException(
						"duplicate goal name '" + entry.getKey() + "' is exported by multiple packs: "
								+ entry.getValue() + "; a source cannot ingest them unambiguously");
			}
		}
	}

	private static String retiredNote(List<IngestedSource.ExcludedPack> excluded) {
		return excluded.isEmpty() ? ""
				: " (excluded as retired: " + excluded.stream().map(IngestedSource.ExcludedPack::name).toList() + ")";
	}

	// A type produced only by a retired pack is named so the failure does not read as a
	// wrong input.
	private static String retiredProducerNote(IngestedSource ingested, List<String> unmet) {
		List<String> named = new ArrayList<>();
		for (String condition : unmet) {
			String typeName = typeNameOf(condition);
			for (IngestedSource.ExcludedPack excluded : ingested.excluded()) {
				if (excluded.producedTypeNames().contains(typeName) && nobodyDeployedProduces(ingested, typeName)) {
					String state = (excluded.state() != null) ? excluded.state() : "retired";
					named.add("'" + typeName + "' is produced only by pack '" + excluded.name() + "', excluded as "
							+ state + " — the capability existed and the lifecycle policy took it out of the"
							+ " library, so it is not missing from the input");
				}
			}
		}
		return named.isEmpty() ? "" : " " + String.join("; ", named) + ".";
	}

	// A condition key is binding:Type, so only the type half compares against what a pack
	// produces.
	private static String typeNameOf(String condition) {
		int separator = condition.lastIndexOf(':');
		return (separator < 0) ? condition : condition.substring(separator + 1);
	}

	private static boolean nobodyDeployedProduces(IngestedSource ingested, String typeName) {
		return ingested.packs().stream().noneMatch((pack) -> producedTypeNames(pack).contains(typeName));
	}

	// Steps' outputs only — the goal's own output type is an unmet precondition, not a
	// product.
	private static List<String> producedTypeNames(AgentSpec pack) {
		List<String> produced = new ArrayList<>();
		for (ActionStepSpec step : pack.steps()) {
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

	private void checkTier(List<AgentSpec> packs, TrustTier tier) {
		List<TrustTierPolicy.Violation> violations = this.tierPolicy.violations(packs, tier);
		if (!violations.isEmpty()) {
			throw new TrustTierBlockedException(tier, violations);
		}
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
		return new RunOutcome(process, false, null, failureMessage(process, goal, ingested), planner.name(), choice);
	}

	private static String jsonText(JsonNode model) {
		try {
			return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(model);
		}
		catch (JsonProcessingException ex) {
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
