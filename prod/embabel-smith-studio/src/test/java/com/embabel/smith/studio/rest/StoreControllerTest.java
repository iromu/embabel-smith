/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest;

import com.embabel.smith.common.io.AgentSpecWriter;
import com.embabel.smith.common.model.ActionStepSpec;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.model.AgentSpecManifest;
import com.embabel.smith.common.model.GoalStepSpec;
import com.embabel.smith.studio.rest.dto.ImportPackRequest;
import com.embabel.smith.studio.rest.dto.ImportPackResponse;
import com.embabel.smith.studio.rest.dto.SavePackRequest;
import com.embabel.smith.studio.rest.dto.SavePackResponse;
import com.embabel.smith.studio.store.ProcessStore;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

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
		return new AgentSpec(
				new AgentSpecManifest("ui-verify-pack", "1.0.0"), goal, List.of(ActionStepSpec.action("summarise",
						"summarise the input", List.of("UserInput"), "Insight", "summarise {{userInput.content}}")),
				List.of());
	}

	private void storeSaves() {
		when(this.store.savePack(any()))
			.thenReturn(new ProcessStore.PackRecord("ui-verify-pack", "insight", 1, "2026-12-03T00:00:00Z"));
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

	}

}
