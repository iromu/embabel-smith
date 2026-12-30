/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MultiAgentSpecController {

	private final ProcessStore store;

	public MultiAgentSpecController(ProcessStore store) {
		this.store = store;
	}

	/**
	 * The saved multi-agent-specs, most recently saved first. A name held at several
	 * versions is listed once, by its highest version.
	 * @return the listing entries.
	 */
	@GetMapping("/api/store/multi-agent-specs")
	public List<StoredMultiAgentSpecInfo> listMultiAgentSpecs() {
		return this.store.listMultiAgentSpecs()
			.stream()
			.map((p) -> new StoredMultiAgentSpecInfo(p.name(), p.agentCount(), p.savedAt()))
			.toList();
	}

	@GetMapping("/api/store/multi-agent-specs/{name}")
	public StoredMultiAgentSpecResponse loadMultiAgentSpec(@PathVariable("name") String name) {
		MultiAgentSpec spec;
		try {
			spec = this.store.loadMultiAgentSpec(name);
		}
		catch (RuntimeException ex) {
			return StoredMultiAgentSpecResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		if (spec == null) {
			return StoredMultiAgentSpecResponse.failed("No saved multi-agent-spec named '" + name + "'.");
		}
		return StoredMultiAgentSpecResponse.of(spec, SpecValidation.issuesOf(spec));
	}

	/**
	 * Saves an edited multi-agent-spec back to the store, at the version its manifest
	 * declares — so editing and re-saving a loaded spec updates that version's row rather
	 * than adding one.
	 */
	@PostMapping("/api/store/multi-agent-specs")
	public SaveMultiAgentSpecResponse saveMultiAgentSpec(@RequestBody SaveMultiAgentSpecRequest request) {
		MultiAgentSpec spec = request.spec();
		if (spec == null || spec.process() == null || spec.process().isBlank()) {
			return SaveMultiAgentSpecResponse.failed("No multi-agent-spec to save.");
		}
		List<String> issues = SpecValidation.issuesOf(spec);
		if (!issues.isEmpty()) {
			return SaveMultiAgentSpecResponse.failed("The multi-agent-spec is not valid: " + String.join("; ", issues));
		}
		try {
			return SaveMultiAgentSpecResponse.of(this.store.saveMultiAgentSpec(spec).name());
		}
		catch (RuntimeException ex) {
			return SaveMultiAgentSpecResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
	}

}
