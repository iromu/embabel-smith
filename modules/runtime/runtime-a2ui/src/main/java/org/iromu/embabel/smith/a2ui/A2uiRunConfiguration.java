/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.nio.file.Path;

import com.embabel.agent.api.common.ranking.Ranker;
import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.trace.TraceStore;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Wires the run service itself: the runtime ships no such bean, so every host wires its own.
@Configuration(proxyBeanMethods = false)
public class A2uiRunConfiguration {

	// A bean rather than a construction the run service hides: the admin client's listing
	// reads the same store for the runs that never became a process.
	@Bean
	public TraceStore traceStore() {
		return new JsonlTraceStore(Path.of("target", "a2ui-traces", "runs.jsonl"));
	}

	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform, TraceStore traceStore,
			ObjectProvider<Ranker> rankers, EmbabelSmithProperties settings) {
		return new AgentSpecRunService(platform, traceStore, rankers.getIfAvailable(), settings.skillsDirOr());
	}

}
