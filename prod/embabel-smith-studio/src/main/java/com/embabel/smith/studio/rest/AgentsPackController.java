/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest;

import java.util.List;

import com.embabel.smith.common.model.AgentsPack;
import com.embabel.smith.studio.rest.dto.StoredAgentsPackInfo;
import com.embabel.smith.studio.rest.dto.StoredAgentsPackResponse;
import com.embabel.smith.studio.store.ProcessStore;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * The read surface for saved agents-packs: list them, most recently saved first, and
 * reload one by name, resolving the name to its highest version. Offline — no model call.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class AgentsPackController {

	private final ProcessStore store;

	public AgentsPackController(ProcessStore store) {
		this.store = store;
	}

	/**
	 * The saved agents-packs, most recently saved first. A name held at several versions
	 * is listed once, by its highest version.
	 * @return the listing entries.
	 */
	@GetMapping("/api/store/agents-packs")
	public List<StoredAgentsPackInfo> listAgentsPacks() {
		return this.store.listAgentsPacks()
			.stream()
			.map((p) -> new StoredAgentsPackInfo(p.name(), p.agentCount(), p.savedAt()))
			.toList();
	}

	/**
	 * Loads a saved agents-pack by name, resolving the name to its highest version. An
	 * unknown name is a structured error, not an exception.
	 * @param name the agents-pack name to load.
	 * @return the reloaded agents-pack, or a structured error when none is stored.
	 */
	@GetMapping("/api/store/agents-packs/{name}")
	public StoredAgentsPackResponse loadAgentsPack(@PathVariable("name") String name) {
		AgentsPack pack = this.store.loadAgentsPack(name);
		if (pack == null) {
			return StoredAgentsPackResponse.failed("No saved agents-pack named '" + name + "'.");
		}
		return StoredAgentsPackResponse.of(pack);
	}

}
