/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.common.testsupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

// The canonical pack library the surfaces' goal-offering filters are diffed against: one
// healthy pack, one the lifecycle sidecar retired, one declaring the shell tool group. Each
// surface builds this library into a fresh directory and compares its offering with the
// expected set below, so the surfaces cannot drift into disagreeing about what a run would
// accept. JDK-only and Spring-free: the test-jar rides on every surface's test classpath,
// which must not gain a dependency from it.
public final class OfferingContract {

	public static final String STANDARD = "STANDARD";

	public static final String HIGH = "HIGH";

	public static final String HEALTHY_GOAL = "healthyPackGoal";

	public static final String RETIRED_GOAL = "retiredPackGoal";

	public static final String SHELL_GOAL = "shellPackGoal";

	private OfferingContract() {
	}

	// Builds the three-pack library under the target directory and returns it. Callers
	// give
	// a fresh directory per reading: a surface that caches the source read once would
	// never
	// see a later change, and one library reused across tiers would defeat the
	// comparison.
	public static Path buildLibrary(Path target) {
		try {
			Files.createDirectories(target);
			writePack(target.resolve("healthy"), "healthy-pack", HEALTHY_GOAL, null);
			Path retired = writePack(target.resolve("retired"), "retired-pack", RETIRED_GOAL, null);
			// The file name and content mirror the runtime's LifecycleSidecar, which the
			// test-jar cannot name: common must not depend on the runtime, in any scope.
			Files.writeString(retired.resolve("lifecycle.yml"), "state: retired\n");
			writePack(target.resolve("shell"), "shell-pack", SHELL_GOAL, "shell");
			return target;
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot build the offering-contract library at " + target, ex);
		}
	}

	// The goal names a surface may offer under the named tier: STANDARD keeps only the
	// healthy pack — the retired one is out of the library and the shell pack's tool
	// group
	// is beyond the tier — and HIGH admits the shell pack beside the healthy one.
	public static Set<String> offeredUnder(String tier) {
		return switch (tier) {
			case STANDARD -> Set.of(HEALTHY_GOAL);
			case HIGH -> Set.of(HEALTHY_GOAL, SHELL_GOAL);
			default -> throw new IllegalArgumentException("Unknown trust tier '" + tier + "'");
		};
	}

	// A pack in the shape the surfaces' own fixture tests carry: manifest, goal, one
	// action
	// step over UserInput. The tool group is optional — null declares none.
	private static Path writePack(Path pack, String name, String goal, String toolGroup) throws IOException {
		Files.createDirectories(pack.resolve("steps"));
		// The validator requires the types/ directory to exist even when it stays empty —
		// a pack without it is refused before its steps are ever read.
		Files.createDirectories(pack.resolve("types"));
		Files.writeString(pack.resolve("manifest.yml"), "name: " + name + "\nversion: 1.0.0\n");
		Files.writeString(pack.resolve("goal.yml"), """
				stepType: goal
				name: %s
				description: "A goal the offering contract reads"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""".formatted(goal));
		var groups = (toolGroup == null) ? "" : "toolGroups:\n  - " + toolGroup + "\n";
		// The prompt interpolates the declared input: a step whose prompt never names its
		// input is refused by the validator, and a refused pack is no pack at all.
		Files.writeString(pack.resolve("steps/do.yml"), """
				stepType: action
				name: do
				description: "A step the offering contract reads"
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
