/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.discovery;

import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * One registered runtime's run board: the merged listing in the client's entry shape.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class RunBoardController {

	private final RegistryService registry;

	private final RunDiscoveryService discovery;

	public RunBoardController(RegistryService registry, RunDiscoveryService discovery) {
		this.registry = registry;
		this.discovery = discovery;
	}

	@GetMapping("/api/admin/runtimes/{identity}/runs")
	public RunBoard board(@PathVariable("identity") String identity) {
		RuntimeEntry entry = this.registry.find(identity);
		if (entry == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		return this.discovery.boardFor(entry);
	}

}
