/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TuiGoalListingTest {

	@TempDir
	Path library;

	private final TuiGoalListing listing = new TuiGoalListing();

	@Nested
	class Listing {

		@Test
		void aSourcesGoalsAreOfferedWithWhetherTheyNeedInput() throws IOException {
			writePack(library.resolve("plain"), "plain-pack", "plainPackGoal", null, false);
			writePack(library.resolve("needing"), "needing-pack", "needingGoal", null, true);

			var goals = listing.list("folder:" + library, TrustTier.HIGH);

			assertThat(goals).extracting(TuiGoalListing.RunnableGoal::name)
				.containsExactlyInAnyOrder("plainPackGoal", "needingGoal");
			assertThat(goals).anySatisfy((goal) -> {
				assertThat(goal.name()).isEqualTo("needingGoal");
				assertThat(goal.requiresInput()).isTrue();
			});
			assertThat(goals).anySatisfy((goal) -> {
				assertThat(goal.name()).isEqualTo("plainPackGoal");
				assertThat(goal.requiresInput()).isFalse();
			});
		}

		@Test
		void aRetiredPackIsNotOfferedWhileAHealthyPackIs() throws IOException {
			writePack(library.resolve("healthy"), "healthy-pack", "healthyPackGoal", null, false);
			Path retired = writePack(library.resolve("retired"), "retired-pack", "retiredPackGoal", null, false);
			Files.writeString(retired.resolve(LifecycleSidecar.FILE_NAME), "state: retired\n");

			var offered = listing.list("folder:" + library, TrustTier.HIGH);

			assertThat(offered).extracting(TuiGoalListing.RunnableGoal::name)
				.contains("healthyPackGoal")
				.doesNotContain("retiredPackGoal");
		}

		@Test
		void aTierRefusedPackMeansNoGoalsAreOfferedWhileTheSameSourceOffersThemUnderHigh() throws IOException {
			writePack(library.resolve("plain"), "plain-pack", "plainPackGoal", null, false);
			writePack(library.resolve("shell"), "shell-pack", "shellPackGoal", "shell", false);

			var standard = listing.list("folder:" + library, TrustTier.STANDARD);
			assertThat(standard).isEmpty();

			var high = listing.list("folder:" + library, TrustTier.HIGH);
			assertThat(high).extracting(TuiGoalListing.RunnableGoal::name)
				.containsExactlyInAnyOrder("plainPackGoal", "shellPackGoal");
		}

		@Test
		void anUnreadableSourceRaisesNamingIt() {
			var missing = library.resolve("not-yet");

			assertThatThrownBy(() -> listing.list("folder:" + missing, TrustTier.HIGH))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("folder:" + missing);
		}

	}

	private Path writePack(Path pack, String name, String goal, String toolGroup, boolean needsInput)
			throws IOException {
		Files.createDirectories(pack.resolve("steps"));
		// The validator requires the types/ directory even when it stays empty.
		Files.createDirectories(pack.resolve("types"));
		Files.writeString(pack.resolve("manifest.yml"), "name: " + name + "\nversion: 1.0.0\n");
		Files.writeString(pack.resolve("goal.yml"), """
				stepType: goal
				name: %s
				description: "A goal the listing test reads"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""".formatted(goal));
		var groups = (toolGroup == null) ? "" : "toolGroups:\n  - " + toolGroup + "\n";
		// The validator refuses a step that declares UserInput without interpolating it.
		var inputs = needsInput ? "inputTypeNames:\n  - UserInput\n" : "";
		var prompt = needsInput ? """
				prompt: |
				  Do the thing the user asked for.
				  User request: {{userInput.content}}
				""" : """
				prompt: |
				  Do the thing, with no input of the user's.
				""";
		Files.writeString(pack.resolve("steps/do.yml"), """
				stepType: action
				name: do
				description: "A step the listing test reads"
				""" + inputs + groups + """
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				""" + prompt);
		return pack;
	}

}
