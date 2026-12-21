/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentsPack;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
		AgentsPack pack;
		try {
			pack = this.store.loadAgentsPack(name);
		}
		catch (RuntimeException ex) {
			return StoredAgentsPackResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		if (pack == null) {
			return StoredAgentsPackResponse.failed("No saved agents-pack named '" + name + "'.");
		}
		return StoredAgentsPackResponse.of(pack, PackValidation.issuesOf(pack));
	}

	/**
	 * Saves an edited agents-pack back to the store, at the version its manifest declares
	 * — so editing and re-saving a loaded pack updates that version's row rather than
	 * adding one.
	 */
	@PostMapping("/api/store/agents-packs")
	public SaveAgentsPackResponse saveAgentsPack(@RequestBody SaveAgentsPackRequest request) {
		AgentsPack pack = request.pack();
		if (pack == null || pack.process() == null || pack.process().isBlank()) {
			return SaveAgentsPackResponse.failed("No agents-pack to save.");
		}
		List<String> issues = PackValidation.issuesOf(pack);
		if (!issues.isEmpty()) {
			return SaveAgentsPackResponse.failed("The agents-pack is not valid: " + String.join("; ", issues));
		}
		try {
			return SaveAgentsPackResponse.of(this.store.saveAgentsPack(pack).name());
		}
		catch (RuntimeException ex) {
			return SaveAgentsPackResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
	}

}
