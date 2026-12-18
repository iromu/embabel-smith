/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.nio.file.Path;
import java.util.Locale;

import com.embabel.agent.a2a.server.AgentCardHandler;
import com.embabel.agent.api.common.ranking.Ranker;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.spec.model.StepSpec;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeInfo.Id;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.trace.TraceStore;
import tools.jackson.databind.module.SimpleModule;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Its card handler replaces the library's, which runs goals through Autonomy ungated and untraced.
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EmbabelSmithProperties.class)
public class A2aConfiguration {

	/** The path the endpoint is served under: {@code /a2a}. */
	public static final String ENDPOINT_PATH = "a2a";

	@Bean
	@ConditionalOnMissingBean
	public TraceStore traceStore(EmbabelSmithProperties settings) {
		return new JsonlTraceStore(traceFile(settings.traceDir()));
	}

	@Bean
	@ConditionalOnMissingBean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform, TraceStore traceStore,
			ObjectProvider<Ranker> rankers) {
		return new AgentSpecRunService(platform, traceStore, rankers.getIfAvailable());
	}

	@Bean
	public RunBackedA2ARequestHandler runBackedA2ARequestHandler(AgentSpecRunService runService, TraceStore traceStore,
			EmbabelSmithProperties settings) {
		return new RunBackedA2ARequestHandler(runService, traceStore, settings.sourceOr(""),
				tierOf(settings.trustTierOr("HIGH")));
	}

	@Bean
	public AgentCardHandler sourceDerivedAgentCardHandler(AgentPlatform platform,
			RunBackedA2ARequestHandler requestHandler, EmbabelSmithProperties settings) {
		return new SourceDerivedAgentCardHandler(ENDPOINT_PATH, platform, requestHandler,
				new SpecSourceSkills(settings.sourceOr(""), tierOf(settings.trustTierOr("HIGH"))));
	}

	@Bean
	public AgentCardPageController agentCardPageController(AgentCardHandler cardHandler) {
		return new AgentCardPageController(cardHandler);
	}

	// StepSpec ships a Jackson-2 custom type-id resolver that Jackson 3 refuses to build,
	// so every process event carrying a step fails serialization and the stream 500s;
	// nothing on the wire consumes the type id, so the mixin drops it.
	@Bean
	public SimpleModule stepSpecTypeCompatModule() {
		return new SimpleModule().setMixInAnnotation(StepSpec.class, StepSpecTypeMixin.class);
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

	@JsonTypeInfo(use = Id.NONE)
	interface StepSpecTypeMixin {

	}

}
