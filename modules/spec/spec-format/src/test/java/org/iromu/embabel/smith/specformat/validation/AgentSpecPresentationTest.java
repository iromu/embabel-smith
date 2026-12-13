/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the presentation declaration: it lives in the pack's {@code a2ui.yml} and not
 * in the goal file, it survives a rewrite, the flow must be one the set the surface
 * renders contains, every binding must resolve to a declared or framework type, and the
 * file carries only {@code flow} and {@code bindings}.
 */
class AgentSpecPresentationTest {

	private final AgentSpecValidator validator = new AgentSpecValidator();

	private static final String USER_INPUT = "com.embabel.agent.domain.io.UserInput";

	private static final String BACKGROUND_MESSAGE = "com.embabel.agent.spec.model.BackgroundMessage";

	// --- the declaration survives a rewrite ----------------------------------

	@Test
	void roundTripsAPresentationDeclaration(@TempDir Path dir) throws Exception {
		AgentSpec pack = packWith(new Presentation("list", Map.of("topic", "TopicBrief")));

		Path written = new AgentSpecWriter().write(pack, dir);

		assertThat(Files.readString(dir.resolve("a2ui.yml"))).contains("flow").contains("list");
		assertThat(Files.readString(dir.resolve("goal.yml"))).doesNotContain("presentation");
		AgentSpec readBack = new AgentSpecReader().read(written);
		assertThat(readBack.presentation()).isEqualTo(new Presentation("list", Map.of("topic", "TopicBrief")));
	}

	@Test
	void roundTripsAPackWithNoPresentation(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(null), dir);

		assertThat(Files.exists(dir.resolve("a2ui.yml"))).isFalse();
		assertThat(new AgentSpecReader().read(dir).presentation()).isNull();
	}

	@Test
	void aRewriteDropsTheDeclarationThePackNoLongerCarries(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(new Presentation("list", Map.of("topic", "TopicBrief"))), dir);

		new AgentSpecWriter().write(packWith(null), dir);

		assertThat(Files.exists(dir.resolve("a2ui.yml"))).isFalse();
		assertThat(new AgentSpecReader().read(dir).presentation()).isNull();
	}

	// --- the flow must be one the system owns --------------------------------

	@Test
	void refusesAFlowTheSystemDoesNotImplement() {
		ValidationResult result = validator.validate(packWith(new Presentation("holograph", Map.of())));

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PRESENTATION_UNKNOWN_FLOW")).hasSize(1);
	}

	@Test
	void acceptsACompareFlow() {
		ValidationResult result = validator.validate(packWith(new Presentation("compare", Map.of())));

		assertThat(result.isValid()).isTrue();
		assertThat(result.issuesWithCode("PRESENTATION_UNKNOWN_FLOW")).isEmpty();
	}

	@Test
	void acceptsATimelineFlow() {
		ValidationResult result = validator.validate(packWith(new Presentation("timeline", Map.of())));

		assertThat(result.isValid()).isTrue();
		assertThat(result.issuesWithCode("PRESENTATION_UNKNOWN_FLOW")).isEmpty();
	}

	@Test
	void refusesAPresentationThatCarriesNoFlow(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(new Presentation(null, Map.of("topic", "TopicBrief"))), dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("PRESENTATION_UNKNOWN_FLOW");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).doesNotContain("null");
	}

	// --- every binding must resolve -----------------------------------------

	@Test
	void refusesABindingToATypeThePackDoesNotDeclare() {
		ValidationResult result = validator.validate(packWith(new Presentation("detail", Map.of("field", "Ghost"))));

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PRESENTATION_DANGLING_BINDING")).hasSize(1);
	}

	@Test
	void acceptsABindingToADeclaredTypeAndAFrameworkType() {
		AgentSpec pack = new AgentSpec(new AgentSpecManifest("p", "1"), goal(),
				new Presentation("detail", Map.of("topic", "TopicBrief", "asked", USER_INPUT)), List.of(),
				List.of(topicBrief()));

		assertThat(validator.validate(pack).isValid()).isTrue();
	}

	// --- the file carries only flow and bindings ------------------------------

	@Test
	void refusesAKeyWrittenInA2uiYmlBeyondFlowAndBindings(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(new Presentation("detail", Map.of())), dir);
		Files.writeString(dir.resolve("a2ui.yml"), "components:\n  - MyCard\n", StandardOpenOption.APPEND);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("PRESENTATION_UNKNOWN_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("components");
		assertThat(issues.get(0).location()).isEqualTo("a2ui.yml");
	}

	@Test
	void acceptsFlowAndBindingsAsTheOnlyKeysA2uiYmlMayCarry(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(new Presentation("list", Map.of("topic", "TopicBrief"))), dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isTrue();
		assertThat(result.issuesWithCode("PRESENTATION_UNKNOWN_KEY")).isEmpty();
	}

	// --- a presentation key anywhere else is an unknown key -------------------

	@Test
	void refusesAPresentationLeftInGoalYml(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(null), dir);
		Files.writeString(dir.resolve("goal.yml"), "presentation:\n  flow: detail\n", StandardOpenOption.APPEND);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("UNKNOWN_STEP_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("presentation");
		assertThat(issues.get(0).location()).isEqualTo("goal.yml");
	}

	@Test
	void refusesAPresentationWrittenOnAStep(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(null), dir);
		Files.writeString(dir.resolve("steps/actOnIt.yml"), "presentation:\n  flow: detail\n",
				StandardOpenOption.APPEND);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("UNKNOWN_STEP_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("presentation");
		assertThat(issues.get(0).location()).isEqualTo("steps/actOnIt.yml");
	}

	// --- fixtures ------------------------------------------------------------

	private static AgentSpec packWith(Presentation presentation) {
		return new AgentSpec(new AgentSpecManifest("present", "1.0.0"), goal(), presentation, List.of(actOnIt()),
				List.of(topicBrief()));
	}

	private static GoalStepSpec goal() {
		return new GoalStepSpec("goal", "workDone", "The work is done", BACKGROUND_MESSAGE, true);
	}

	private static ActionStepSpec actOnIt() {
		return ActionStepSpec.action("actOnIt", "Do the thing", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"Work on: {{userInput.content}}");
	}

	private static DynamicTypeDef topicBrief() {
		return new DynamicTypeDef("TopicBrief", "brief", List.of(new PropertyDef("topic", "string", "what")), List.of(),
				true);
	}

}
