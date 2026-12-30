/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.source;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SourceController {

	private final SourceService sourceService;

	public SourceController(SourceService sourceService) {
		this.sourceService = sourceService;
	}

	/**
	 * The configured sources the studio offers.
	 * @return the configured sources, each with its kind.
	 */
	@GetMapping("/api/sources")
	public List<SourceInfo> sources() {
		return this.sourceService.listSources();
	}

	/**
	 * The specs of a source, each with its lifecycle state, baseline, and drift status.
	 * @param source the source URI to list specs from.
	 * @return the specs of the source.
	 */
	@GetMapping("/api/specs")
	public List<SpecInfo> specs(@RequestParam("source") String source) {
		return this.sourceService.listSpecs(source);
	}

	/**
	 * The goal names a source's specs export — the Run pane runs a goal, not a spec name.
	 * @param source the source URI to list goals from.
	 * @return the exported goal names of the source's specs.
	 */
	@GetMapping("/api/goals")
	public List<String> goals(@RequestParam("source") String source) {
		return this.sourceService.listGoals(source);
	}

}
