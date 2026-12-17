/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.probe;

import org.iromu.embabel.smith.admin.server.registry.RegistryService;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps the fleet's reachability and inventory fresh by probing every registered runtime
 * on a cadence.
 *
 * @author Ivan Rodriguez
 */
@Component
public class ProbeScheduler {

	private final RegistryService registry;

	private final RuntimeProbeService probe;

	public ProbeScheduler(RegistryService registry, RuntimeProbeService probe) {
		this.registry = registry;
		this.probe = probe;
	}

	@Scheduled(fixedDelayString = "${embabel-smith.admin.probe-interval:30s}")
	public void probeFleet() {
		this.registry.list().forEach(this.probe::probeEntry);
	}

}
