/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.AgentsPackValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationIssue;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ValidationToolPassthroughTest {

	private final AgentSpecValidationTool packTool = new AgentSpecValidationTool();

	private final AgentsPackValidationTool agentsPackTool = new AgentsPackValidationTool();

	private final AgentSpecValidator validator = new AgentSpecValidator();

	private final AgentsPackValidator agentsPackValidator = new AgentsPackValidator();

	@Test
	void aWellFormedPackIsReportedAsCarryingNoFindings() throws JsonProcessingException {
		assertThat(this.packTool.validatePack(specJson(SampleAgentSpecs.singleStep())).issues()).as("tool findings")
			.isEmpty();
	}

	/**
	 * The load-bearing case: a spec the validator rejects. The tool's findings are the
	 * validator's, field for field — codes, messages and the offending step file — so the
	 * agent that reads them sees the service's verdict and not a paraphrase of it.
	 */
	@Test
	void aRejectedPackIsReportedWithTheValidatorFindingsUnaltered() throws JsonProcessingException {
		AgentSpec suspect = packWithDanglingOutputType();

		List<ValidationIssue> throughTool = this.packTool.validatePack(specJson(suspect)).issues();
		List<ValidationIssue> fromService = this.validator.validate(suspect).issues();

		assertThat(codes(throughTool)).as("codes reported through the tool").isEqualTo(codes(fromService));
		assertThat(throughTool).as("findings reported through the tool").isEqualTo(fromService);
		assertThat(throughTool).as("the pack is not sound, so the comparison is not vacuous")
			.anyMatch((issue) -> "DANGLING_TYPE_REF".equals(issue.code()) && "steps/say.yml".equals(issue.location()));
		assertThat(this.packTool.validatePack(specJson(suspect)).isValid()).isFalse();
	}

	@Test
	void aSoundProcessIsReportedAsCarryingNoFindings() throws JsonProcessingException {
		assertThat(this.agentsPackTool
			.validateProcess(processJson(AgentsPack.single("solo", SampleAgentSpecs.explainer())))
			.issues()).as("tool findings").isEmpty();
	}

	/**
	 * Two agents exporting one goal name — the collision the runtime rejects. Same
	 * finding text through the tool as from the service, and the cycle and connectivity
	 * fields are the service's rather than a restatement of them. Both are handed the
	 * same aggregate: the tool reads it from its JSON form and the service takes it as it
	 * stands, which is exactly the equivalence the move from a directory argument claims.
	 */
	@Test
	void aProcessTheValidatorRejectsIsReportedWithItsFindingsUnaltered() throws JsonProcessingException {
		AgentSpec first = SampleAgentSpecs.explainer();
		AgentSpec second = new AgentSpec(new AgentSpecManifest("repeater", "1.0.0"), first.goal(), first.steps(),
				first.types());
		AgentsPack colliding = new AgentsPack("colliding", List.of(first, second));

		var throughTool = this.agentsPackTool.validateProcess(processJson(colliding));
		var fromService = this.agentsPackValidator.validate(colliding);

		assertThat(throughTool.issues()).isEqualTo(fromService.issues());
		assertThat(throughTool.issues()).as("the collision is reported, not swallowed")
			.anyMatch((issue) -> issue.contains("Goal name") && issue.contains("repeater"));
		assertThat(throughTool.sharedTypes()).isEqualTo(fromService.sharedTypes());
		assertThat(throughTool.connected()).isEqualTo(fromService.connected());
		assertThat(throughTool.hasCycle()).isEqualTo(fromService.hasCycle());
	}

	/**
	 * The {@code singleStep} shape with an output type nothing declares — a
	 * {@code DANGLING_TYPE_REF} the validator raises on the on-disk pack.
	 * @return a pack that fails validation
	 */
	private static AgentSpec packWithDanglingOutputType() {
		GoalStepSpec goal = new GoalStepSpec("goal", "done", "A single-step agent spec",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec say = ActionStepSpec.action("say", "Say the input back", List.of(SampleAgentSpecs.USER_INPUT),
				"NoSuchType", "Repeat: {{userInput.content}}");
		return new AgentSpec(new AgentSpecManifest("dangling", "0.1.0"), goal, List.of(say), List.of());
	}

	/**
	 * The spec in the form the pack tool now takes: its own JSON, the same document the
	 * studio stores a spec as.
	 * @param spec the spec to hand to the tool
	 * @return the spec as JSON text
	 */
	private static String specJson(AgentSpec spec) throws JsonProcessingException {
		return new ObjectMapper().writeValueAsString(spec);
	}

	/**
	 * The process in the form the process tool now takes: its own JSON document, which is
	 * the aggregate as the multi-agent generator already holds it rather than as the
	 * directory {@code io/AgentsPackReader} reads.
	 * @param agentsPack the agents-pack to hand to the tool
	 * @return the process as JSON text
	 */
	private static String processJson(AgentsPack agentsPack) throws JsonProcessingException {
		return new ObjectMapper().writeValueAsString(agentsPack);
	}

	private static List<String> codes(List<ValidationIssue> issues) {
		return issues.stream().map(ValidationIssue::code).toList();
	}

}
