/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.client;

import org.iromu.embabel.smith.trace.TraceStore;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

/**
 * The client's whole install: off unless a host enables it, and then the ledger, the
 * listing and the push bean — the server URL is the push's switch, not a second condition
 * a native build could freeze out.
 *
 * @author Ivan Rodriguez
 */
// Boot 4's @AutoConfiguration no longer exposes proxyBeanMethods to restate.
@AutoConfiguration
@ConditionalOnWebApplication(type = Type.SERVLET)
@ConditionalOnProperty(prefix = "embabel-smith.admin-client", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AdminClientProperties.class)
public class AdminClientAutoConfiguration {

	@Bean
	public RunLedger runLedger() {
		return new RunLedger();
	}

	@Bean
	public RunListingService runListingService(RunLedger runLedger, ObjectProvider<TraceStore> traceStores) {
		return new RunListingService(runLedger, traceStores.getIfAvailable());
	}

	@Bean
	public AdminRunsController adminRunsController(RunListingService runListingService) {
		return new AdminRunsController(runListingService);
	}

	// Unconditional inside the enabled configuration: a @ConditionalOnProperty gate on
	// the
	// URL would be decided at process-aot time, where the URL is not yet configured, and
	// the bean would be frozen out of the image for good.
	@Bean(initMethod = "start")
	public AdminRunPusher adminRunPusher(RunListingService runListingService, AdminClientProperties properties,
			ObjectProvider<RestClient.Builder> restClientBuilders) {
		return new AdminRunPusher(runListingService, properties,
				restClientBuilders.getIfAvailable(RestClient::builder).build());
	}

}
