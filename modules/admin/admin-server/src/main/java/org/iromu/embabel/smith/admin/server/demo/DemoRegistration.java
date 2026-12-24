/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.demo;

import org.iromu.embabel.smith.admin.server.probe.RuntimeProbeService;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Introduces the demo script to the registry the moment the server is ready: a manual
 * registration at the server's own `/demo` prefix, probed at once so the dashboard reads
 * the script as a reachable runtime without waiting for the probe cadence.
 *
 * @author Ivan Rodriguez
 */
@Component
@ConditionalOnProperty(prefix = "embabel-smith.admin", name = "demo.enabled", havingValue = "true")
public class DemoRegistration {

	private final RegistryService registry;

	private final RuntimeProbeService probe;

	private final Environment environment;

	public DemoRegistration(RegistryService registry, RuntimeProbeService probe, Environment environment) {
		this.registry = registry;
		this.probe = probe;
		this.environment = environment;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void register() {
		int port = this.environment.getProperty("local.server.port", Integer.class, 18091);
		this.registry.registerManual("http://localhost:" + port + "/demo", DemoRunScript.RUNTIME_ID);
		RuntimeEntry entry = this.registry.find(DemoRunScript.RUNTIME_ID);
		if (entry != null) {
			this.probe.probeEntry(entry);
		}
	}

}
