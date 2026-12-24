/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecWriterGoldenTest {

	@Nested
	class AFullyDeclaredPack {

		@Test
		void outputMatchesTheGoldenFixtureByteForByte(@TempDir Path dir) throws Exception {
			assertGoldenMatches(fullPack(), "full", dir);
		}

	}

	@Nested
	class AMinimallyDeclaredPack {

		@Test
		void outputMatchesTheGoldenFixtureByteForByte(@TempDir Path dir) throws Exception {
			assertGoldenMatches(minimalPack(), "minimal", dir);
		}

	}

	private static void assertGoldenMatches(AgentSpec pack, String goldenName, Path dir) throws Exception {
		new AgentSpecWriter().write(pack, dir);
		Path golden = Path.of(AgentSpecWriterGoldenTest.class.getResource("/golden/" + goldenName).toURI());

		assertThat(relativeFiles(dir)).containsExactlyInAnyOrderElementsOf(relativeFiles(golden));
		for (String rel : relativeFiles(golden)) {
			assertThat(Files.readAllBytes(dir.resolve(rel))).as(rel).isEqualTo(Files.readAllBytes(golden.resolve(rel)));
		}
	}

	private static List<String> relativeFiles(Path root) throws Exception {
		try (Stream<Path> files = Files.walk(root)) {
			return files.filter(Files::isRegularFile).map((p) -> root.relativize(p).toString()).sorted().toList();
		}
	}

	// A presentation with two bindings would pin Map.copyOf's iteration order, which is
	// not part of the writer's contract — one binding keeps the fixture deterministic.
	static AgentSpec fullPack() {
		AgentSpecManifest manifest = new AgentSpecManifest("golden-reporter", "2.1.0", "GOAP", "gpt-4o-mini",
				"Summarise this quarter's incidents.");
		GoalStepSpec goal = GoalStepSpec.exportedGoal("reportReady",
				"The report has been written and is ready for review", "GoldenReport");
		Presentation presentation = new Presentation("detail", Map.of("report", "GoldenReport"));

		ActionStepSpec gather = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "gather", "Gather the raw incident notes",
				List.of(SampleAgentSpecs.USER_INPUT), "IncidentNotes",
				"Collect the incident notes for: {{userInput.content}}", List.of(), List.of("notesGathered"), 0.5, 2.0,
				true, false, List.of("file"), List.of(ReferenceSpec.of("release-notes")));
		ActionStepSpec write = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "writeReport",
				"Write the report from the notes", List.of("IncidentNotes"), "GoldenReport",
				"Write the report from these notes:\n{{incidentNotes.content}}", null, null, null, null, null, null,
				null, null);

		DynamicTypeDef notes = new DynamicTypeDef("IncidentNotes", "The raw incident notes",
				List.of(new PropertyDef("content", "string", "The collected notes")), List.of(), null);
		DynamicTypeDef report = new DynamicTypeDef("GoldenReport", "The finished report",
				List.of(new PropertyDef("summary", "string", "One-paragraph summary"),
						new PropertyDef("incidentCount", "integer", "How many incidents the report covers")),
				List.of("BaseReport"), true);

		return new AgentSpec(manifest, goal, presentation, List.of(gather, write), List.of(notes, report));
	}

	static AgentSpec minimalPack() {
		AgentSpecManifest manifest = new AgentSpecManifest("golden-minimal", "0.1.0");
		GoalStepSpec goal = GoalStepSpec.exportedGoal("done", "A single-step agent spec",
				SampleAgentSpecs.BACKGROUND_MESSAGE);
		ActionStepSpec say = ActionStepSpec.action("say", "Say the input back", List.of(SampleAgentSpecs.USER_INPUT),
				SampleAgentSpecs.BACKGROUND_MESSAGE, "Repeat: {{userInput.content}}");
		return new AgentSpec(manifest, goal, List.of(say), List.of());
	}

}
