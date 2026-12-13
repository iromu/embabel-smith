/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * A preset writes the group switches, never a second gate: an explicit switch wins by
 * Spring's ordering, and a preset decides every group it does not name by switching it
 * off.
 *
 * @author Ivan Rodriguez
 */
public final class ToolGroupPresets {

	// Read as a gate, so it is deliberately absent from CodingToolsProperties.
	public static final String PRESET_PROPERTY = "embabel-smith.tools.preset";

	// The boot report's record of authorship: a value in this source was written by a
	// preset, a value anywhere else by the deployment.
	public static final String SOURCE_NAME = "embabelSmithToolsPresets";

	/** The one preset this addon defines: everything the coding family can offer. */
	static final String CODING = "coding";

	private static final Map<String, Set<String>> PRESETS = Map.of(CODING, CodingToolGroups.ROLES);

	private ToolGroupPresets() {
	}

	public static Optional<Set<String>> named(String preset) {
		return Optional.ofNullable(PRESETS.get(preset));
	}

	// Every group is written, including the ones the preset leaves out — a preset
	// decides, not suggests.
	public static Map<String, String> switchesFor(Set<String> groups) {
		Map<String, String> switches = new LinkedHashMap<>();
		for (String group : CodingToolGroups.ROLES) {
			switches.put(CodingToolsBootReport.PREFIX + group + CodingToolsBootReport.ENABLED_SUFFIX,
					groups.contains(group) ? "true" : "false");
		}
		return switches;
	}

	public static Set<String> names() {
		return new TreeSet<>(PRESETS.keySet());
	}

}
