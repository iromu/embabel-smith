/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.nio.file.Path;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.smith.runtime.AgentSpecRunService;
import com.embabel.smith.runtime.trace.JsonlTraceStore;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The run the surface drives, wired the way the runtime's own served-run wiring does it:
 * the product run service over the booted platform, with the surface's traces landing
 * under the module's {@code target/} rather than the shared {@code ~/.smith} default — a
 * surface run is evidence for this module, not a record of the machine's runs.
 *
 * <p>
 * The run service is a plain class, not a Spring bean of the runtime's: the runtime ships
 * no bean of its own (its {@code ServedRunConfiguration} is imported by the runtime's
 * launcher and never component-scanned), so a host that depends on the runtime wires its
 * own. This is that wiring for the surface.
 *
 * @author Ivan Rodriguez
 */
@Configuration(proxyBeanMethods = false)
public class A2uiRunConfiguration {

	/**
	 * The run service the controller drives. Its traces land under the module's
	 * {@code target/} rather than the shared {@code ~/.smith} default.
	 * @param platform the booted agent platform
	 * @return the run service
	 */
	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform) {
		return new AgentSpecRunService(platform, new JsonlTraceStore(Path.of("target", "a2ui-traces", "runs.jsonl")));
	}

}
