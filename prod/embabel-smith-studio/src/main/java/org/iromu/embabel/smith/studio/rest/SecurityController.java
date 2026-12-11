/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import org.iromu.embabel.smith.builder.security.AgentSpecSecurityScanner;
import org.iromu.embabel.smith.builder.security.ScanReport;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.studio.rest.dto.ScanInfo;
import org.iromu.embabel.smith.studio.rest.dto.SecurityRequest;
import org.iromu.embabel.smith.studio.rest.dto.SecurityResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SecurityController {

	private final SourceService sourceService;

	private final AgentSpecSecurityScanner scanner;

	public SecurityController(SourceService sourceService) {
		this.sourceService = sourceService;
		this.scanner = new AgentSpecSecurityScanner();
	}

	@PostMapping("/api/security")
	public SecurityResponse scan(@RequestBody SecurityRequest request) {
		if (request.source() == null || request.source().isBlank() || request.spec() == null
				|| request.spec().isBlank()) {
			return SecurityResponse.error("No source or spec selected; pick one to scan.");
		}
		try {
			AgentSpec pack = this.sourceService.readPack(request.source(), request.spec());
			ScanReport report = this.scanner.scan(pack);
			return SecurityResponse.ok(ScanInfo.of(report));
		}
		catch (Exception ex) {
			String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
			return SecurityResponse.error("Scan failed: " + message);
		}
	}

}
