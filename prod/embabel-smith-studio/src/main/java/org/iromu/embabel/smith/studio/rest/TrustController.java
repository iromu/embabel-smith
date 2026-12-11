/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.util.List;

import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.core.TrustTierPolicy;
import org.iromu.embabel.smith.studio.rest.dto.TrustRequest;
import org.iromu.embabel.smith.studio.rest.dto.TrustResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TrustController {

	private final SourceService sourceService;

	private final TrustTierPolicy policy;

	public TrustController(SourceService sourceService) {
		this.sourceService = sourceService;
		this.policy = new TrustTierPolicy();
	}

	@PostMapping("/api/trust")
	public TrustResponse check(@RequestBody TrustRequest request) {
		if (request.source() == null || request.source().isBlank() || request.spec() == null
				|| request.spec().isBlank()) {
			return TrustResponse.error("No source or spec selected; pick one to check.");
		}
		TrustTier tier = parseTier(request.tier());
		try {
			AgentSpec pack = this.sourceService.readPack(request.source(), request.spec());
			List<TrustTierPolicy.Violation> violations = this.policy.violations(List.of(pack), tier);
			boolean allowed = violations.isEmpty();
			List<String> disallowed = (allowed) ? List.of() : violations.get(0).disallowedGroups();
			List<String> declared = List.copyOf(this.policy.declaredToolGroups(pack));
			return TrustResponse.ok(request.spec(), tier.name(), allowed, disallowed, declared);
		}
		catch (Exception ex) {
			String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
			return TrustResponse.error("Trust check failed: " + message);
		}
	}

	private static TrustTier parseTier(String tier) {
		if (tier == null || tier.isBlank()) {
			return TrustTier.STANDARD;
		}
		try {
			return TrustTier.valueOf(tier.trim().toUpperCase());
		}
		catch (IllegalArgumentException ex) {
			return TrustTier.STANDARD;
		}
	}

}
