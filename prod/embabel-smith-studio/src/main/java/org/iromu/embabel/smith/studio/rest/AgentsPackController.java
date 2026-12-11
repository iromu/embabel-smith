/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.util.List;

import org.iromu.embabel.smith.common.model.AgentsPack;
import org.iromu.embabel.smith.studio.rest.dto.StoredAgentsPackInfo;
import org.iromu.embabel.smith.studio.rest.dto.StoredAgentsPackResponse;
import org.iromu.embabel.smith.studio.store.ProcessStore;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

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

	@GetMapping("/api/store/agents-packs/{name}")
	public StoredAgentsPackResponse loadAgentsPack(@PathVariable("name") String name) {
		AgentsPack pack = this.store.loadAgentsPack(name);
		if (pack == null) {
			return StoredAgentsPackResponse.failed("No saved agents-pack named '" + name + "'.");
		}
		return StoredAgentsPackResponse.of(pack);
	}

}
