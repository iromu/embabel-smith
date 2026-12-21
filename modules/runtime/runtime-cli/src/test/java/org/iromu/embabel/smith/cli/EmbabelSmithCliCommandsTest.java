/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmbabelSmithCliCommandsTest {

	private static final String DEFAULT_SOURCE = "folder:configured-source";

	private static final String DEFAULT_TIER = "HIGH";

	@TempDir
	Path library;

	@Nested
	class Run {

		@Test
		void aSuccessfulRunMatchesTheRunSuccessGolden() throws IOException {
			var commands = commandsOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(true, "the answer", null, null, List.of(), null)));

			assertOutputMatchesGolden("run-success", commands.run(null, null, null, null, null));
		}

		@Test
		void theIngestNotesMatchTheRunIngestNotesGolden() throws IOException {
			var commands = commandsOver(stubRunService(new AtomicReference<>(), new AgentSpecRunService.RunResult(true,
					"the answer", null, null, List.of("the pack carries scripts, not executed"), null)));

			assertOutputMatchesGolden("run-ingest-notes", commands.run(null, null, null, null, null));
		}

		@Test
		void aFailedRunMatchesTheRunErrorGolden() throws IOException {
			var commands = commandsOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(false, null, "the model refused", null, List.of(), null)));

			assertOutputMatchesGolden("run-error", commands.run(null, null, null, null, null));
		}

		@Test
		void theDeploymentConfigurationFillsWhatNoOptionNames() {
			var captured = new AtomicReference<RunCall>();
			var commands = commandsOver(stubRunService(captured,
					new AgentSpecRunService.RunResult(true, "the answer", null, null, List.of(), null)));

			commands.run(null, null, null, null, null);
			assertThat(captured.get()).isEqualTo(new RunCall(DEFAULT_SOURCE, null, null, null, TrustTier.HIGH));
		}

		@Test
		void theOptionsReachTheRunServiceVerbatim() {
			var captured = new AtomicReference<RunCall>();
			var commands = commandsOver(stubRunService(captured,
					new AgentSpecRunService.RunResult(true, "the answer", null, null, List.of(), null)));

			commands.run("folder:other", "someGoal", "some input", "GOAP", "standard");
			assertThat(captured.get())
				.isEqualTo(new RunCall("folder:other", "someGoal", "some input", "GOAP", TrustTier.STANDARD));
		}

		@Test
		void anUnknownTrustTierIsRefusedNamingTheValidOnes() {
			var commands = commandsOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(true, "the answer", null, null, List.of(), null)));

			assertThatThrownBy(() -> commands.run(null, null, null, null, "supreme"))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Unknown trust tier 'supreme'")
				.hasMessageContaining("STANDARD or HIGH");
		}

	}

	@Nested
	class Goals {

		@Test
		void aRetiredPackIsNotOfferedWhileAHealthyPackIs() throws IOException {
			writePack(library.resolve("healthy"), "healthy-pack", "healthyPackGoal", null);
			Path retired = writePack(library.resolve("retired"), "retired-pack", "retiredPackGoal", null);
			Files.writeString(retired.resolve(LifecycleSidecar.FILE_NAME), "state: retired\n");

			var offered = commandsOver(null).goals("folder:" + library);
			// The control: the filter is not blanket — a healthy pack beside the retired
			// one is offered, so the retired pack's absence is the lifecycle check's
			// doing.
			assertThat(offered).contains("healthyPackGoal").doesNotContain("retiredPackGoal");
		}

		@Test
		void aPackWhoseToolGroupTheTierForbidsIsNotOfferedWhileAnAllowedOneIs() throws IOException {
			writePack(library.resolve("plain"), "plain-pack", "plainPackGoal", null);
			// The combination the runtime's own refusal states already demonstrate: the
			// shell tool group under STANDARD, the shell-runner pack's shape.
			writePack(library.resolve("shell"), "shell-pack", "shellPackGoal", "shell");

			var standard = new EmbabelSmithCliCommands(null,
					new EmbabelSmithProperties(List.of(DEFAULT_SOURCE), "STANDARD", null, null, null));
			assertThat(standard.goals("folder:" + library)).contains("plainPackGoal").doesNotContain("shellPackGoal");

			var high = new EmbabelSmithCliCommands(null,
					new EmbabelSmithProperties(List.of(DEFAULT_SOURCE), "HIGH", null, null, null));
			assertThat(high.goals("folder:" + library)).contains("shellPackGoal");
		}

		@Test
		void theShippedCatalogIsOfferedWholeUnderTheTierTheModuleBootsWith() {
			// The catalog the module runs by default: the flat packs, whose goals are the
			// whole exported set under HIGH — the tier allows every tool group, so
			// arithmetic's math and shell-runner's shell travel with the rest.
			var offered = commandsOver(null).goals("folder:../../../agent-specs");
			assertThat(offered).contains("cliDone", "explainerComplete", "topicExtracted");
		}

		@Test
		void aSourceExportingNoGoalsSaysSo() {
			// The temp directory carries no pack, so the source resolves to nothing.
			assertThat(commandsOver(null).goals("folder:" + library))
				.isEqualTo("No goals exported by folder:" + library);
		}

		@Test
		void anUnreadableSourceRaisesNamingIt() {
			var missing = library.resolve("not-yet");

			assertThatThrownBy(() -> commandsOver(null).goals("folder:" + missing))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("folder:" + missing);
		}

	}

	private record RunCall(String sourceUri, String goal, String input, String planner, TrustTier tier) {
	}

	private static EmbabelSmithCliCommands commandsOver(AgentSpecRunService runService) {
		return new EmbabelSmithCliCommands(runService,
				new EmbabelSmithProperties(List.of(DEFAULT_SOURCE), DEFAULT_TIER, null, null, null));
	}

	// Line-for-line so the blank line separating the ingest notes from the goal output
	// stays visible in the fixture.
	private static void assertOutputMatchesGolden(String name, String actual) throws IOException {
		var resource = EmbabelSmithCliCommandsTest.class.getResourceAsStream("/golden/" + name + ".txt");
		assertThat(resource).as("the golden fixture %s.txt", name).isNotNull();
		try (var reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
			assertThat(actual.lines().toList()).isEqualTo(reader.lines().toList());
		}
	}

	// A stub over the run service that records the call and answers with a fixed result.
	// The platform is null and never touched: the stub overrides the one method the
	// command
	// calls, and the engine the stub stands in for is the runtime module's concern.
	private static AgentSpecRunService stubRunService(AtomicReference<RunCall> captured,
			AgentSpecRunService.RunResult result) {
		return new AgentSpecRunService(null) {
			@Override
			public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier) {
				captured.set(new RunCall(sourceUri, goal, input, plannerOverride, tier));
				return result;
			}
		};
	}

	// A pack in the shape the runtime's own test packs carry: manifest, goal, one action
	// step over UserInput. The tool group is optional — null declares none.
	private static Path writePack(Path pack, String name, String goal, String toolGroup) throws IOException {
		Files.createDirectories(pack.resolve("steps"));
		// The validator requires the types/ directory to exist even when it stays
		// empty — a pack without it is refused before its steps are ever read.
		Files.createDirectories(pack.resolve("types"));
		Files.writeString(pack.resolve("manifest.yml"), "name: " + name + "\nversion: 1.0.0\n");
		Files.writeString(pack.resolve("goal.yml"), """
				stepType: goal
				name: %s
				description: "A goal the offering test reads"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""".formatted(goal));
		var groups = (toolGroup == null) ? "" : "toolGroups:\n  - " + toolGroup + "\n";
		// The prompt interpolates the declared input: a step whose prompt never names
		// its input is refused by the validator, and a refused pack is no pack at all.
		Files.writeString(pack.resolve("steps/do.yml"), """
				stepType: action
				name: do
				description: "A step the offering test reads"
				inputTypeNames:
				  - UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				""" + groups + """
				prompt: |
				  Do the thing the user asked for.
				  User request: {{userInput.content}}
				""");
		return pack;
	}

}
