/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecFormStepTest {

	@Test
	void refusesAFormStepWhoseOutputTypeNothingDeclares(@TempDir Path dir) throws Exception {
		write(specWithFormStep("GhostType"), dir);

		ValidationResult result = new AgentSpecValidator().validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("DANGLING_TYPE_REF");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("GhostType").contains("approveSetpoints");
		assertThat(issues.get(0).location()).isEqualTo("steps/approveSetpoints.yml");
	}

	@Test
	void acceptsAFormStepWhoseOutputTypeTheSpecDeclares(@TempDir Path dir) throws Exception {
		write(specWithFormStep("SetpointApproval", setpointType()), dir);

		ValidationResult result = new AgentSpecValidator().validate(dir);

		assertThat(result.isValid()).isTrue();
		assertThat(result.issues()).isEmpty();
	}

	@Test
	void doesNotRequireAPromptFromAFormStep(@TempDir Path dir) throws Exception {
		// The invariant-3 exemption: a form step is not prompt-backed, so the prompt
		// checks an action step must pass do not run for it.
		write(specWithFormStep("SetpointApproval", setpointType()), dir);

		ValidationResult result = new AgentSpecValidator().validate(dir);

		assertThat(result.issuesWithCode("PROMPT_MISSING")).isEmpty();
		assertThat(result.issuesWithCode("PROMPT_UNDECLARED_INPUT")).isEmpty();
	}

	@Test
	void refusesAFormStepThatDeclaresNoOutputType(@TempDir Path dir) throws Exception {
		write(specWithFormStep(null), dir);

		ValidationResult result = new AgentSpecValidator().validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("FORM_OUTPUT_TYPE_MISSING");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("approveSetpoints");
	}

	@Test
	void refusesAnActionKeyWrittenOnAFormStep(@TempDir Path dir) throws Exception {
		write(specWithFormStep("SetpointApproval", setpointType()), dir);

		Path step = dir.resolve("steps/approveSetpoints.yml");
		Files.writeString(step, Files.readString(step) + "\nprompt: \"do the thing\"\n");

		ValidationResult result = new AgentSpecValidator().validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("UNKNOWN_STEP_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("prompt");
	}

	// --- fixtures ------------------------------------------------------------

	private static void write(AgentSpec spec, Path dir) throws IOException {
		new AgentSpecWriter().write(spec, dir);
	}

	private static DynamicTypeDef setpointType() {
		return new DynamicTypeDef("SetpointApproval", "the setpoints to approve",
				List.of(new PropertyDef("targetTemperature", "number", "the target temperature"),
						new PropertyDef("mode", "string", "the mode")),
				List.of(), true);
	}

	private static AgentSpec specWithFormStep(String outputTypeName, DynamicTypeDef... types) {
		GoalStepSpec goal = new GoalStepSpec("goal", "setpointsApproved", "The setpoints are approved",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		FormStepSpec form = FormStepSpec.form("approveSetpoints", "Approve the setpoints", "Approve the setpoints",
				outputTypeName);
		return new AgentSpec(new AgentSpecManifest("form", "1.0.0"), goal, null, List.of(), List.of(form),
				List.of(types), null);
	}

}
