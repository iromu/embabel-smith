/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.Locale;

import com.embabel.agent.a2a.server.AgentCardHandler;
import com.embabel.agent.a2a.server.config.A2AConfiguration;
import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.streaming.TokenDeltaRegistry;
import org.iromu.embabel.smith.trace.TraceStore;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.ComponentScan.Filter;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

// The surface's A2A leg: the library's endpoint registrar serves /a2a from this module's
// card handler, while the library's own server configuration stays out — the Autonomy
// handler it registers would bypass the run gate and the trace.
@Configuration(proxyBeanMethods = false)
@ComponentScan(basePackages = "com.embabel.agent.a2a",
		excludeFilters = @Filter(type = FilterType.ASSIGNABLE_TYPE, classes = A2AConfiguration.class))
public class A2uiA2aConfiguration {

	@Bean
	public A2uiSourceSkills a2uiSourceSkills(EmbabelSmithProperties settings) {
		return new A2uiSourceSkills(settings.sourceOr(""), tierOf(settings.trustTierOr("HIGH")));
	}

	@Bean
	public A2uiA2ARequestHandler a2uiA2ARequestHandler(AgentSpecRunService runService, TraceStore traceStore,
			EmbabelSmithProperties settings, ObjectProvider<TokenDeltaRegistry> tokenDeltas) {
		return new A2uiA2ARequestHandler(runService, traceStore, settings.sourceOr(""),
				tierOf(settings.trustTierOr("HIGH")), tokenDeltas.getIfAvailable());
	}

	@Bean
	public AgentCardHandler a2uiAgentCardHandler(AgentPlatform platform, A2uiA2ARequestHandler requestHandler,
			A2uiSourceSkills skills) {
		return new A2uiAgentCardHandler(A2uiAgentCardHandler.ENDPOINT_PATH, platform, requestHandler, skills);
	}

	private static TrustTier tierOf(String trustTier) {
		return TrustTier.valueOf(trustTier.toUpperCase(Locale.ROOT));
	}

}
