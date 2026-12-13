/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationResult;
import org.iromu.embabel.smith.specsource.FolderSpecSource;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SingleShotAgentSpecGeneratorTest {

	@TempDir
	Path tmp;

	private final AgentSpecValidator validator = new AgentSpecValidator();

	private SingleShotAgentSpecGenerator generator() throws IOException {
		return generator(cannedAnswer());
	}

	private SingleShotAgentSpecGenerator generator(String answer) {
		return new SingleShotAgentSpecGenerator((system, user) -> answer, "system prompt");
	}

	private static String cannedAnswer() throws IOException {
		return Files.readString(Path.of("src/test/resources/fixtures/process_raw.json"));
	}

	@Nested
	class ThePromptFraming {

		@Test
		void theDescriptionArrivesInsideDocumentTags() throws IOException {
			String answer = cannedAnswer();
			String[] seen = new String[1];
			SingleShotAgentSpecGenerator generator = new SingleShotAgentSpecGenerator((system, user) -> {
				seen[0] = user;
				return answer;
			}, "system prompt");

			generator.generate("handle chilled goods receipt at the cold store");

			assertThat(seen[0]).contains("<document>\nhandle chilled goods receipt at the cold store\n</document>");
		}

		@Test
		void fencesAndProseAroundTheJsonAreStripped() {
			String answer = "Here is the spec:\n```json\n"
					+ "{\"manifest\": {\"name\": \"tiny\", \"version\": \"1.0.0\"},"
					+ " \"goal\": {\"stepType\": \"goal\", \"name\": \"done\", \"description\": \"done\","
					+ " \"outputTypeName\": \"BackgroundMessage\"},"
					+ " \"steps\": [{\"stepType\": \"action\", \"name\": \"say\", \"description\": \"say it\","
					+ " \"inputTypeNames\": [\"UserInput\"], \"outputTypeName\": \"BackgroundMessage\","
					+ " \"prompt\": \"say {{ user_input }}\"}], \"types\": []}\n```";

			AgentSpec pack = generator(answer).generate("say things").pack();

			assertThat(pack.manifest().name()).isEqualTo("tiny");
			assertThat(pack.goal().isExported()).isTrue();
			assertThat(pack.steps().get(0).prompt()).contains("{{userInput}}").doesNotContain("{{ user_input }}");
		}

		@Test
		void unparseableAnswerFailsRatherThanYieldingAnEmptySpec() {
			assertThatThrownBy(() -> generator("the model apologised").generate("anything"))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("No JSON object found");
		}

	}

	@Nested
	class TheParsedDraft {

		// The written pack's shape is pinned by the golden fixture; only the draft's own
		// claims stay here.
		@Test
		void theDraftNamesThePackAndReportsNoIssues() throws IOException {
			CompiledDraft draft = generator().generate("a business process");

			assertThat(draft.agentName()).isEqualTo(draft.pack().name());
			assertThat(draft.issues()).isEmpty();
		}

		@Test
		void manifestIsDerivedFromTheGoalWhenTheModelOmitsIt() {
			String answer = "{\"goal\": {\"stepType\": \"goal\", \"name\": \"final_decision\","
					+ " \"description\": \"the decision\", \"outputTypeName\": \"FinalDecision\"},"
					+ " \"steps\": [], \"types\": []}";

			AgentSpec pack = generator(answer).generate("decide").pack();

			assertThat(pack.manifest().name()).isEqualTo("final-decision");
			assertThat(pack.manifest().version()).isEqualTo("1.0.0");
		}

	}

	@Nested
	class TheWrittenPack {

		@Test
		void outputMatchesTheGoldenFixtureByteForByte() throws Exception {
			AgentSpec pack = generator().generate("a business process").pack();

			Path root = tmp.resolve("simulate");
			new AgentSpecWriter().write(pack, root.resolve(pack.name()));
			Path golden = Path.of(SingleShotAgentSpecGeneratorTest.class.getResource("/golden/single-shot").toURI());

			assertThat(relativeFiles(root.resolve(pack.name())))
				.containsExactlyInAnyOrderElementsOf(relativeFiles(golden));
			for (String rel : relativeFiles(golden)) {
				assertThat(Files.readAllBytes(root.resolve(pack.name()).resolve(rel))).as(rel)
					.isEqualTo(Files.readAllBytes(golden.resolve(rel)));
			}
		}

		@Test
		void passesOnDiskValidationAndIsDiscoverable() throws IOException {
			AgentSpec pack = generator().generate("a business process").pack();

			Path root = tmp.resolve("simulate");
			new AgentSpecWriter().write(pack, root.resolve(pack.name()));

			ValidationResult onDisk = SingleShotAgentSpecGeneratorTest.this.validator
				.validate(root.resolve(pack.name()));
			assertThat(onDisk.issues()).isEmpty();

			var source = new FolderSpecSource("folder:" + root, root);
			assertThat(source.resolve().packs()).hasSize(1);
		}

	}

	private static List<String> relativeFiles(Path root) throws IOException {
		try (Stream<Path> files = Files.walk(root)) {
			return files.filter(Files::isRegularFile).map((p) -> root.relativize(p).toString()).sorted().toList();
		}
	}

}
