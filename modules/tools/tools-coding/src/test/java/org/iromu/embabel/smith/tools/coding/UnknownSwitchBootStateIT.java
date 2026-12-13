/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import com.embabel.agent.core.ToolGroup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A switch naming no group here registers nothing, and off-on-purpose looks exactly like
 * it — so the switch is reported by name and value, in both spellings a container uses.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(properties = { "spring.main.web-application-type=none", "embabel-smith.tools.teleport.enabled=true",
		"EMBABEL_SMITH_TOOLS_GIT_ENABLED=true" })
class UnknownSwitchBootStateIT {

	@Autowired
	private ApplicationContext context;

	@Autowired
	private CodingToolsBootReport report;

	@Test
	@DisplayName("an unknown switch registers nothing")
	void unknownGroupRegistersNoBean() {
		assertThat(ToolCalls.roles(this.context.getBeansOfType(ToolGroup.class)))
			.containsExactly(CodingToolGroups.FILE_ROLE);
	}

	@Test
	@DisplayName("the two groups this addon does have are still classified normally")
	void knownGroupsAreUnaffected() {
		assertThat(this.report.registeredByDefault()).containsExactly(CodingToolGroups.FILE_ROLE);
		assertThat(this.report.offByDefault()).containsExactly(CodingToolGroups.SHELL_ROLE);
		assertThat(this.report.switchedOn()).isEmpty();
		assertThat(this.report.switchedOff()).isEmpty();
	}

	@Test
	@DisplayName("both spellings of a switch naming no group this addon contains are named")
	void straySwitchesAreReported() {
		assertThat(this.report.unknownSwitches()).containsEntry("embabel-smith.tools.teleport.enabled", "true")
			.containsEntry("EMBABEL_SMITH_TOOLS_GIT_ENABLED", "true");
		assertThat(this.report.describe()).contains("switches naming no group this addon contains")
			.contains("embabel-smith.tools.teleport.enabled");
	}

}
