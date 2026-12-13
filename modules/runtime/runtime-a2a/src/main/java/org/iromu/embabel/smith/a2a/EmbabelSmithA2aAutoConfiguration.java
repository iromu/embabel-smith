/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import com.embabel.agent.a2a.server.AgentCardHandler;
import com.embabel.agent.a2a.server.config.A2AConfiguration;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.ComponentScan.Filter;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;

// Off unless a host opts in: inheriting this library as a dependency must not open an endpoint.
// Boot 4's @AutoConfiguration is meta-annotated @Configuration(proxyBeanMethods = false),
// and the annotation no longer exposes the attribute to restate it.
@AutoConfiguration
@ConditionalOnClass(AgentCardHandler.class)
@ConditionalOnWebApplication(type = Type.SERVLET)
@ConditionalOnProperty(prefix = "embabel-smith.a2a", name = "enabled", havingValue = "true")
@Import(A2aConfiguration.class)
@ComponentScan(basePackages = "com.embabel.agent.a2a",
		excludeFilters = @Filter(type = FilterType.ASSIGNABLE_TYPE, classes = A2AConfiguration.class))
public class EmbabelSmithA2aAutoConfiguration {

}
