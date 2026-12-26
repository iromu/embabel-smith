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
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the presentation declaration: it lives in the pack's {@code a2ui.yml} and not
 * in the goal file, it survives a rewrite, the flow must be one the set the surface
 * renders contains, every binding must resolve to a declared or framework type, the
 * response mapping must name widgets the system owns and fields the goal's output type
 * carries, and the file carries only {@code flow}, {@code bindings} and {@code response}.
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

	// --- the response mapping survives a rewrite ------------------------------

	@Test
	void roundTripsAResponseDeclaration(@TempDir Path dir) throws Exception {
		var response = Map.of("topic", new ResponseWidget("text", null, null), "notes",
				new ResponseWidget("graph", "bar", true));
		var presentation = new Presentation("form", Map.of("topic", "TopicBrief"), response);

		new AgentSpecWriter().write(packWith(presentation), dir);

		assertThat(Files.readString(dir.resolve("a2ui.yml"))).contains("response");
		AgentSpec readBack = new AgentSpecReader().read(dir);
		assertThat(readBack.presentation()).isEqualTo(presentation);
	}

	@Test
	void readsBothResponseFormsABareStringAndAnObject(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(new Presentation("detail", Map.of())), dir);
		Files.writeString(dir.resolve("a2ui.yml"), """
				flow: detail
				response:
				  topic: text
				  notes:
				    widget: graph
				    kind: auto
				""");

		var presentation = new AgentSpecReader().read(dir).presentation();

		assertThat(presentation.response()).isEqualTo(Map.of("topic", new ResponseWidget("text", null, null), "notes",
				new ResponseWidget("graph", "auto", null)));
	}

	@Test
	void refusesAResponseObjectCarryingAnUnknownKey(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(new Presentation("detail", Map.of())), dir);
		Files.writeString(dir.resolve("a2ui.yml"), """
				flow: detail
				response:
				  topic:
				    widget: text
				    colour: blue
				""");

		assertThatThrownBy(() -> new AgentSpecReader().read(dir)).hasMessageContaining("colour");
	}

	@Test
	void aDeclarationWithoutResponseWritesNoResponseKey(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(packWith(new Presentation("list", Map.of("topic", "TopicBrief"))), dir);

		String written = Files.readString(dir.resolve("a2ui.yml"));
		assertThat(written).doesNotContain("response");
		assertThat(Yaml.mapper().readValue(written, Map.class)).doesNotContainKey("response");
	}

	// --- every response widget must be one the system owns --------------------

	@Test
	void refusesAResponseWidgetTheSystemDoesNotImplement() {
		var presentation = new Presentation("detail", Map.of(),
				Map.of("topic", new ResponseWidget("hologram", null, null)));

		ValidationResult result = validator.validate(packWith(presentation));

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PRESENTATION_UNKNOWN_WIDGET")).hasSize(1);
	}

	@Test
	void refusesAChartKindTheSystemDoesNotImplement() {
		var presentation = new Presentation("detail", Map.of(),
				Map.of("topic", new ResponseWidget("graph", "sankey", null)));

		ValidationResult result = validator.validate(packWith(presentation));

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PRESENTATION_UNKNOWN_CHART_KIND")).hasSize(1);
	}

	@Test
	void refusesAChartKindOnANonGraphWidget() {
		var presentation = new Presentation("detail", Map.of(),
				Map.of("topic", new ResponseWidget("text", "bar", null)));

		ValidationResult result = validator.validate(packWith(presentation));

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PRESENTATION_UNKNOWN_CHART_KIND")).hasSize(1);
	}

	// --- every response field must be a property of the goal's output type ----

	@Test
	void acceptsAResponseFieldTheGoalOutputTypeCarries() {
		var presentation = new Presentation("detail", Map.of(),
				Map.of("topic", new ResponseWidget("text", null, null)));

		ValidationResult result = validator.validate(packWithTopicBriefGoal(presentation));

		assertThat(result.isValid()).isTrue();
		assertThat(result.issuesWithCode("PRESENTATION_DANGLING_RESPONSE_FIELD")).isEmpty();
	}

	@Test
	void refusesAResponseFieldTheGoalOutputTypeDoesNotCarry() {
		var presentation = new Presentation("detail", Map.of(),
				Map.of("ghost", new ResponseWidget("text", null, null)));

		ValidationResult result = validator.validate(packWithTopicBriefGoal(presentation));

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PRESENTATION_DANGLING_RESPONSE_FIELD")).hasSize(1);
	}

	@Test
	void refusesAResponseFieldWhenTheGoalOutputIsDeclaredOnlyByItsShortName() {
		// The goal names its output by the fully qualified name while types/ carries the
		// short name, so the response check must resolve the retry; without it the
		// unresolved type would let the dangling field pass unreported.
		var presentation = new Presentation("detail", Map.of(),
				Map.of("ghost", new ResponseWidget("text", null, null)));
		var pack = new AgentSpec(new AgentSpecManifest("present", "1.0.0"),
				new GoalStepSpec("goal", "workDone", "The work is done", "com.example.TopicBrief", true), presentation,
				List.of(actOnIt()), List.of(topicBrief()));

		ValidationResult result = validator.validate(pack);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PRESENTATION_DANGLING_RESPONSE_FIELD")).hasSize(1);
	}

	@Test
	void skipsTheResponseFieldCheckWhenTheGoalOutputIsAFrameworkType() {
		// The fixture pack's goal outputs BackgroundMessage, a framework type with no
		// own-property list, so an unmatched response key raises no dangling finding.
		var presentation = new Presentation("detail", Map.of(),
				Map.of("ghost", new ResponseWidget("text", null, null)));

		ValidationResult result = validator.validate(packWith(presentation));

		assertThat(result.issuesWithCode("PRESENTATION_DANGLING_RESPONSE_FIELD")).isEmpty();
	}

	// --- fixtures ------------------------------------------------------------

	private static AgentSpec packWith(Presentation presentation) {
		return new AgentSpec(new AgentSpecManifest("present", "1.0.0"), goal(), presentation, List.of(actOnIt()),
				List.of(topicBrief()));
	}

	private static AgentSpec packWithTopicBriefGoal(Presentation presentation) {
		return new AgentSpec(new AgentSpecManifest("present", "1.0.0"),
				new GoalStepSpec("goal", "workDone", "The work is done", "TopicBrief", true), presentation,
				List.of(actOnIt()), List.of(topicBrief()));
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
