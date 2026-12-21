/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.nio.file.Path;

import com.embabel.agent.api.common.ranking.Ranker;
import com.embabel.agent.api.tool.config.ToolLoopConfiguration;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Budget;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.trace.TraceStore;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

// Imported by name by the A2A launcher, never scanned: a second run-service bean would make injection ambiguous.
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EmbabelSmithProperties.class)
public class ServedRunConfiguration {

	// Wins the A2A wiring's @ConditionalOnMissingBean race, so served runs land where
	// this boot points.
	@Bean
	public TraceStore traceStore(EmbabelSmithProperties settings) {
		var traceDir = settings.traceDir();
		if (traceDir == null || traceDir.isBlank()) {
			return new JsonlTraceStore(JsonlTraceStore.defaultPath());
		}
		return new JsonlTraceStore(Path.of(traceDir).resolve("runs.jsonl"));
	}

	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform, TraceStore traceStore,
			ObjectProvider<SkillScriptExecutionEngine> scriptEngines, ObjectProvider<ToolLoopConfiguration> toolLoops,
			ObjectProvider<Ranker> rankers, Environment environment, EmbabelSmithProperties settings) {
		// The engine is taken from the context rather than read from the switch again:
		// the bean is the one thing that decided whether this host may run scripts at
		// all, and a container choice the host cannot honour already failed the
		// refresh.
		SkillScriptExecutionEngine scripts = scriptEngines.getIfAvailable();
		// Nothing written down returns the platform's own Budget object, identity and
		// all:
		// the default run does not move.
		Budget budget = RunBounds.budget(environment);
		// Printing both what the environment named and what the registry actually
		// instantiated is what turns a mistyped guardrail class from a silent no-op into
		// a line that says the rail is absent.
		return new AgentSpecRunService(platform, traceStore, scripts, budget,
				RunPosture.configured(environment, toolLoops.getIfAvailable()), rankers.getIfAvailable(),
				settings.skillsDirOr());
	}

}
