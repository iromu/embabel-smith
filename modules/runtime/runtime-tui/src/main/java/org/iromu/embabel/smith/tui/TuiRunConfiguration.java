/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import com.embabel.agent.api.common.ranking.Ranker;
import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// The runtime ships no run-service bean, so each surface wires its own.
@Configuration(proxyBeanMethods = false)
public class TuiRunConfiguration {

	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform, ObjectProvider<Ranker> rankers,
			EmbabelSmithProperties settings) {
		return new AgentSpecRunService(platform, rankers.getIfAvailable(), settings.skillsDirOr());
	}

}
