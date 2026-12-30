/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.core.ToolGroupDescription;
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;
import org.iromu.embabel.smith.builder.eval.BuilderAgentSpecTools;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

// The argument name is the key the call binds: a group whose tool publishes javac's arg0 would resolve the role and still mis-call the validator.
class ValidationToolGroupIT {

	/** The shipped spec's step, whose {@code toolGroups} block this bean makes true. */
	private static final Path SHIPPED_STEP = BuilderAgentSpecPaths.directory("builder-spec-one-shot")
		.resolve("steps")
		.resolve("draftAgentSpec.yml");

	private static ToolGroup group() {
		return group(new ToolSurface());
	}

	private static ToolGroup group(ToolSurface surface) {
		return new ValidationToolGroup().validateToolGroup(surface);
	}

	@Test
	void theGroupIsRegisteredUnderTheRoleTheBuilderSpecsDeclare() {
		assertThat(group().getMetadata().getRole())
			.as("the role a step's toolGroups entry resolves against, and the constant the bean states")
			.isEqualTo(ValidationToolGroup.ROLE)
			.isEqualTo("validate");
	}

	/**
	 * The coupling the bean exists for: the registered role is a name some spec really
	 * declares, not a name invented here. Matched as a {@code toolGroups} list entry
	 * rather than as the word anywhere in the file, because the step prompt discusses
	 * validating in prose and prose would make this pass without the declaration.
	 * @throws IOException when the spec is not where the other spec tests read it
	 */
	@Test
	void theRoleIsANameTheShippedSpecDeclaresAsAToolGroup() throws IOException {
		String step = Files.readString(SHIPPED_STEP);

		assertThat(step).as("step file %s", SHIPPED_STEP)
			.containsPattern("toolGroups:\\s*\\n\\s*-\\s*" + ValidationToolGroup.ROLE + "\\b");
	}

	@Test
	void theGroupCarriesExactlyOneToolNamedAfterTheValidatorMethodTheModelCalls() {
		List<Tool> tools = group().getTools();

		assertThat(tools).as("the validator alone").hasSize(1);
		assertThat(tools.get(0).getDefinition().getName()).as("tool name offered to a model")
			.isEqualTo(BuilderAgentSpecTools.VALIDATE_SPEC);
	}

	@Test
	void theToolTheGroupCarriesNamesItsArgumentAsTheAdapterDeclaresItRatherThanAsJavacDoes() {
		Tool tool = group().getTools().get(0);
		List<Tool.Parameter> parameters = tool.getDefinition().getInputSchema().getParameters();

		assertThat(parameters).as("one argument, as the adapter declares").hasSize(1);
		assertThat(parameters.get(0).getName()).isEqualTo(BuilderAgentSpecTools.SPEC_JSON);
		assertThat(tool.getDefinition().getInputSchema().toJsonSchema()).contains(BuilderAgentSpecTools.SPEC_JSON)
			.doesNotContain("arg0");
	}

	/**
	 * The repeat the backlog names — a step that re-sends an unchanged draft and pays
	 * twice for the same deterministic check — answered from the first call. Both halves
	 * of the memo are asserted on their own in {@code BlueprintToolGroupIT}; what this
	 * case pins is that the validator's body goes through it. The arguments name no spec
	 * because the answer does not depend on one: what is under test is the routing, and a
	 * call that parses nothing still has an answer to be repeated.
	 */
	@Test
	void anIdenticalRepeatOfTheValidationCallIsAnsweredFromTheFirstOne() {
		ToolSurface surface = new ToolSurface();
		String arguments = "{\"specJson\": \"\"}";
		Tool tool = group(surface).getTools().get(0);

		String first = text(tool.call(arguments));
		String repeat = text(tool.call(arguments));

		assertThat(first).as("the first call runs the body")
			.contains(BuilderAgentSpecTools.SPEC_JSON)
			.doesNotContain("identical to an earlier call");
		assertThat(repeat).as("the same call with the same arguments, in one run")
			.startsWith("[identical to an earlier call in this run");
	}

	private static String text(Tool.Result result) {
		return ((Tool.Result.Text) result).getContent();
	}

	/**
	 * The resolver the platform actually consults at prompt time, whose registry is the
	 * {@code ToolGroup} beans of the context that booted it. Offline for the reason in
	 * the class javadoc: this reads a registry, it does not call a model.
	 */
	@Nested
	@SpringBootTest
	class OnABootedPlatform {

		@Autowired
		AgentPlatform platform;

		@Test
		void theBootedPlatformPublishesTheValidateGroupAStepCanDeclare() {
			List<String> roles = this.platform.getToolGroupResolver()
				.availableToolGroups()
				.stream()
				.map(ToolGroupDescription::getRole)
				.toList();

			assertThat(roles).as("roles the platform can resolve a toolGroups entry to")
				.contains(ValidationToolGroup.ROLE);
		}

	}

}
