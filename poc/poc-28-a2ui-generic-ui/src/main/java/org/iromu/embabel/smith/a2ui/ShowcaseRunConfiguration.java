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

/**
 * The run the showcase drives, wired the way the runtime's A2A surface wires it: the
 * product run service over the booted platform.
 *
 * @author Ivan Rodriguez
 */
@Configuration(proxyBeanMethods = false)
public class ShowcaseRunConfiguration {

	/**
	 * The run service the controller drives. Its traces land under the module's
	 * {@code target/} rather than the shared {@code ~/.embabel-smith} default: a showcase
	 * run is evidence for this POC, not a record of the machine's runs, and
	 * {@code target/} is where this module already keeps everything the build produces.
	 * @param platform the booted agent platform
	 * @return the run service
	 */
	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform) {
		return new AgentSpecRunService(platform, new JsonlTraceStore(Path.of("target", "a2ui-traces", "runs.jsonl")));
	}

}
