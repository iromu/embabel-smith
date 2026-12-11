/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.nio.file.Path;

import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Wires the run service itself: the runtime ships no such bean, so every host wires its own.
@Configuration(proxyBeanMethods = false)
public class A2uiRunConfiguration {

	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform) {
		return new AgentSpecRunService(platform, new JsonlTraceStore(Path.of("target", "a2ui-traces", "runs.jsonl")));
	}

}
