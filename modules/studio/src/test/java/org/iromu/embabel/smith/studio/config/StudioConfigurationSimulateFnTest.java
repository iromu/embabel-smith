/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.studio.storage.StorageNotConfiguredException;
import org.iromu.embabel.smith.studio.store.ProcessStore;
import org.iromu.embabel.smith.studio.store.SimulateController;
import org.iromu.embabel.smith.studio.store.SimulateResponse;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Offline tests for the simulate seam's skill restore: the in-memory model carries no
 * skills, so the throwaway folder is only a pack the folder source can accept when the
 * skill files the studio stored for the pack are written back under it — a step declaring
 * a reference the rewritten pack carries nothing for is refused by the source.
 */
class StudioConfigurationSimulateFnTest {

	private final ProcessStore store = mock(ProcessStore.class);

	private final AgentSpecRunService runService = mock(AgentSpecRunService.class);

	@Test
	void theStoredSkillFilesAreRestoredUnderThePackBeforeTheRun() {
		when(this.store.loadPackFiles("prepper")).thenReturn(Map.of("skills/web-search/SKILL.md", "# Search"));
		AtomicReference<Path> packDir = new AtomicReference<>();
		stubRun(packDir);

		SimulateResponse response = simulate().simulate(packWithSkillReference(), "a meeting to prepare", null);

		assertThat(response.success()).isTrue();
		assertThat(packDir.get().resolve("skills/web-search/SKILL.md")).hasContent("# Search");
	}

	@Test
	void anUnboundStorageRestoresNothingAndTheRunStillHappens() {
		when(this.store.loadPackFiles("prepper")).thenThrow(new StorageNotConfiguredException());
		AtomicReference<Path> packDir = new AtomicReference<>();
		stubRun(packDir);

		SimulateResponse response = simulate().simulate(packWithSkillReference(), "a meeting to prepare", null);

		assertThat(response.success()).isTrue();
		assertThat(packDir.get().resolve("skills")).doesNotExist();
	}

	@Test
	void aPackWithNoStoredFilesRunsUnchanged() {
		when(this.store.loadPackFiles("prepper")).thenReturn(Map.of());
		AtomicReference<Path> packDir = new AtomicReference<>();
		stubRun(packDir);

		SimulateResponse response = simulate().simulate(packWithSkillReference(), "a meeting to prepare", null);

		assertThat(response.success()).isTrue();
		assertThat(packDir.get().resolve("skills")).doesNotExist();
		verify(this.store).loadPackFiles("prepper");
	}

	private SimulateController.SimulateFn simulate() {
		return StudioConfiguration.simulateFn(this.runService, this.store, new AgentSpecWriter());
	}

	/**
	 * Stubs the run to capture the throwaway folder's pack directory and answer as a
	 * successful run.
	 */
	private void stubRun(AtomicReference<Path> packDir) {
		when(this.runService.run(anyString(), any(), any(), any(), any(), any())).thenAnswer((invocation) -> {
			String source = invocation.getArgument(0);
			Path tmp = Path.of(source.substring("folder:".length()));
			packDir.set(tmp.resolve("prepper"));
			return new AgentSpecRunService.RunResult(true, "the briefing", null, null, List.of(), null);
		});
	}

	/** A pack whose step declares a skill reference, as prepper's does. */
	private static AgentSpec packWithSkillReference() {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "researchParticipants",
				"Research every participant", List.of("Meeting"), "Participants", "Research {{meeting}}", null, null,
				null, null, null, null, null, List.of("web-search"));
		return new AgentSpec(new AgentSpecManifest("prepper", "1.0.0"),
				GoalStepSpec.exportedGoal("prepare", "Prepare the briefing", "Participants"), List.of(step), List.of());
	}

}
