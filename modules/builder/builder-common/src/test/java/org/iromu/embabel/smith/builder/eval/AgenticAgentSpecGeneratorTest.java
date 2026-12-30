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
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgenticAgentSpecGeneratorTest {

	private static final Path SPEC_DIR = BuilderAgentSpecPaths.directory("builder-agentic-blueprint");

	/** The goal {@code builder-agentic-blueprint/goal.yml} exports. */
	private static final String GOAL = "agentSpecAuthoredFromBlueprint";

	/** The groups the shipped spec's two steps declare between them. */
	private static final List<String> SPEC_GROUPS = List.of("blueprint", "library", "validate", "security");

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

	// The finding has to be the missing declaration: declaring the type would make the
	// draft clean.
	private static final String DANGLING_TYPE_SPEC = """
			{
			  "manifest": { "name": "drafted-spec", "version": "1.0.0" },
			  "goal": {
			    "stepType": "goal", "name": "answered", "outputTypeName": "NeverDeclared",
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

	private static AgentPlatform platformOffering(List<String> roles) {
		// A real registry rather than a mock of availableToolGroups(), because
		// ToolGroupMetadata's factories are Kotlin companions Java cannot name. The
		// groups are the production recipe with no tools in them, which is all a
		// role-resolution check reads.
		var resolver = new RegistryToolGroupResolver("agentic-flow-test",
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
	void aCleanDraftEndsTheFlowAfterOneCall() {
		ScriptedInvokers invokers = new ScriptedInvokers(CLEAN_SPEC);

		CompiledDraft draft = new AgenticAgentSpecGenerator(invokers, platformOffering(SPEC_GROUPS), SPEC_DIR)
			.generate("Ship orders end to end");

		assertThat(invokers.specs).as("the spec it deployed").containsExactly("builder-agentic-blueprint");
		assertThat(invokers.inputs).as("no re-invocation was needed").containsExactly("Ship orders end to end");
		assertThat(draft.spec().name()).isEqualTo("drafted-spec");
		assertThat(draft.issues()).isEmpty();
	}

	@Test
	void aDraftWithFindingsIsSentBackToTheSameSpecWithTheFindingsAppended() {
		ScriptedInvokers invokers = new ScriptedInvokers(DANGLING_TYPE_SPEC, CLEAN_SPEC);

		CompiledDraft draft = new AgenticAgentSpecGenerator(invokers, platformOffering(SPEC_GROUPS), SPEC_DIR)
			.generate("Ship orders end to end");

		assertThat(invokers.inputs).as("the spec asked twice, and never a Java generator").hasSize(2);
		assertThat(invokers.inputs.get(1)).startsWith("Ship orders end to end")
			.contains("checked by the build, in Java")
			.contains("NeverDeclared");
		assertThat(draft.issues()).as("the second draft was clean").isEmpty();
	}

	/**
	 * The ceiling. Findings the model will not fix must stop spending calls rather than
	 * loop until the endpoint does, and the draft that remains is handed on with its
	 * findings recorded — the later gates then see what the Java flow's gates see.
	 */
	@Test
	void theReaskingIsBoundedAndTheLastDraftCarriesWhatStillFailed() {
		ScriptedInvokers invokers = new ScriptedInvokers(DANGLING_TYPE_SPEC);

		CompiledDraft draft = new AgenticAgentSpecGenerator(invokers, platformOffering(SPEC_GROUPS), SPEC_DIR)
			.generate("Ship orders end to end");

		assertThat(invokers.inputs).as("one call plus the allowed re-invocations")
			.hasSize(AgenticAgentSpecGenerator.MAX_FORCING_ROUNDS + 1);
		assertThat(draft.hasIssues()).as("the findings are recorded, not swallowed").isTrue();
		assertThat(draft.issues()).anyMatch((issue) -> issue.contains("NeverDeclared"));
	}

	// A group that resolves to nothing deploys today, runs, and reaches nothing, so the
	// agentic deploy refuses before any call.
	@Test
	void aDeclaredGroupThePlatformCannotResolveRefusesTheBuildBeforeAnyCall() {
		ScriptedInvokers invokers = new ScriptedInvokers(CLEAN_SPEC);

		assertThatThrownBy(
				() -> new AgenticAgentSpecGenerator(invokers, platformOffering(List.of("validate")), SPEC_DIR)
					.generate("a description"))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("agentic flow")
			.hasMessageContaining("blueprint");

		assertThat(invokers.specs).as("nothing was deployed").isEmpty();
		assertThat(invokers.inputs).as("and nothing was spent").isEmpty();
	}

	@Test
	void aGoalThatProducedNothingFailsNamingTheFlowAndTheGoal() {
		ScriptedInvokers invokers = new ScriptedInvokers((String) null);

		assertThatThrownBy(() -> new AgenticAgentSpecGenerator(invokers, platformOffering(SPEC_GROUPS), SPEC_DIR)
			.generate("a description")).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("agentic flow")
			.hasMessageContaining(GOAL);
	}

	@Test
	void theFindingsAreAppendedAsAListRatherThanAsProse() {
		String request = AgenticAgentSpecGenerator.withFindings("The task.",
				List.of("validator CODE: first", "second"));

		assertThat(request).startsWith("The task.").contains("- validator CODE: first").contains("- second");
	}

	@Test
	void theSpecItDrivesIsTheOneOnDisk() throws IOException {
		AgentSpec spec = new AgentSpecReader().read(SPEC_DIR);

		assertThat(spec.name()).isEqualTo("builder-agentic-blueprint");
		assertThat(spec.goal().name()).isEqualTo(GOAL);
	}

}
