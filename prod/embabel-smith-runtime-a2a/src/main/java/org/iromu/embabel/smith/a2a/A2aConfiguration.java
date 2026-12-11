/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.nio.file.Path;
import java.util.Locale;

import com.embabel.agent.a2a.server.AgentCardHandler;
import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.common.trace.TraceStore;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Its card handler replaces the library's, which runs goals through Autonomy ungated and untraced.
@Configuration(proxyBeanMethods = false)
public class A2aConfiguration {

	/** The path the endpoint is served under: {@code /a2a}. */
	public static final String ENDPOINT_PATH = "a2a";

	@Bean
	@ConditionalOnMissingBean
	public TraceStore traceStore(@Value("${embabel-smith.a2a.trace-dir:}") String traceDir) {
		return new JsonlTraceStore(traceFile(traceDir));
	}

	@Bean
	@ConditionalOnMissingBean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform, TraceStore traceStore) {
		return new AgentSpecRunService(platform, traceStore);
	}

	@Bean
	public RunBackedA2ARequestHandler runBackedA2ARequestHandler(AgentSpecRunService runService, TraceStore traceStore,
			@Value("${embabel-smith.a2a.source:}") String sourceUri,
			@Value("${embabel-smith.a2a.trust-tier:STANDARD}") String trustTier) {
		return new RunBackedA2ARequestHandler(runService, traceStore, sourceUri, tierOf(trustTier));
	}

	@Bean
	public AgentCardHandler sourceDerivedAgentCardHandler(AgentPlatform platform,
			RunBackedA2ARequestHandler requestHandler, @Value("${embabel-smith.a2a.source:}") String sourceUri,
			@Value("${embabel-smith.a2a.trust-tier:STANDARD}") String trustTier) {
		return new SourceDerivedAgentCardHandler(ENDPOINT_PATH, platform, requestHandler,
				new SpecSourceSkills(sourceUri, tierOf(trustTier)));
	}

	private static TrustTier tierOf(String trustTier) {
		return TrustTier.valueOf(trustTier.toUpperCase(Locale.ROOT));
	}

	private static Path traceFile(String traceDir) {
		if (traceDir == null || traceDir.isBlank()) {
			return JsonlTraceStore.defaultPath();
		}
		return Path.of(traceDir).resolve("runs.jsonl");
	}

}
