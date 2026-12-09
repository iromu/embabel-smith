/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder.eval;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.CoreToolGroups;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The half {@link ToolGroupBindingTest} cannot answer offline: a declared role only
 * yields tools if the running platform publishes a group with that role, because
 * resolution happens at prompt time through the platform's {@code ToolGroupResolver}.
 * This is the precondition D9 silently assumes when it says a pack's agent "can reach
 * deterministic services"; it needs a booted context, so it is endpoint-gated the way
 * this module's other context tests are.
 */
@SpringBootTest
@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class PlatformPublishesCoreToolGroupsIT {

	@Autowired
	AgentPlatform platform;

	@Test
	void thePlatformPublishesTheCoreToolGroupsAStepCanDeclare() {
		List<String> roles = this.platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map(com.embabel.agent.core.ToolGroupDescription::getRole)
			.toList();

		assertThat(roles).as("groups a builder pack could point at").contains(CoreToolGroups.WEB);
	}

}
