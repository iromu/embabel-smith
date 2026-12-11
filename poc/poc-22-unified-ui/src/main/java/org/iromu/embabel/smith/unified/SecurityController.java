/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified;

import java.util.List;

import org.iromu.embabel.smith.composer.SpecNode;
import org.iromu.embabel.smith.security.Finding;
import org.iromu.embabel.smith.security.ScanReport;
import org.iromu.embabel.smith.security.SpecSecurityScanner;
import org.iromu.embabel.smith.unified.dto.SecurityFinding;
import org.iromu.embabel.smith.unified.dto.SecurityRequest;
import org.iromu.embabel.smith.unified.dto.SecurityResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Security pane (POC 22): scan a agent spec at install time via POC 21's
 * {@link SpecSecurityScanner} — pure static analysis over the spec's own prompts, fully
 * offline. It flags prompt-injection text, over-privileged tool groups, network
 * references, and secret-exfiltration patterns, and reports a
 * {@code SAFE}/{@code REVIEW}/{@code BLOCK} verdict plus the minimum POC 10 trust tier at
 * which the spec is safe to load.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class SecurityController {

	private final SpecCatalog catalog;

	private final SpecSecurityScanner scanner = new SpecSecurityScanner();

	public SecurityController(SpecCatalog catalog) {
		this.catalog = catalog;
	}

	/**
	 * Scan a agent spec from the palette and report its findings, verdict, and
	 * recommended tier.
	 * @param request the security request (spec name).
	 * @return the security response (verdict, tier, findings, or a named error).
	 */
	@PostMapping("/api/security")
	public SecurityResponse security(@RequestBody SecurityRequest request) {
		String specName = (request.specName() == null) ? "" : request.specName();
		if (specName.isBlank()) {
			return SecurityResponse.error("No spec selected; pick a spec to scan first.");
		}
		SpecNode node = this.catalog.get(specName);
		if (node == null) {
			return SecurityResponse.error("Unknown spec: " + specName + ". Choose one from the palette.");
		}
		ScanReport report = this.scanner.scan(node.pack());
		List<SecurityFinding> findings = report.findings().stream().map(SecurityController::toFinding).toList();
		return SecurityResponse.ok(specName, report.verdict().name(), report.recommendedTier().name(), report.summary(),
				findings);
	}

	private static SecurityFinding toFinding(Finding f) {
		return new SecurityFinding(f.severity().name(), f.category(), f.message(), f.evidence());
	}

}
