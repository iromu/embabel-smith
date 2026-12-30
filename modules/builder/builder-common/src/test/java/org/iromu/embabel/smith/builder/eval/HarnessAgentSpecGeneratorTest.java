/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.spi.support.RegistryToolGroupResolver;
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;
import org.iromu.embabel.smith.builder.core.CompiledDraft;
import org.iromu.embabel.smith.builder.tools.ToolGroups;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HarnessAgentSpecGeneratorTest {

	private static final Path SPEC_DIR = BuilderAgentSpecPaths.directory("builder-harness");

	/** The goal {@code builder-harness/goal.yml} exports. */
	private static final String GOAL = "agentSpecAuthoredFromDocumentRoots";

	/** The groups the shipped spec's three steps declare between them. */
	private static final List<String> SPEC_ROLES = List.of("blueprint", "library", "validate", "security");

	/**
	 * A draft the checks pass: goal reachable, every type produced, one prompt variable
	 * bound.
	 */
	private static final String CLEAN_SPEC = """
			{
			  "manifest": { "name": "drafted-spec", "version": "1.0.0" },
			  "goal": {
			    "stepType": "goal", "name": "answered", "outputTypeName": "Answer",
			    "description": "The answer was produced", "export": true
			  },
			  "steps": [
			    {
			      "stepType": "action", "name": "answer", "inputTypeNames": ["UserInput"],
			      "outputTypeName": "Answer", "description": "Answers",
			      "prompt": "Answer this: {{userInput.content}}", "toolGroups": []
			    }
			  ],
			  "types": [
			    { "name": "Answer", "description": "The answer", "ownProperties": [
			      { "name": "text", "type": "string", "description": "The text" }], "parents": [] }
			  ]
			}""";

	/**
	 * The failure the forcing loop exists for: the goal names a type the draft never
	 * declares, which is what the spec flow shipped sixteen times on one blueprint input
	 * while its step declined the {@code validateSpec} call it was offered.
	 */
	private static final String DANGLING_TYPE_SPEC = CLEAN_SPEC.replace(
			"\"name\": \"answered\", \"outputTypeName\": \"Answer\"",
			"\"name\": \"answered\", \"outputTypeName\": \"NeverDeclared\"");

	private static AgentPlatform platformOffering(List<String> roles) {
		// A real registry rather than a mock of availableToolGroups(), because
		// ToolGroupMetadata's factories are Kotlin companions Java cannot name. The
		// groups are the production recipe with no tools in them, which is all a
		// role check reads.
		var resolver = new RegistryToolGroupResolver("harness-flow-test",
				roles.stream().map((role) -> ToolGroups.ofTools(role, "The " + role + " group", List.of())).toList());
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.getToolGroupResolver()).thenReturn(resolver);
		return platform;
	}

	/** Deploys nothing and answers with the texts in order, repeating the last one. */
	private static final class ScriptedInvokers implements InvokerFactory {

		private final List<String> specs = new ArrayList<>();

		private final List<String> inputs = new ArrayList<>();

		private final List<String> answers;

		private ScriptedInvokers(String... answers) {
			this.answers = Arrays.asList(answers);
		}

		@Override
		public AgentSpecInvoker invokerFor(AgentSpec spec) {
			return invokerFor(spec, null);
		}

		@Override
		public AgentSpecInvoker invokerFor(AgentSpec spec, String model) {
			this.specs.add(spec.name());
			return (input) -> {
				String answer = this.answers.get(Math.min(this.inputs.size(), this.answers.size() - 1));
				this.inputs.add(input);
				return answer;
			};
		}

	}

	@Test
	void theSpecItDrivesIsTheHarnessSpecOnDisk() throws IOException {
		AgentSpec spec = new AgentSpecReader().read(SPEC_DIR);

		assertThat(spec.name()).isEqualTo("builder-harness");
		assertThat(spec.goal().name()).isEqualTo(GOAL);
		assertThat(spec.steps().stream().map(ActionStepSpec::name).toList())
			.as("survey, then decide what to read next, then draft — the run order is the planner's, not the reader's")
			.containsExactlyInAnyOrder("surveyDocumentRoots", "planWhatToReadNext", "draftAgentSpecFromRoots");
	}

	@Test
	void aCleanDraftEndsTheFlowAfterOneCall() {
		ScriptedInvokers invokers = new ScriptedInvokers(CLEAN_SPEC);

		CompiledDraft draft = new HarnessAgentSpecGenerator(invokers, platformOffering(SPEC_ROLES))
			.generate("Ship orders end to end");

		assertThat(invokers.specs).as("the spec it deployed").containsExactly("builder-harness");
		assertThat(invokers.inputs).as("no re-invocation was needed").containsExactly("Ship orders end to end");
		assertThat(draft.spec().name()).isEqualTo("drafted-spec");
		assertThat(draft.issues()).isEmpty();
	}

	@Test
	void aDeclinedValidatorCallDoesNotSkipTheCheck() {
		ScriptedInvokers invokers = new ScriptedInvokers(DANGLING_TYPE_SPEC, CLEAN_SPEC);

		CompiledDraft draft = new HarnessAgentSpecGenerator(invokers, platformOffering(SPEC_ROLES))
			.generate("Ship orders end to end");

		assertThat(invokers.inputs).as("the spec asked twice, and never a Java generator").hasSize(2);
		assertThat(invokers.inputs.get(1)).startsWith("Ship orders end to end")
			.contains("checked by the build, in Java")
			.contains("NeverDeclared");
		assertThat(draft.issues()).as("the second draft was clean").isEmpty();
	}

	@Test
	void theSecondUnfixedFailureIsRecordedRatherThanPublished() {
		ScriptedInvokers invokers = new ScriptedInvokers(DANGLING_TYPE_SPEC);

		CompiledDraft draft = new HarnessAgentSpecGenerator(invokers, platformOffering(SPEC_ROLES))
			.generate("Ship orders end to end");

		assertThat(invokers.inputs).as("one call plus the allowed re-invocations, and no more")
			.hasSize(AgenticAgentSpecGenerator.MAX_FORCING_ROUNDS + 1);
		assertThat(draft.hasIssues()).as("the findings are recorded, not swallowed").isTrue();
		assertThat(draft.issues()).anyMatch((issue) -> issue.contains("NeverDeclared"));
	}

	// A role that resolves to nothing would deploy, run, and reach nothing, so the build
	// refuses before any call.
	@Test
	void aDeclaredRoleTheContextCannotResolveRefusesTheBuildBeforeAnyCall() {
		ScriptedInvokers invokers = new ScriptedInvokers(CLEAN_SPEC);

		assertThatThrownBy(() -> new HarnessAgentSpecGenerator(invokers, platformOffering(List.of("validate")))
			.generate("a description")).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("harness flow")
			.hasMessageContaining("builder-harness")
			.hasMessageContaining("blueprint");

		assertThat(invokers.specs).as("nothing was deployed").isEmpty();
		assertThat(invokers.inputs).as("and nothing was spent").isEmpty();
	}

	@Test
	void aGoalThatProducedNothingFailsNamingTheFlowAndTheGoal() {
		ScriptedInvokers invokers = new ScriptedInvokers((String) null);

		assertThatThrownBy(
				() -> new HarnessAgentSpecGenerator(invokers, platformOffering(SPEC_ROLES)).generate("a description"))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("harness flow")
			.hasMessageContaining(GOAL);
	}

}
