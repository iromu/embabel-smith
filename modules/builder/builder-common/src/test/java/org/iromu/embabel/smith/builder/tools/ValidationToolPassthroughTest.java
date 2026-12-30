/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationIssue;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

class ValidationToolPassthroughTest {

	private final AgentSpecValidationTool specTool = new AgentSpecValidationTool();

	private final MultiAgentSpecValidationTool multiAgentSpecTool = new MultiAgentSpecValidationTool();

	private final AgentSpecValidator validator = new AgentSpecValidator();

	private final MultiAgentSpecValidator multiAgentSpecValidator = new MultiAgentSpecValidator();

	@Test
	void aWellFormedSpecIsReportedAsCarryingNoFindings() {
		assertThat(this.specTool.validateSpec(specJson(SampleAgentSpecs.singleStep())).issues()).as("tool findings")
			.isEmpty();
	}

	/**
	 * The load-bearing case: a spec the validator rejects. The tool's findings are the
	 * validator's, field for field — codes, messages and the offending step file — so the
	 * agent that reads them sees the service's verdict and not a paraphrase of it.
	 */
	@Test
	void aRejectedSpecIsReportedWithTheValidatorFindingsUnaltered() {
		AgentSpec suspect = specWithDanglingOutputType();

		List<ValidationIssue> throughTool = this.specTool.validateSpec(specJson(suspect)).issues();
		List<ValidationIssue> fromService = this.validator.validate(suspect).issues();

		assertThat(codes(throughTool)).as("codes reported through the tool").isEqualTo(codes(fromService));
		assertThat(throughTool).as("findings reported through the tool").isEqualTo(fromService);
		assertThat(throughTool).as("the spec is not sound, so the comparison is not vacuous")
			.anyMatch((issue) -> "DANGLING_TYPE_REF".equals(issue.code()) && "steps/say.yml".equals(issue.location()));
		assertThat(this.specTool.validateSpec(specJson(suspect)).isValid()).isFalse();
	}

	@Test
	void aSoundProcessIsReportedAsCarryingNoFindings() {
		assertThat(this.multiAgentSpecTool
			.validateProcess(processJson(MultiAgentSpec.single("solo", SampleAgentSpecs.explainer())))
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
	void aProcessTheValidatorRejectsIsReportedWithItsFindingsUnaltered() {
		AgentSpec first = SampleAgentSpecs.explainer();
		AgentSpec second = new AgentSpec(new AgentSpecManifest("repeater", "1.0.0"), first.goal(), first.steps(),
				first.types());
		MultiAgentSpec colliding = new MultiAgentSpec("colliding", List.of(first, second));

		var throughTool = this.multiAgentSpecTool.validateProcess(processJson(colliding));
		var fromService = this.multiAgentSpecValidator.validate(colliding);

		assertThat(throughTool.issues()).isEqualTo(fromService.issues());
		assertThat(throughTool.issues()).as("the collision is reported, not swallowed")
			.anyMatch((issue) -> issue.contains("Goal name") && issue.contains("repeater"));
		assertThat(throughTool.sharedTypes()).isEqualTo(fromService.sharedTypes());
		assertThat(throughTool.connected()).isEqualTo(fromService.connected());
		assertThat(throughTool.hasCycle()).isEqualTo(fromService.hasCycle());
	}

	/**
	 * The {@code singleStep} shape with an output type nothing declares — a
	 * {@code DANGLING_TYPE_REF} the validator raises on the on-disk spec.
	 * @return a spec that fails validation
	 */
	private static AgentSpec specWithDanglingOutputType() {
		GoalStepSpec goal = new GoalStepSpec("goal", "done", "A single-step agent spec",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec say = ActionStepSpec.action("say", "Say the input back", List.of(SampleAgentSpecs.USER_INPUT),
				"NoSuchType", "Repeat: {{userInput.content}}");
		return new AgentSpec(new AgentSpecManifest("dangling", "0.1.0"), goal, List.of(say), List.of());
	}

	/**
	 * The spec in the form the spec tool now takes: its own JSON, the same document the
	 * studio stores a spec as.
	 * @param spec the spec to hand to the tool
	 * @return the spec as JSON text
	 */
	private static String specJson(AgentSpec spec) {
		return new ObjectMapper().writeValueAsString(spec);
	}

	/**
	 * The process in the form the process tool now takes: its own JSON document, which is
	 * the aggregate as the multi-agent generator already holds it rather than as the
	 * directory {@code io/MultiAgentSpecReader} reads.
	 * @param multiAgentSpec the multi-agent-spec to hand to the tool
	 * @return the process as JSON text
	 */
	private static String processJson(MultiAgentSpec multiAgentSpec) {
		return new ObjectMapper().writeValueAsString(multiAgentSpec);
	}

	private static List<String> codes(List<ValidationIssue> issues) {
		return issues.stream().map(ValidationIssue::code).toList();
	}

}
