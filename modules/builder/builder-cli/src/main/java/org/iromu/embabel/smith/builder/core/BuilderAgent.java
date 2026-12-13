/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.Agent;
import com.embabel.agent.api.common.PlannerType;
import com.embabel.agent.domain.io.UserInput;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.io.AgentsPackWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.AgentsPackValidationResult;
import org.iromu.embabel.smith.specformat.validation.AgentsPackValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationIssue;

@Agent(planner = PlannerType.GOAP, description = "Builds a validated agent spec from a natural-language description")
public class BuilderAgent {

	private final Map<GenerationTechnique, AgentSpecGenerator> generators;

	private final Path outputDir;

	private final AgentSpecValidator validator = new AgentSpecValidator();

	private final AgentSpecWriter writer = new AgentSpecWriter();

	private final AgentSpecReader reader = new AgentSpecReader();

	private final AgentsPackWriter agentsPackWriter = new AgentsPackWriter();

	private final AgentsPackValidator agentsPackValidator = new AgentsPackValidator();

	public BuilderAgent(Map<GenerationTechnique, AgentSpecGenerator> generators, String outputDir) {
		this.generators = Map.copyOf(generators);
		this.outputDir = Path.of(outputDir);
	}

	public BuilderAgent(AgentSpecGenerator generator, String outputDir) {
		this(Map.of(GenerationTechnique.SINGLE_SHOT, generator, GenerationTechnique.EMBABEL, generator), outputDir);
	}

	@Action(description = "Compile a natural-language description into a draft agent spec")
	public CompiledDraft compileFromDescription(UserInput description) {
		return compileFromDescription(description, GenerationTechnique.SINGLE_SHOT);
	}

	// Not an @Action: the technique is a build option, not a domain type the planner
	// could produce.
	public CompiledDraft compileFromDescription(UserInput description, GenerationTechnique technique) {
		return compileFromDescription(description, technique, null);
	}

	public CompiledDraft compileFromDescription(UserInput description, GenerationTechnique technique, String model) {
		AgentSpecGenerator generator = this.generators.get(technique);
		if (generator == null) {
			throw new IllegalStateException("No generator wired for technique " + technique);
		}
		return generator.generate(description.getContent(), model);
	}

	@Action(description = "Validate the draft's type bindings and prompt references")
	public ValidatedDraft validateDraft(CompiledDraft draft) {
		List<String> issues = toMessages(this.validator.validate(draft.pack()).issues());
		return new ValidatedDraft(draft.pack(), issues.isEmpty(), issues);
	}

	@Action(description = "Write the validated agent spec to disk")
	@AchievesGoal(description = "A validated agent spec exists on disk")
	public AgentSpecRef writeAgentSpec(ValidatedDraft draft) {
		if (!draft.valid()) {
			throw new IllegalStateException("Refusing to write an invalid draft: " + draft.issues());
		}
		Path dir = this.outputDir.resolve(draft.pack().name());
		AgentSpec readBack;
		try {
			this.writer.write(draft.pack(), dir);
			readBack = this.reader.read(dir);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to write/re-read the agent spec at " + dir, ex);
		}
		// Re-validate the on-disk layout (not just the in-memory read-back) so a layout
		// defect in the writer is caught (design D5).
		List<String> issues = toMessages(this.validator.validate(dir).issues());
		if (!issues.isEmpty()) {
			throw new IllegalStateException("Written pack failed re-validation: " + issues);
		}
		return new AgentSpecRef(dir, readBack.name(), readBack.version());
	}

	private List<String> toMessages(List<ValidationIssue> issues) {
		return issues.stream().map((issue) -> issue.code() + " — " + issue.message()).toList();
	}

	public Path writeAgentsPack(AgentsPack agentsPack) {
		AgentsPackValidationResult result = this.agentsPackValidator.validate(agentsPack);
		if (!result.isValid()) {
			throw new IllegalStateException("Refusing to write an invalid process: " + result.issues());
		}
		Path dir = this.outputDir.resolve(agentsPack.process());
		try {
			this.agentsPackWriter.write(agentsPack, dir);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to write the process at " + dir, ex);
		}
		return dir;
	}

}
