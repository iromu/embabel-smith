/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.discovery;

import java.util.List;

import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The run boards: one registered runtime's board, and the whole fleet's merged into one
 * listing — both in the client's entry shape, both over the board cache.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class RunBoardController {

	private final RegistryService registry;

	private final RunBoardCache boards;

	public RunBoardController(RegistryService registry, RunBoardCache boards) {
		this.registry = registry;
		this.boards = boards;
	}

	@GetMapping("/api/admin/runs")
	public List<RunBoard> fleet() {
		return this.boards.fleetBoards();
	}

	@GetMapping("/api/admin/runtimes/{identity}/runs")
	public RunBoard board(@PathVariable("identity") String identity) {
		RuntimeEntry entry = this.registry.find(identity);
		if (entry == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		return this.boards.boardFor(entry);
	}

}
