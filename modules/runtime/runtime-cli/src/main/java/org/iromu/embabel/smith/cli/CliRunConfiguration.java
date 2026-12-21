/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import com.embabel.agent.api.common.ranking.Ranker;
import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Traces stay at the shared default so the studio can list them; a run's evidence outlives the module directory.
@Configuration(proxyBeanMethods = false)
public class CliRunConfiguration {

	/**
	 * The run service the shell's commands drive, at the shared default trace store.
	 * @param platform the booted agent platform
	 * @param rankers the engine's goal ranker, absent when the boot ships none
	 * @param settings the boot's shared settings, read for the skills folder
	 * @return the run service
	 */
	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform, ObjectProvider<Ranker> rankers,
			EmbabelSmithProperties settings) {
		return new AgentSpecRunService(platform, rankers.getIfAvailable(), settings.skillsDirOr());
	}

}
