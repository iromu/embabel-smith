/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.probe;

import java.util.List;

import org.iromu.embabel.smith.admin.server.registry.RegistryService;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The reachability transitions of one registered runtime, oldest first.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class ReachabilityController {

	private final RegistryService registry;

	private final ReachabilityHistory history;

	public ReachabilityController(RegistryService registry, ReachabilityHistory history) {
		this.registry = registry;
		this.history = history;
	}

	@GetMapping("/api/admin/runtimes/{identity}/transitions")
	public List<ReachabilityTransition> transitions(@PathVariable("identity") String identity) {
		if (this.registry.find(identity) == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		return this.history.historyFor(identity);
	}

}
