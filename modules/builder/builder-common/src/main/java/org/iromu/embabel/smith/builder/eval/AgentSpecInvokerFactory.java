/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.Goal;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.spec.StepSpecAgentScopeBuilder;
import com.embabel.agent.spec.model.BackgroundMessage;
import com.embabel.agent.spec.yml.YmlStepSpecRepository;
import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

public class AgentSpecInvokerFactory implements InvokerFactory, MultiAgentSpecInvokerFactory {

	private final AgentPlatform platform;

	private final AgentSpecTypeMapper typeMapper = new AgentSpecTypeMapper();

	private final StepSpecAssembler assembler = new StepSpecAssembler();

	private final AgentSpecWriter writer = new AgentSpecWriter();

	public AgentSpecInvokerFactory(AgentPlatform platform) {
		this.platform = platform;
	}

	@Override
	public AgentSpecInvoker invokerFor(AgentSpec spec) {
		// A lone spec exports one goal, so the deployed agent already runs the right one.
		return invokerFor(List.of(spec), null, null, BuildObserver.NOOP);
	}

	@Override
	public AgentSpecInvoker invokerFor(AgentSpec spec, String model) {
		return invokerFor(List.of(spec), null, model, BuildObserver.NOOP);
	}

	@Override
	public AgentSpecInvoker invokerFor(AgentSpec spec, String model, BuildObserver observer) {
		return invokerFor(List.of(spec), null, model, observer);
	}

	@Override
	public AgentSpecInvoker invokerFor(MultiAgentSpec multiAgentSpec) {
		return invokerFor(multiAgentSpec.agents(), entryGoalName(multiAgentSpec), null, BuildObserver.NOOP);
	}

	@Override
	public AgentSpecInvoker invokerFor(MultiAgentSpec multiAgentSpec, String model) {
		return invokerFor(multiAgentSpec.agents(), entryGoalName(multiAgentSpec), model, BuildObserver.NOOP);
	}

	@Override
	public AgentSpecInvoker invokerFor(MultiAgentSpec multiAgentSpec, String model, BuildObserver observer) {
		return invokerFor(multiAgentSpec.agents(), entryGoalName(multiAgentSpec), model, observer);
	}

	private AgentSpecInvoker invokerFor(List<AgentSpec> specs, String goalName, String model, BuildObserver observer) {
		List<Path> specDirs = specs.stream().map(this::writeTempSpec).toList();
		DataDictionary types = this.platform
			.plus(DataDictionary.fromDomainTypes("builder-eval-types", this.typeMapper.allRuntimeTypes(specs)));
		Path stepsDir;
		try {
			Path staged = Files.createTempDirectory("builder-eval-steps-");
			// The eval agent's step repository reads these files lazily for its life, and
			// eval agents are never undeployed: StagedDirs owns the directory until the
			// exit.
			StagedDirs.track(staged);
			stepsDir = this.assembler.assemble(specDirs, staged, model);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to assemble step specs for eval: " + ex.getMessage(), ex);
		}
		finally {
			// The assembler reads the staged specs eagerly and writes the assembled steps
			// to
			// the steps directory; once it has run they are dead weight.
			specDirs.forEach(StagedDirs::deleteTree);
		}
		String suffix = Long.toHexString(System.nanoTime());
		// The last argument is the scope's tool list, and it stays empty: a step selects
		// from it by a `tools:` name ActionStepSpec cannot express, so a wired tool is
		// unreachable. The validator arrives as the `validate` group instead — see
		// tools/ValidationToolGroup. The fifth argument, the scope's own
		// ToolGroupDescription list, is unchanged.
		StepSpecAgentScopeBuilder builder = new StepSpecAgentScopeBuilder("builder-eval-scope-" + suffix, this.platform,
				new YmlStepSpecRepository(stepsDir.toString(), List.of()), types, List.of(), List.of());
		Agent agent = builder.deploy()
			.createAgent("builder-eval-agent-" + suffix, "eval-spec", "Builder eval: " + specs.get(0).name());
		Agent goalAgent = (null != goalName) ? withGoal(agent, goalName) : agent;
		this.platform.deploy(goalAgent);
		// The run's own execution rides the build's observability: each notable event of
		// the process — step, tool, model call, achieved goal — becomes one build line.
		AgenticEventListener runEvents = new BuildRunEvents(observer);
		return (input) -> {
			// Run the entry goal, whatever its output type is — a spec's goal output is
			// the deliverable it was generated to produce (a domain type), so looking
			// the agent up by a fixed output class would never find it.
			AgentProcess process;
			try {
				process = this.platform.runAgentFrom(goalAgent, ProcessOptions.DEFAULT.withListener(runEvents),
						Map.of("userInput", new UserInput(input)));
			}
			catch (Exception ex) {
				// A run the platform refuses — a model answering prose where the goal's
				// JSON binding expects JSON, for one — produced no output: the eval task
				// fails on it and the build's own gates turn that into the verdict,
				// rather
				// than the run's exception surfacing as the build's.
				observer.event("eval", "the eval run failed: " + ex.getMessage());
				return null;
			}
			if (process.getStatus() != AgentProcessStatusCode.COMPLETED) {
				// The goal was not achieved: no output, so the eval task fails and the
				// refinement loop gets the chance to fix it.
				return null;
			}
			Object last = process.lastResult();
			if (last == null) {
				return null;
			}
			return goalOutputText(last);
		};
	}

	// A DynamicType output arrives as {json=<text>}; stringifying it would render an
	// unquoted key the spec parse trips on.
	private static String goalOutputText(Object last) {
		if (last instanceof BackgroundMessage message) {
			return message.getContent();
		}
		if (last instanceof Map<?, ?> properties && properties.size() == 1) {
			Object only = properties.values().iterator().next();
			if (only instanceof String text) {
				return text;
			}
		}
		return String.valueOf(last);
	}

	// Without narrowing, the planner would be free to stop at any of the process's goals,
	// not just the entry one.
	private static Agent withGoal(Agent agent, String goalName) {
		Goal goal = agent.getGoals()
			.stream()
			.filter((g) -> goalName.equals(g.getName()))
			.findFirst()
			.orElseThrow(() -> new IllegalStateException("No spec of the candidate exports the goal '" + goalName
					+ "'; goals are " + agent.getGoals().stream().map(Goal::getName).toList()));
		return agent.withSingleGoal(goal);
	}

	// The entry goal is the last agent's: the process's final deliverable, not an
	// intermediate hand-off.
	private static String entryGoalName(MultiAgentSpec multiAgentSpec) {
		if (multiAgentSpec.agents().isEmpty()) {
			return null;
		}
		AgentSpec last = multiAgentSpec.agents().get(multiAgentSpec.agents().size() - 1);
		return (last.goal() != null) ? last.goal().name() : null;
	}

	private Path writeTempSpec(AgentSpec spec) {
		try {
			Path dir = Files.createTempDirectory("builder-eval-spec-");
			this.writer.write(spec, dir);
			return dir;
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to write spec for eval: " + ex.getMessage(), ex);
		}
	}

}
