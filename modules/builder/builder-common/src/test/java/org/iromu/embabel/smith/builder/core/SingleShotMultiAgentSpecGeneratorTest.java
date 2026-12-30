/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidationResult;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SingleShotMultiAgentSpecGeneratorTest {

	private static final String MULTI_JSON = """
			{
			  "process": "trading",
			  "agents": [
			    {
			      "manifest": { "name": "research", "version": "1.0.0" },
			      "goal": { "stepType": "goal", "name": "research_goal", "description": "research done",
			                "outputTypeName": "MarketReport", "export": true },
			      "steps": [
			        { "stepType": "action", "name": "analyze_market", "description": "a",
			          "inputTypeNames": ["UserInput"], "outputTypeName": "MarketReport",
			          "prompt": "Analyse {{ user_input }}" }
			      ],
			      "types": [ { "name": "MarketReport", "description": "mr" } ]
			    },
			    {
			      "manifest": { "name": "decision", "version": "1.0.0" },
			      "goal": { "stepType": "goal", "name": "decision_goal", "description": "decision done",
			                "outputTypeName": "FinalDecision", "export": true },
			      "steps": [
			        { "stepType": "action", "name": "decide", "description": "d",
			          "inputTypeNames": ["MarketReport"], "outputTypeName": "FinalDecision",
			          "prompt": "Decide on {{ marketReport }}" }
			      ],
			      "types": [ { "name": "FinalDecision", "description": "fd" } ]
			    }
			  ]
			}
			""";

	private final MultiAgentSpecValidator validator = new MultiAgentSpecValidator();

	@Test
	void theDescriptionArrivesInsideDocumentTags() {
		String[] seen = new String[1];
		SingleShotMultiAgentSpecGenerator generator = new SingleShotMultiAgentSpecGenerator((system, user) -> {
			seen[0] = user;
			return MULTI_JSON;
		}, "the multi-agent prompt");

		generator.generateMultiAgentSpec("run the research debate and decide");

		assertThat(seen[0]).contains("<document>\nrun the research debate and decide\n</document>");
	}

	@Test
	void parsesTheAnswerIntoAnOrderedListOfSpecs() {
		MultiAgentSpecDraft draft = generator(MULTI_JSON).generateMultiAgentSpec("a business process");

		MultiAgentSpec multiAgentSpec = draft.process();
		assertThat(draft.processName()).isEqualTo("trading");
		assertThat(draft.issues()).isEmpty();
		assertThat(multiAgentSpec.process()).isEqualTo("trading");
		assertThat(multiAgentSpec.agents()).extracting(AgentSpec::name).containsExactly("research", "decision");
		assertThat(multiAgentSpec.totalSteps()).isEqualTo(2);
		assertThat(multiAgentSpec.finalOutputType()).isEqualTo("FinalDecision");
	}

	@Test
	void theParsedProcessValidatesItsCrossAgentHandoffs() {
		MultiAgentSpec multiAgentSpec = generator(MULTI_JSON).generateMultiAgentSpec("a business process").process();

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
		assertThat(result.sharedTypes()).isEqualTo(1);
	}

	@Test
	void everyAgentIsNormalisedTheWayASingleSpecIs() {
		MultiAgentSpec multiAgentSpec = generator(MULTI_JSON).generateMultiAgentSpec("a business process").process();

		AgentSpec research = multiAgentSpec.agents().get(0);
		assertThat(research.manifest().version()).isEqualTo("1.0.0");
		assertThat(research.goal().isExported()).isTrue();
		// The model wrote the prompt var in snake_case with spaces; the runtime binds the
		// decapitalized short name of the declared input.
		assertThat(research.steps().get(0).prompt()).contains("{{userInput}}").doesNotContain("user_input");
	}

	@Test
	void theProcessNameFallsBackToTheFirstAgentWhenTheModelOmitsIt() {
		String answer = MULTI_JSON.replace("\"process\": \"trading\",", "");

		MultiAgentSpecDraft draft = generator(answer).generateMultiAgentSpec("a business process");

		assertThat(draft.processName()).isEqualTo("research");
	}

	@Test
	void markdownFencesAroundTheAnswerAreStripped() {
		MultiAgentSpecDraft draft = generator("Sure thing:\n```json\n" + MULTI_JSON + "\n```\nHope that helps.")
			.generateMultiAgentSpec("a business process");

		assertThat(draft.process().agents()).hasSize(2);
	}

	@Test
	void anAnswerThatNamesNoAgentsIsAFailureRatherThanAnEmptyProcess() {
		String answer = "{ \"process\": \"empty\", \"agents\": [] }";

		assertThatThrownBy(() -> generator(answer).generateMultiAgentSpec("anything"))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("no agents");
	}

	@Test
	void anAnswerThatNamesASingleAgentIsAFailureRatherThanADegenerateProcess() {
		// One spec is the single-agent candidate, not a multi-agent specification.
		// Accepting it
		// would
		// let the build publish a lone spec labelled "multi-agent specification".
		String answer = """
				{
				  "process": "solo",
				  "agents": [
				    {
				      "manifest": { "name": "explainer", "version": "1.0.0" },
				      "goal": { "stepType": "goal", "name": "explain_goal", "description": "done",
				                   "outputTypeName": "BackgroundMessage", "export": true },
				      "steps": [
				        { "stepType": "action", "name": "say", "description": "s",
				         "inputTypeNames": ["UserInput"], "outputTypeName": "BackgroundMessage",
				         "prompt": "Repeat {{userInput}}" }
				      ],
				      "types": []
				    }
				  ]
				}
				""";

		assertThatThrownBy(() -> generator(answer).generateMultiAgentSpec("anything"))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("single agent");
	}

	@Test
	void anAnswerWithNoJsonAtAllIsAFailure() {
		assertThatThrownBy(() -> generator("the model apologised").generateMultiAgentSpec("anything"))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void theBundledPromptAsksForTheProcessSchemaTheParserExpects() {
		String prompt = SingleShotMultiAgentSpecGenerator.defaultPrompt();

		assertThat(prompt).contains("MULTI-AGENT").contains("\"agents\"").contains("outputTypeName");
	}

	private static SingleShotMultiAgentSpecGenerator generator(String answer) {
		return new SingleShotMultiAgentSpecGenerator((system, user) -> answer, "the multi-agent prompt");
	}

}
