/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.CoreToolGroups;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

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
