/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.tools.coding;

import com.embabel.agent.core.ToolGroup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The report's reading of a switch, on a value that answers yes to a human and no to the
 * gate.
 *
 * <p>
 * The gate is {@code ConditionalOnProperty} with {@code havingValue} of {@code true}
 * compared by {@code equalsIgnoreCase} alone, so {@code on} and {@code 1} register
 * nothing — and the report describes the registry, so where the two disagree it is the
 * report that is wrong. {@link FileDisabledBootStateTest} is the same check with a value
 * the gate accepts.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(properties = { "spring.main.web-application-type=none", "smith.tools.file.enabled=on" })
class NonCanonicalTrueBootStateTest {

	@Autowired
	private ApplicationContext context;

	@Autowired
	private CodingToolsBootReport report;

	@Test
	@DisplayName("the value the gate rejects registers nothing")
	void nothingRegisters() {
		assertThat(ToolCalls.roles(this.context.getBeansOfType(ToolGroup.class))).doesNotContain("file");
		assertThat(this.context.getBeansOfType(ToolGroup.class)).as("and nothing else arrived either").isEmpty();
	}

	@Test
	@DisplayName("the report calls it switched off, which is what the gate did")
	void reportAgreesWithTheRegistry() {
		assertThat(this.report.switchedOn()).as("no group registered, so none was switched on").isEmpty();
		assertThat(this.report.switchedOff()).containsExactly(CodingToolGroups.FILE_ROLE);
		assertThat(this.report.registeredByDefault()).isEmpty();
		assertThat(this.report.offByDefault()).containsExactly(CodingToolGroups.SHELL_ROLE);
	}

	@Test
	@DisplayName("the switch still names itself as what decided, rejected value and all")
	void theDecidingSwitchIsStillNamed() {
		// The bucket moved, the attribution did not: an operator who typed a value the
		// gate rejects has to be pointed at the line to fix rather than at a default.
		assertThat(this.report.decidedBy().get(CodingToolGroups.FILE_ROLE))
			.contains(CodingToolsBootReport.PREFIX + CodingToolGroups.FILE_ROLE + CodingToolsBootReport.ENABLED_SUFFIX);
	}

}
