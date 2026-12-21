/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.io.AgentsPackWriter;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.studio.skill.SaveSkillFileRequest;
import org.iromu.embabel.smith.studio.skill.SaveSkillFileResponse;
import org.iromu.embabel.smith.studio.skill.SkillFilesResponse;
import org.iromu.embabel.smith.studio.storage.StorageNotConfiguredException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Offline tests for the store's write paths: a pack whose goal names no output type is
 * refused rather than stored, because such a goal asks for nothing and the canvas draws
 * no edge into it.
 */
class StoreControllerTest {

	@TempDir
	Path sourceRoot;

	private final ProcessStore store = mock(ProcessStore.class);

	private final StoreController controller = new StoreController(this.store);

	/**
	 * A pack whose goal names no output type, as the stored {@code ui-verify-pack} does.
	 */
	private static AgentSpec goalWithNoOutputType() {
		return packWithGoalOutputType(null);
	}

	/** The same pack with the goal's output type named, which is what makes it sound. */
	private static AgentSpec goalWithOutputType() {
		return packWithGoalOutputType("Insight");
	}

	private static AgentSpec packWithGoalOutputType(String goalOutput) {
		GoalStepSpec goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, "insight", "", goalOutput, true);
		return new AgentSpec(new AgentSpecManifest("ui-verify-pack", "1.0.0"), goal,
				List.of(ActionStepSpec.action("summarise", "summarise the input", List.of("UserInput"), "Insight",
						"summarise {{userInput.content}}")),
				List.of(new DynamicTypeDef("Insight", "the insight", null, null, null)));
	}

	/**
	 * The same pack with one step input no type declaration or framework type answers to.
	 */
	private static AgentSpec packWithDanglingInput() {
		GoalStepSpec goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, "insight", "", "Insight", true);
		return new AgentSpec(new AgentSpecManifest("ui-verify-pack", "1.0.0"), goal,
				List.of(ActionStepSpec.action("summarise", "summarise the input", List.of("UserInput", "Ghost"),
						"Insight", "summarise {{userInput.content}} and {{ghost.content}}")),
				List.of(new DynamicTypeDef("Insight", "the insight", null, null, null)));
	}

	/**
	 * A connected agents-pack member: it reads UserInput and produces its own goal
	 * output.
	 */
	private static AgentSpec connectedAgent(String name) {
		GoalStepSpec goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, name + "-goal", "", name + "_Out", true);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goal,
				List.of(ActionStepSpec.action("work", "does the work", List.of("UserInput"), name + "_Out",
						"do the work on {{userInput.content}}")),
				List.of(new DynamicTypeDef(name + "_Out", "the output", null, null, null)));
	}

	/** A member no earlier agent feeds: its only input is one nothing produces. */
	private static AgentSpec disconnectedAgent(String name) {
		GoalStepSpec goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, name + "-goal", "", name + "_Out", true);
		return new AgentSpec(
				new AgentSpecManifest(name, "1.0.0"), goal, List.of(ActionStepSpec.action("work", "works the ghost",
						List.of("Ghost"), name + "_Out", "work the ghost")),
				List.of(new DynamicTypeDef(name + "_Out", "the output", null, null, null)));
	}

	private void storeSaves() {
		when(this.store.savePack(any()))
			.thenReturn(new ProcessStore.PackRecord("ui-verify-pack", "insight", 1, "2026-12-03T00:00:00Z"));
	}

	@Nested
	class ListingSpecs {

		@Test
		void returnsTheStoresUnifiedListing() {
			var coding = new StoredSpecInfo("coding", "spec", "change", 3, 1, 2, "2026-12-03T18:04:12Z");
			when(StoreControllerTest.this.store.listSpecs()).thenReturn(List.of(coding));

			assertThat(controller.listSpecs()).containsExactly(coding);
		}

	}

	@Nested
	class SavingAPack {

		@Test
		void refusesAGoalThatNamesNoOutputTypeWithoutStoringIt() {
			SavePackResponse response = controller.savePack(new SavePackRequest(goalWithNoOutputType()));
			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("output type");
			verify(StoreControllerTest.this.store, never()).savePack(any());
		}

		@Test
		void storesAWellFormedPack() {
			storeSaves();
			SavePackResponse response = controller.savePack(new SavePackRequest(goalWithOutputType()));
			assertThat(response.ok()).isTrue();
			assertThat(response.name()).isEqualTo("ui-verify-pack");
		}

		@Test
		void refusesAGoalNoStepProduces() {
			AgentSpec pack = packWithGoalOutputType("Unreachable");
			SavePackResponse response = controller.savePack(new SavePackRequest(pack));
			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("unreachable");
			verify(StoreControllerTest.this.store, never()).savePack(any());
		}

	}

	@Nested
	class LoadingAPack {

		@Test
		void carriesNoWarningsForAPackThatValidatesClean() {
			when(StoreControllerTest.this.store.loadPack("ui-verify-pack")).thenReturn(goalWithOutputType());

			StoredPackResponse response = controller.loadPack("ui-verify-pack");

			assertThat(response.error()).isNull();
			assertThat(response.warnings()).isEmpty();
		}

		@Test
		void carriesTheFindingsOfAPackThatDoesNotValidate() {
			when(StoreControllerTest.this.store.loadPack("ui-verify-pack")).thenReturn(packWithDanglingInput());

			StoredPackResponse response = controller.loadPack("ui-verify-pack");

			assertThat(response.error()).isNull();
			assertThat(response.pack()).isNotNull();
			assertThat(response.warnings()).isNotEmpty();
			assertThat(response.warnings()).anyMatch((warning) -> warning.contains("Ghost"));
		}

		@Test
		void reportsAStorageFailureAsAStructuredError() {
			when(StoreControllerTest.this.store.loadPack("ui-verify-pack"))
				.thenThrow(new StorageNotConfiguredException());

			StoredPackResponse response = controller.loadPack("ui-verify-pack");

			assertThat(response.pack()).isNull();
			assertThat(response.error()).contains("Storage not configured");
		}

	}

	@Nested
	class ImportingAPackFromDisk {

		@Test
		void refusesAGoalThatNamesNoOutputTypeWithoutStoringIt() throws IOException {
			Path dir = sourceRoot.resolve("ui-verify-pack");
			new AgentSpecWriter().write(goalWithNoOutputType(), dir);
			ImportPackResponse response = controller.importPack(new ImportPackRequest(dir.toString()));
			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("output type");
			verify(StoreControllerTest.this.store, never()).savePack(any());
		}

		@Test
		void storesAWellFormedPack() throws IOException {
			storeSaves();
			Path dir = sourceRoot.resolve("ui-verify-pack");
			new AgentSpecWriter().write(goalWithOutputType(), dir);
			ImportPackResponse response = controller.importPack(new ImportPackRequest(dir.toString()));
			assertThat(response.ok()).isTrue();
			assertThat(response.name()).isEqualTo("ui-verify-pack");
		}

		@Test
		void refusesAPackWithADanglingTypeWithoutStoringIt() throws IOException {
			Path dir = sourceRoot.resolve("ui-verify-pack");
			new AgentSpecWriter().write(packWithDanglingInput(), dir);

			ImportPackResponse response = controller.importPack(new ImportPackRequest(dir.toString()));

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("not valid").contains("Ghost");
			verify(StoreControllerTest.this.store, never()).savePack(any());
		}

	}

	@Nested
	class ImportingAnAgentsPackFromDisk {

		@Test
		void storesAWellFormedAgentsPackFolder() throws IOException {
			when(StoreControllerTest.this.store.saveAgentsPack(any())).thenAnswer((invocation) -> {
				AgentsPack saved = invocation.getArgument(0);
				return new ProcessStore.AgentsPackRecord(saved.process(), saved.agents().size(),
						"2026-12-03T00:00:00Z");
			});
			Path dir = sourceRoot.resolve("coding-agent");
			new AgentsPackWriter().write(new AgentsPack("coding-agent", List.of(connectedAgent("survey"))), dir);

			ImportPackResponse response = controller.importPack(new ImportPackRequest(dir.toString()));

			assertThat(response.ok()).isTrue();
			assertThat(response.name()).isEqualTo("coding-agent");
			verify(StoreControllerTest.this.store).saveAgentsPack(any());
			verify(StoreControllerTest.this.store, never()).savePack(any());
		}

		@Test
		void refusesAnAgentsPackWithADisconnectedAgent() throws IOException {
			Path dir = sourceRoot.resolve("broken-pack");
			new AgentsPackWriter()
				.write(new AgentsPack("broken-pack", List.of(connectedAgent("alpha"), disconnectedAgent("beta"))), dir);

			ImportPackResponse response = controller.importPack(new ImportPackRequest(dir.toString()));

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("not valid").contains("Ghost");
			verify(StoreControllerTest.this.store, never()).saveAgentsPack(any());
		}

	}

	@Nested
	class SkillFiles {

		@Test
		void returnsThePackStoredSkillFiles() {
			when(StoreControllerTest.this.store.loadPack("ui-verify-pack")).thenReturn(goalWithOutputType());
			when(StoreControllerTest.this.store.loadPackFiles("ui-verify-pack"))
				.thenReturn(Map.of("skills/repo-map/SKILL.md", "# Map"));

			SkillFilesResponse response = controller.skillFiles("ui-verify-pack");

			assertThat(response.ok()).isTrue();
			assertThat(response.files()).singleElement().satisfies((file) -> {
				assertThat(file.path()).isEqualTo("skills/repo-map/SKILL.md");
				assertThat(file.content()).isEqualTo("# Map");
			});
		}

		@Test
		void anUnknownPackFailsWithAStructuredError() {
			when(StoreControllerTest.this.store.loadPack("nope")).thenReturn(null);

			SkillFilesResponse response = controller.skillFiles("nope");

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("No saved pack");
			assertThat(response.files()).isEmpty();
		}

		@Test
		void savesAFileUnderTheSkillsFolder() {
			SaveSkillFileResponse response = controller.saveSkillFile("ui-verify-pack",
					new SaveSkillFileRequest("skills/repo-map/SKILL.md", "# Edited"));

			assertThat(response.ok()).isTrue();
			verify(StoreControllerTest.this.store).savePackFile("ui-verify-pack", "skills/repo-map/SKILL.md",
					"# Edited");
		}

		@Test
		void refusesATraversalPathWithoutWriting() {
			SaveSkillFileResponse response = controller.saveSkillFile("ui-verify-pack",
					new SaveSkillFileRequest("skills/../../secret.md", "leak"));

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("skills/");
			verify(StoreControllerTest.this.store, never()).savePackFile(any(), any(), any());
		}

		@Test
		void refusesAnAbsolutePathWithoutWriting() {
			SaveSkillFileResponse response = controller.saveSkillFile("ui-verify-pack",
					new SaveSkillFileRequest("/etc/passwd", "leak"));

			assertThat(response.ok()).isFalse();
			verify(StoreControllerTest.this.store, never()).savePackFile(any(), any(), any());
		}

		@Test
		void refusesAPathOutsideTheSkillsFolderWithoutWriting() {
			SaveSkillFileResponse response = controller.saveSkillFile("ui-verify-pack",
					new SaveSkillFileRequest("manifest.yml", "overwrite"));

			assertThat(response.ok()).isFalse();
			verify(StoreControllerTest.this.store, never()).savePackFile(any(), any(), any());
		}

	}

}
