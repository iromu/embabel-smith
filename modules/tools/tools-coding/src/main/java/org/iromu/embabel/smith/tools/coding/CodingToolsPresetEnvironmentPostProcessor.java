/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * A preset writes switches, never a second gate; Spring's precedence decides.
 *
 * @author Ivan Rodriguez
 */
// Ordered last so every deployment-owned source outranks the preset.
@Order(Ordered.LOWEST_PRECEDENCE)
public class CodingToolsPresetEnvironmentPostProcessor implements EnvironmentPostProcessor {

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		String asked = environment.getProperty(ToolGroupPresets.PRESET_PROPERTY, "").trim().toLowerCase();
		Optional<Set<String>> groups = ToolGroupPresets.named(asked);
		if (groups.isEmpty()) {
			// All-or-nothing: contributing part of an unknown preset is the half-applied
			// case this guards.
			return;
		}
		// Switches are written as the text a switch is written in, so the contributed
		// source is indistinguishable from one the deployment wrote by hand.
		Map<String, Object> contributed = new LinkedHashMap<>(ToolGroupPresets.switchesFor(groups.get()));
		environment.getPropertySources().addLast(new MapPropertySource(ToolGroupPresets.SOURCE_NAME, contributed));
	}

}
