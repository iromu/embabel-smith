/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.nio.file.Path;

import com.embabel.agent.api.tool.config.ToolLoopConfiguration;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Budget;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.smith.common.trace.TraceStore;
import com.embabel.smith.runtime.AgentSpecRunService;
import com.embabel.smith.runtime.trace.JsonlTraceStore;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Composes what a served run executes with, from what this boot's own environment says.
 *
 * <p>
 * <b>Why this exists at all.</b> {@link AgentSpecRunService} has constructors that take
 * nothing but a platform and a store, and the A2A wiring uses one of those, because a
 * library cannot know what its host's environment holds. This module's launcher can: the
 * bounds a run is given ({@code smith.runs.budget.*}), the engine its skill scripts run
 * in ({@code smith.tools.scripts.engine}) and the guardrail names it was told to install
 * are read here, where the environment is in front of them, and handed down. That is the
 * same route the retired {@code smith run} command took, so a run served by this process
 * executes under the limits its own configuration states rather than under the platform's
 * defaults — an unread {@code application.yml} is a limit a run reports rather than a
 * limit it obeys.
 *
 * <p>
 * <b>Only this boot gets it.</b> The class is imported by
 * {@link com.embabel.smith.runtime.SmithRuntimeApplication}, not component-scanned, so an
 * embedder that hosts these classes keeps whatever it composes for itself — the studio's
 * run service is storage-backed and hot-swappable, and a second bean of that type in its
 * context would make every injection point ambiguous rather than improve anything.
 *
 * @author Ivan Rodriguez
 */
@Configuration(proxyBeanMethods = false)
public class ServedRunConfiguration {

	/**
	 * The store served runs append to, at {@code smith.trace-dir} or at the shared
	 * default when unset.
	 *
	 * <p>
	 * Declared here because this boot is the one place that can say where its own runs
	 * go. The A2A wiring carries an equivalent bean behind
	 * {@code @ConditionalOnMissingBean}, so with this one present that one backs off and
	 * {@code smith.a2a.trace-dir} stops deciding anything for this process. That is the
	 * right way round: a run this binary serves lands where this binary's environment
	 * points, which is the same file the studio's run list reads and {@code GET
	 * /api/v1/process/{id}} is asked about.
	 * @param traceDir the trace directory, or empty for {@code ~/.smith/traces}
	 * @return the trace store
	 */
	@Bean
	public TraceStore traceStore(@Value("${smith.trace-dir:}") String traceDir) {
		if (traceDir == null || traceDir.isBlank()) {
			return new JsonlTraceStore(JsonlTraceStore.defaultPath());
		}
		return new JsonlTraceStore(Path.of(traceDir).resolve("runs.jsonl"));
	}

	/**
	 * The run service a served request drives.
	 * @param platform the booted agent platform
	 * @param traceStore the store each run appends its record to
	 * @param scriptEngines the engine this host selected for skill scripts, if any;
	 * nothing means scripts are not offered, which is {@code none} rather than a guess
	 * @param toolLoops the platform's own tool-loop bean, whose bounds a step's tool loop
	 * executes under; reading it is not a decision this boot makes
	 * @param environment this boot's environment, which is where the run's bounds and the
	 * guardrail class names are written down
	 * @return the run service for this process
	 */
	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform, TraceStore traceStore,
			ObjectProvider<SkillScriptExecutionEngine> scriptEngines, ObjectProvider<ToolLoopConfiguration> toolLoops,
			Environment environment) {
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
				RunPosture.configured(environment, toolLoops.getIfAvailable()));
	}

}
