/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;

/**
 * Shared fixtures for the REST controller tests: builds valid agent specs and writes them
 * as subdirectories of a temp folder source, so the offline panes (specs, security,
 * trust) can be exercised against real, on-disk specs.
 */
public final class RestTestFixtures {

	private RestTestFixtures() {
	}

	/**
	 * A valid spec: an exported goal and one plain action step per name (no tool groups).
	 */
	public static AgentSpec spec(String name, String... stepNames) {
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"),
				GoalStepSpec.exportedGoal(name, "goal " + name, "BackgroundMessage"), steps(name, stepNames),
				List.of());
	}

	/**
	 * A valid spec whose single step declares the given tool group (for the Trust pane).
	 */
	public static AgentSpec specWithToolGroup(String name, String stepName, String toolGroup) {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, stepName, "step " + stepName,
				List.of("UserInput"), "BackgroundMessage", "perform " + stepName + " carefully {{userInput.content}}",
				null, null, null, null, null, null, List.of(toolGroup));
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"),
				GoalStepSpec.exportedGoal(name, "goal " + name, "BackgroundMessage"), List.of(step), List.of());
	}

	private static List<ActionStepSpec> steps(String name, String... stepNames) {
		List<ActionStepSpec> out = new ArrayList<>();
		for (String step : stepNames) {
			out.add(ActionStepSpec.action(step, "step " + step, List.of("UserInput"), "BackgroundMessage",
					"perform " + step + " carefully {{userInput.content}}"));
		}
		return out;
	}

	/** Writes the spec as a subdirectory named after the spec under the source root. */
	public static void writeSpec(Path sourceRoot, AgentSpec spec) {
		try {
			new AgentSpecWriter().write(spec, sourceRoot.resolve(spec.name()));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
