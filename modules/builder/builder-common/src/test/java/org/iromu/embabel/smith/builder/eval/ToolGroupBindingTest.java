/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.core.Action;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentScope;
import com.embabel.agent.core.CoreToolGroups;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.ToolGroupRequirement;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Nothing on this repository's path resolves a declared toolGroup name: a misspelled group deploys unchanged, so the name reaching the compiled action verbatim is the fact to pin.
class ToolGroupBindingTest {

	private static final String USER_INPUT = SampleAgentSpecs.USER_INPUT;

	private static final String BACKGROUND_MESSAGE = SampleAgentSpecs.BACKGROUND_MESSAGE;

	private static final String MISSPELLED_GROUP = "webb";

	private static AgentSpec packDeclaring(String... toolGroups) {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "say", "Say the input back",
				List.of(USER_INPUT), BACKGROUND_MESSAGE, "Answer this: {{userInput.content}}", null, null, null, null,
				null, null, List.of(toolGroups));
		GoalStepSpec goal = GoalStepSpec.exportedGoal("done", "A single-step spec", BACKGROUND_MESSAGE);
		return new AgentSpec(new AgentSpecManifest("toolgroup-probe", "1.0.0"), goal, List.of(step), List.of());
	}

	/**
	 * Deploys a pack through the production {@link AgentSpecInvokerFactory} and returns
	 * the actions it compiled — the artifact the platform was handed to deploy.
	 */
	private static List<Action> actionsDeployedBy(AgentSpec pack) {
		AgentPlatform platform = mock(AgentPlatform.class);
		// The factory widens the platform with the pack's types; a double that
		// contributes no types of its own returns its argument, which is the dictionary
		// the real path would have compiled with.
		when(platform.plus(any(DataDictionary.class))).thenAnswer((invocation) -> invocation.getArgument(0));
		List<Action> deployed = new ArrayList<>();
		when(platform.deploy(any(AgentScope.class))).thenAnswer((invocation) -> {
			deployed.addAll(invocation.getArgument(0, AgentScope.class).getActions());
			return platform;
		});
		new AgentSpecInvokerFactory(platform).invokerFor(pack);
		return deployed;
	}

	private static List<String> rolesOf(List<Action> actions) {
		return actions.stream()
			.flatMap((action) -> action.getToolGroups().stream())
			.map(ToolGroupRequirement::getRole)
			.sorted()
			.toList();
	}

	@Test
	void aDeclaredToolGroupReachesTheCompiledActionAsARequirementNamedTheSame() {
		List<Action> actions = actionsDeployedBy(packDeclaring(CoreToolGroups.WEB));

		assertThat(actions).as("the step compiled into one action").hasSize(1);
		assertThat(rolesOf(actions)).containsExactly(CoreToolGroups.WEB);
	}

	@Test
	void aStepThatDeclaresNoToolGroupCompilesToAnActionCarryingNoRequirement() {
		assertThat(rolesOf(actionsDeployedBy(packDeclaring()))).isEmpty();
	}

	@Test
	void aMisspelledToolGroupDeploysAndIsCarriedVerbatimRatherThanRejected() {
		AgentSpec pack = packDeclaring(MISSPELLED_GROUP);
		assertThat(MISSPELLED_GROUP).isNotEqualTo(CoreToolGroups.WEB);

		List<Action> actions = actionsDeployedBy(pack);

		assertThat(actions).as("the misspelling did not stop the pack deploying").hasSize(1);
		assertThat(rolesOf(actions)).as("nothing resolved the name away").containsExactly(MISSPELLED_GROUP);
	}

	@Test
	void theThreeDeploysDifferOnlyInTheRoleStringsTheCompiledActionsCarry() {
		List<Action> declared = actionsDeployedBy(packDeclaring(CoreToolGroups.WEB));
		List<Action> undeclared = actionsDeployedBy(packDeclaring());
		List<Action> misspelled = actionsDeployedBy(packDeclaring(MISSPELLED_GROUP));

		// Same action, same count, same name each time: the declaration is one attribute
		// of the compiled action and changes nothing else about it.
		assertThat(declared).hasSameSizeAs(undeclared).hasSameSizeAs(misspelled);
		assertThat(declared.stream().map(Action::getName).toList())
			.isEqualTo(misspelled.stream().map(Action::getName).toList());

		assertThat(rolesOf(declared)).containsExactly(CoreToolGroups.WEB);
		assertThat(rolesOf(undeclared)).isEmpty();
		assertThat(rolesOf(misspelled)).containsExactly(MISSPELLED_GROUP);
	}

	@Test
	void agentSpecValidatorAcceptsAMisspelledToolGroupWhileRejectingADanglingType() {
		ValidationResult typo = new AgentSpecValidator().validate(packDeclaring(MISSPELLED_GROUP));

		assertThat(typo.isValid()).as("validator findings on a typo'd group: %s", typo.issues()).isTrue();
		assertThat(typo.issues()).noneMatch((issue) -> String.valueOf(issue.message()).contains(MISSPELLED_GROUP));

		ActionStepSpec danglingType = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "say", "Say the input back",
				List.of(USER_INPUT), "NoSuchType", "Answer this: {{userInput.content}}", null, null, null, null, null,
				null, List.of(MISSPELLED_GROUP));
		AgentSpec suspect = new AgentSpec(new AgentSpecManifest("toolgroup-probe", "1.0.0"),
				GoalStepSpec.exportedGoal("done", "A single-step spec", BACKGROUND_MESSAGE), List.of(danglingType),
				List.of());

		assertThat(new AgentSpecValidator().validate(suspect).issuesWithCode("DANGLING_TYPE_REF"))
			.as("control: the validator does run on this pack shape")
			.isNotEmpty();
	}

}
